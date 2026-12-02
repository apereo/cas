package org.apereo.cas.mcp;

import module java.base;
import org.apereo.cas.audit.spi.MockAuditTrailManager;
import org.apereo.cas.authentication.CoreAuthenticationTestUtils;
import org.apereo.cas.authentication.mfa.TestMultifactorAuthenticationProvider;
import org.apereo.cas.configuration.CasConfigurationProperties;
import org.apereo.cas.consent.ConsentDecisionBuilder;
import org.apereo.cas.consent.ConsentRepository;
import org.apereo.cas.mcp.audit.CasMcpOperation;
import org.apereo.cas.mcp.oauth.CasMcpAuthenticationEntryPoint;
import org.apereo.cas.mcp.oauth.CasMcpProtectedResource;
import org.apereo.cas.mcp.prompts.CasMcpPrompts;
import org.apereo.cas.multitenancy.TenantDefinition;
import org.apereo.cas.multitenancy.TenantsManager;
import org.apereo.cas.services.DefaultRegisteredServiceAccessStrategy;
import org.apereo.cas.services.DefaultRegisteredServiceMultifactorPolicy;
import org.apereo.cas.services.OidcRegisteredService;
import org.apereo.cas.services.RegisteredServiceLogoutType;
import org.apereo.cas.services.RegisteredServiceTestUtils;
import org.apereo.cas.services.ReturnAllAttributeReleasePolicy;
import org.apereo.cas.services.ReturnAllowedAttributeReleasePolicy;
import org.apereo.cas.services.ServicesManager;
import org.apereo.cas.support.events.CasEventRepository;
import org.apereo.cas.support.events.dao.CasEvent;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.test.CasTestExtension;
import org.apereo.cas.ticket.TicketGrantingTicket;
import org.apereo.cas.ticket.TicketGrantingTicketImpl;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessToken;
import org.apereo.cas.ticket.accesstoken.OAuth20DefaultAccessToken;
import org.apereo.cas.ticket.expiration.NeverExpiresExpirationPolicy;
import org.apereo.cas.ticket.registry.TicketRegistry;
import org.apereo.cas.util.DefaultUniqueTicketIdGenerator;
import org.apereo.cas.util.RandomUtils;
import org.apereo.cas.util.function.FunctionUtils;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.oauth2.sdk.dpop.DPoPProofFactory;
import com.nimbusds.oauth2.sdk.dpop.DefaultDPoPProofFactory;
import com.nimbusds.oauth2.sdk.token.DPoPAccessToken;
import lombok.val;
import org.apereo.inspektr.audit.AuditActionContext;
import org.apereo.inspektr.common.web.ClientInfo;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.web.authentication.www.BasicAuthenticationEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import java.security.cert.X509Certificate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * This is {@link CasMcpServerTests}.
 *
 * @author Misagh Moayyed
 * @since 8.1.0
 */
@Tag("MCP")
@ExtendWith(CasTestExtension.class)
class CasMcpServerTests {
    private static final List<String> CAS_TOOLS = List.of("evaluateAccess", "evaluateMultifactorTriggers",
        "findAuditRecords", "findConsentDecisions", "findPerson", "findService", "findSessions",
        "findSessionsWithAttribute", "findTenant", "findTicket", "getRegistryStatistics", "listMultifactorProviders",
        "matchService", "previewAttributeRelease", "previewLogout", "searchServices",
        "resolveSamlMetadata", "findOidcClient", "checkOidcClientResource", "listJwksKeys", "findAuthenticationEvents", "findTrustedDevices",
        "findSurrogateAccounts", "previewInterrupt", "evaluateAuthenticationRisk", "findOneTimeTokenAccounts", "findWebAuthnDevices",
        "findPasswordlessAccount", "listIdentityProviders", "findAuthorizableResources", "searchSettings", "describeDeployment",
        "findThrottledLogins", "findAttributeSources", "findAttributeDefinitions", "validateServiceDefinition", "explainLogin",
        "explainExpiration", "describeLoginFlow", "previewValidationResponse", "geolocateAddress", "findOAuthTokens",
        "findServiceHistory", "diffServiceVersions", "findAccountStatus", "inspectCertificate", "decodeJwtTicket",
        "checkAuthorization", "resolveOidcTrustChain", "findVerifiableCredentialStatus", "findGroupMemberships");

    private static final List<String> FREE_FORM_TOOLS = List.of("findService", "matchService");

    private static final List<String> WRITE_TOOLS = List.of("revokeSessions", "releaseThrottledLogins", "setServiceEnabled",
        "setLogLevel", "revokeOAuthTokens", "revokeConsentDecisions", "removeTrustedDevices", "removeOneTimeTokenAccounts",
        "removeWebAuthnDevices", "rotateClientSecret", "saveServiceDefinition", "refreshSamlMetadata", "unlockAccount",
        "sendTestNotification");

    private static final List<String> NON_DESTRUCTIVE_WRITE_TOOLS = List.of("setLogLevel", "refreshSamlMetadata", "unlockAccount",
        "sendTestNotification");

    @Nested
    @SpringBootTest(classes = BaseCasMcpTests.SharedTestConfiguration.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    class ProtocolTests extends BaseCasMcpTests {
        @Autowired
        @Qualifier(ServicesManager.BEAN_NAME)
        private ServicesManager servicesManager;

        @Autowired
        @Qualifier(TicketRegistry.BEAN_NAME)
        private TicketRegistry ticketRegistry;

        @Autowired
        @Qualifier("mcpMockAuditTrailManager")
        private MockAuditTrailManager auditTrailManager;

        @Autowired
        @Qualifier(ConsentRepository.BEAN_NAME)
        private ConsentRepository consentRepository;

        @Autowired
        @Qualifier(ConsentDecisionBuilder.BEAN_NAME)
        private ConsentDecisionBuilder consentDecisionBuilder;

        @Autowired
        @Qualifier(TenantsManager.BEAN_NAME)
        private TenantsManager tenantsManager;

        @Autowired
        @Qualifier(CasEventRepository.BEAN_NAME)
        private CasEventRepository casEventRepository;

        @Test
        void verifyEndpointRequiresAuthentication() throws Throwable {
            val challenges = mockMvc.perform(post(MCP_ENDPOINT)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .content(jsonRpcRequest("initialize", "{}")))
                .andExpect(status().isUnauthorized())
                .andReturn()
                .getResponse()
                .getHeaders(HttpHeaders.WWW_AUTHENTICATE);
            val expected = new ArrayList<String>();
            expected.add("Bearer scope=\"mcp:read\", resource_metadata=\"https://cas.example.org:8443/cas/.well-known/oauth-protected-resource/mcp\"");
            expected.addAll(basicChallenge());
            assertEquals(expected, challenges);
        }

        @Test
        void verifyEventStreamIsNotOffered() throws Throwable {
            val sessionId = initialize(MCP_ADMIN);
            mockMvc.perform(get(MCP_ENDPOINT)
                    .with(MCP_ADMIN)
                    .header(MCP_SESSION_ID, sessionId)
                    .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string(HttpHeaders.ALLOW, CasMcpEventStreamFilter.ALLOWED_METHODS));
            mockMvc.perform(get(MCP_ENDPOINT)
                    .header(MCP_SESSION_ID, sessionId)
                    .accept(MediaType.TEXT_EVENT_STREAM))
                .andExpect(status().isUnauthorized());
            assertTrue(send(MCP_ADMIN, sessionId, jsonRpcRequest("tools/list", "{}")).contains("explainLogin"));
        }

        @Test
        void verifyTransportErrorsAreJsonRpcResponses() throws Throwable {
            val body = mockMvc.perform(post(MCP_ENDPOINT)
                    .with(MCP_ADMIN)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .content(jsonRpcRequest("tools/list", "{}")))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.jsonrpc").value("2.0"))
                .andExpect(jsonPath("$.error.code").value(-32601))
                .andExpect(jsonPath("$.error.message").value("Session ID missing"))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
            val response = JsonPath.<Map<String, Object>>read(body, "$");
            assertEquals(Set.of("jsonrpc", "id", "error"), response.keySet());
            assertNull(response.get("id"));
            assertEquals(Set.of("code", "message"), ((Map<?, ?>) response.get("error")).keySet());
            assertFalse(body.contains("stackTrace"), body);
        }

        @Test
        void verifyOtherRequestsGetBasicChallengeOnly() throws Throwable {
            val endpoint = PathPatternRequestMatcher.withDefaults().matcher(MCP_ENDPOINT);
            val entryPoint = new CasMcpAuthenticationEntryPoint(endpoint, CasMcpProtectedResource.of(new CasConfigurationProperties(), MCP_ENDPOINT));
            val response = new MockHttpServletResponse();
            entryPoint.commence(new MockHttpServletRequest("GET", "/actuator/health"), response, new InsufficientAuthenticationException("none"));
            assertEquals(401, response.getStatus());
            assertEquals(basicChallenge(), response.getHeaders(HttpHeaders.WWW_AUTHENTICATE));
        }

        @Test
        void verifyProtectedResourceMetadata() throws Throwable {
            val clientCredentials = httpBasic("mcp-agent", "mcp-agent+secret%value&1");
            mockMvc.perform(get("/.well-known/oauth-protected-resource/mcp").with(clientCredentials).accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());
            mockMvc.perform(post(MCP_ENDPOINT).with(clientCredentials)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .content(jsonRpcRequest("tools/list", "{}")))
                .andExpect(status().isUnauthorized());
            mockMvc.perform(get("/.well-known/oauth-protected-resource/mcp").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.resource").value("https://cas.example.org:8443/cas/mcp"))
                .andExpect(jsonPath("$.authorization_servers[0]").value(McpFederationTestConfiguration.OIDC_ISSUER))
                .andExpect(jsonPath("$.scopes_supported.length()").value(1))
                .andExpect(jsonPath("$.scopes_supported[0]").value("mcp:read"))
                .andExpect(jsonPath("$.bearer_methods_supported.length()").value(1))
                .andExpect(jsonPath("$.bearer_methods_supported[0]").value("header"))
                .andExpect(jsonPath("$.dpop_signing_alg_values_supported.length()").value(6))
                .andExpect(jsonPath("$.dpop_signing_alg_values_supported[3]").value("ES256"))
                .andExpect(jsonPath("$.tls_client_certificate_bound_access_tokens").doesNotExist())
                .andExpect(jsonPath("$.resource_name").value("Apereo CAS MCP Server"));
        }

        @Test
        void verifyAccessTokenGrantsNoRoleWithoutRequiredAttributes() throws Throwable {
            val clientId = registerOidcClient(servicesManager, true);
            val token = bearer(newAccessToken(ticketRegistry, clientId, Set.of("mcp:read"),
                Set.of("https://cas.example.org:8443/cas/mcp"), Map.of("memberOf", List.of("mcp-admins")), Map.of()));
            val sessionId = initialize(token);
            assertFalse(JsonPath.<List<String>>read(send(token, sessionId, jsonRpcRequest("tools/list", "{}")),
                "$.result.tools[*].name").isEmpty());
            assertTrue(isToolError(send(token, sessionId, callToolRequest("findPerson", "{\"username\":\"casuser\"}"))));
        }

        @Test
        void verifyToolsAreListed() throws Throwable {
            val response = send(MCP_ADMIN, initialize(MCP_ADMIN), jsonRpcRequest("tools/list", "{}"));
            val tools = JsonPath.<List<String>>read(response, "$.result.tools[*].name");
            assertTrue(tools.containsAll(CAS_TOOLS), response);
            assertTrue(tools.stream().noneMatch(WRITE_TOOLS::contains), response);
            for (val tool : CAS_TOOLS) {
                val prefix = "$.result.tools[?(@.name == '%s')]".formatted(tool);
                assertEquals(List.of(true), JsonPath.read(response, prefix + ".annotations.readOnlyHint"), response);
                assertEquals(List.of(false), JsonPath.read(response, prefix + ".annotations.destructiveHint"), response);
                assertFalse(JsonPath.<List<String>>read(response, prefix + ".description").getFirst().isBlank());
            }
            val inputSchema = "$.result.tools[?(@.name == 'findService')].inputSchema.properties.serviceId.type";
            assertTrue(JsonPath.<List<String>>read(response, inputSchema).getFirst().matches("integer|number"), response);
            for (val tool : CAS_TOOLS) {
                val outputSchema = JsonPath.<List<Object>>read(response, "$.result.tools[?(@.name == '%s')].outputSchema".formatted(tool));
                assertEquals(FREE_FORM_TOOLS.contains(tool), outputSchema.isEmpty(), () -> tool + " output schema: " + outputSchema);
            }
            val required = "$.result.tools[?(@.name == 'findSessions')].outputSchema.required[*]";
            assertTrue(JsonPath.<List<String>>read(response, required).containsAll(List.of("username", "count", "sessions")), response);
        }

        @Test
        void verifyStructuredContent() throws Throwable {
            val username = "casuser-" + UUID.randomUUID();
            val response = send(MCP_ADMIN, initialize(MCP_ADMIN), callToolRequest("findSessions", "{\"username\":\"%s\"}".formatted(username)));
            assertFalse(isToolError(response), response);
            assertEquals(username, JsonPath.read(response, "$.result.structuredContent.username"), response);
            assertEquals(0, JsonPath.<Number>read(response, "$.result.structuredContent.count").intValue(), response);
            val text = JsonPath.<String>read(response, "$.result.content[0].text");
            assertEquals(username, JsonPath.read(text, "$.username"), text);
        }

        @Test
        void verifyDeploymentAndLoginExplanation() throws Throwable {
            val serviceUrl = newServiceUrl();
            servicesManager.save(newRegisteredService(serviceUrl, Map.of(), new ReturnAllAttributeReleasePolicy()));
            val sessionId = initialize(MCP_ADMIN);

            val deployment = send(MCP_ADMIN, sessionId, callToolRequest("describeDeployment", "{}"));
            assertFalse(isToolError(deployment), deployment);
            assertTrue(JsonPath.<List<String>>read(deployment, "$.result.structuredContent.mcpToolGroups[*].feature").contains("mcp-settings"), deployment);

            val explanation = toolResult(sessionId, "explainLogin", serviceUrl);
            assertEquals("LOGIN_SUCCEEDS", JsonPath.read(explanation, "$.outcome"), explanation);
            assertEquals("access", JsonPath.read(explanation, "$.steps[0].step"), explanation);
            assertEquals("PASSED", JsonPath.read(explanation, "$.steps[0].status"), explanation);

            val validation = send(MCP_ADMIN, sessionId, callToolRequest("validateServiceDefinition",
                "{\"definition\":\"{}\",\"urls\":[\"%s\"]}".formatted(serviceUrl)));
            assertFalse(isToolError(validation), validation);
            assertEquals(Boolean.FALSE, JsonPath.read(validation, "$.result.structuredContent.valid"), validation);
        }

        @Test
        void verifyCompletions() throws Throwable {
            val registeredService = newRegisteredService(newServiceUrl(), Map.of(), new ReturnAllAttributeReleasePolicy());
            servicesManager.save(registeredService);
            mockMvc.perform(post(MCP_ENDPOINT)
                    .with(MCP_ADMIN)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .content(jsonRpcRequest("initialize", """
                        {"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"cas-tests","version":"1.0.0"}}
                        """)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.capabilities.completions").exists());
            val sessionId = initialize(MCP_ADMIN);

            val settings = send(MCP_ADMIN, sessionId, jsonRpcRequest("completion/complete", """
                {"ref":{"type":"ref/resource","uri":"cas://settings/{name}"},"argument":{"name":"name","value":"server.na"}}
                """));
            assertTrue(JsonPath.<List<String>>read(settings, "$.result.completion.values").contains("cas.server.name"), settings);

            val services = send(MCP_ADMIN, sessionId, jsonRpcRequest("completion/complete", """
                {"ref":{"type":"ref/resource","uri":"cas://services/{id}"},"argument":{"name":"id","value":"%s"}}
                """.formatted(registeredService.getName())));
            assertTrue(JsonPath.<List<String>>read(services, "$.result.completion.values").contains(String.valueOf(registeredService.getId())), services);

            val read = send(MCP_ADMIN, sessionId, jsonRpcRequest("resources/read",
                "{\"uri\":\"cas://services/%s\"}".formatted(registeredService.getId())));
            val definition = JsonPath.<String>read(read, "$.result.contents[0].text");
            assertEquals(registeredService.getServiceId(), JsonPath.read(definition, "$.serviceId"), definition);
        }

        @Test
        void verifyPrompts() throws Throwable {
            mockMvc.perform(post(MCP_ENDPOINT)
                    .with(MCP_ADMIN)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .content(jsonRpcRequest("initialize", """
                        {"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"cas-tests","version":"1.0.0"}}
                        """)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.capabilities.prompts").exists());
            val sessionId = initialize(MCP_ADMIN);
            val prompts = send(MCP_ADMIN, sessionId, jsonRpcRequest("prompts/list", "{}"));
            assertTrue(JsonPath.<List<String>>read(prompts, "$.result.prompts[*].name").containsAll(List.of(
                CasMcpPrompts.DIAGNOSE_LOGIN_FAILURE, CasMcpPrompts.ONBOARD_SAML_SERVICE_PROVIDER, CasMcpPrompts.AUDIT_OIDC_CLIENT)), prompts);

            val diagnose = send(MCP_ADMIN, sessionId, jsonRpcRequest("prompts/get", """
                {"name":"diagnoseLoginFailure","arguments":{"username":"casuser","service":"https://app.example.org"}}
                """));
            val diagnoseText = JsonPath.<String>read(diagnose, "$.result.messages[0].content.text");
            assertTrue(diagnoseText.contains("casuser") && diagnoseText.contains("https://app.example.org")
                && diagnoseText.contains("explainLogin"), diagnoseText);
            assertEquals("user", JsonPath.read(diagnose, "$.result.messages[0].role"), diagnose);

            val onboard = send(MCP_ADMIN, sessionId, jsonRpcRequest("prompts/get", """
                {"name":"onboardSamlServiceProvider","arguments":{"entityId":"https://sp.example.org"}}
                """));
            val onboardText = JsonPath.<String>read(onboard, "$.result.messages[0].content.text");
            assertTrue(onboardText.contains("https://sp.example.org") && onboardText.contains("resolveSamlMetadata"), onboardText);

            val audit = send(MCP_ADMIN, sessionId, jsonRpcRequest("prompts/get", """
                {"name":"auditOidcClient","arguments":{"clientId":"mcp-client"}}
                """));
            val auditText = JsonPath.<String>read(audit, "$.result.messages[0].content.text");
            assertTrue(auditText.contains("mcp-client") && auditText.contains("findOidcClient"), auditText);

            val userSession = initialize(CAS_USER);
            val denied = mockMvc.perform(post(MCP_ENDPOINT)
                    .with(CAS_USER)
                    .header(MCP_SESSION_ID, userSession)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .content(jsonRpcRequest("prompts/get", """
                        {"name":"auditOidcClient","arguments":{"clientId":"mcp-client"}}
                        """)))
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
            assertFalse(denied.contains("findOidcClient"), denied);
        }

        @Test
        void verifyFindService() throws Throwable {
            val registeredService = RegisteredServiceTestUtils.getRegisteredService("https://mcp.example.org/" + UUID.randomUUID());
            servicesManager.save(registeredService);
            val sessionId = initialize(MCP_ADMIN);

            val response = send(MCP_ADMIN, sessionId,
                callToolRequest("findService", "{\"serviceId\":%s}".formatted(registeredService.getId())));
            assertFalse(isToolError(response), response);
            val text = JsonPath.<String>read(response, "$.result.content[0].text");
            assertTrue(text.contains(registeredService.getServiceId()), text);
            assertTrue(text.contains("\"@class\""), text);

            val missing = send(MCP_ADMIN, sessionId, callToolRequest("findService", "{\"serviceId\":-1}"));
            assertEquals("null", JsonPath.read(missing, "$.result.content[0].text"), missing);
        }

        @Test
        void verifyFindTicket() throws Throwable {
            val ticketId = new DefaultUniqueTicketIdGenerator().getNewTicketId(TicketGrantingTicket.PREFIX);
            val ticketGrantingTicket = new TicketGrantingTicketImpl(ticketId,
                CoreAuthenticationTestUtils.getAuthentication("casuser"), NeverExpiresExpirationPolicy.INSTANCE);
            ticketRegistry.addTicket(ticketGrantingTicket);
            val sessionId = initialize(MCP_ADMIN);

            val response = send(MCP_ADMIN, sessionId, callToolRequest("findTicket", "{\"ticketId\":\"%s\"}".formatted(ticketId)));
            assertFalse(isToolError(response), response);
            val text = JsonPath.<String>read(response, "$.result.content[0].text");
            assertEquals(ticketId, JsonPath.read(text, "$.ticketId"), text);
            assertEquals("casuser", JsonPath.read(text, "$.authentication.principal"), text);

            val missing = send(MCP_ADMIN, sessionId,
                callToolRequest("findTicket", "{\"ticketId\":\"%s\"}".formatted(UUID.randomUUID())));
            assertNotNull(JsonPath.read(JsonPath.<String>read(missing, "$.result.content[0].text"), "$.reason"), missing);
        }

        @Test
        void verifyFindPerson() throws Throwable {
            val username = "casuser-" + UUID.randomUUID();
            val response = send(MCP_ADMIN, initialize(MCP_ADMIN),
                callToolRequest("findPerson", "{\"username\":\"%s\"}".formatted(username)));
            assertFalse(isToolError(response), response);
            val text = JsonPath.<String>read(response, "$.result.content[0].text");
            assertTrue(text.contains(username), text);
            assertTrue(text.contains("casuser@apereo.org"), text);
        }

        @Test
        void verifyMatchService() throws Throwable {
            val serviceUrl = newServiceUrl();
            val registeredService = newRegisteredService(serviceUrl, Map.of(), new ReturnAllAttributeReleasePolicy());
            servicesManager.save(registeredService);
            val sessionId = initialize(MCP_ADMIN);

            val response = send(MCP_ADMIN, sessionId,
                callToolRequest("matchService", "{\"service\":\"%s/app?param=1\"}".formatted(serviceUrl)));
            assertFalse(isToolError(response), response);
            val definition = JsonPath.<String>read(response, "$.result.content[0].text");
            assertEquals(registeredService.getId(), JsonPath.<Number>read(definition, "$.id").longValue(), definition);

            val missing = send(MCP_ADMIN, sessionId,
                callToolRequest("matchService", "{\"service\":\"%s\"}".formatted("https://unknown.example.net/" + UUID.randomUUID())));
            assertEquals("null", JsonPath.read(missing, "$.result.content[0].text"), missing);
        }

        @Test
        void verifyFindSessions() throws Throwable {
            val username = "casuser-" + UUID.randomUUID();
            val ticketId = new DefaultUniqueTicketIdGenerator().getNewTicketId(TicketGrantingTicket.PREFIX);
            ticketRegistry.addTicket(new TicketGrantingTicketImpl(ticketId,
                CoreAuthenticationTestUtils.getAuthentication(username), NeverExpiresExpirationPolicy.INSTANCE));

            val response = send(MCP_ADMIN, initialize(MCP_ADMIN),
                callToolRequest("findSessions", "{\"username\":\"%s\"}".formatted(username)));
            assertFalse(isToolError(response), response);
            val sessions = JsonPath.<String>read(response, "$.result.content[0].text");
            assertEquals(1, JsonPath.<Number>read(sessions, "$.count").intValue(), sessions);
            assertEquals(List.of(CasMcpSessionReferences.of(ticketId)), JsonPath.read(sessions, "$.sessions[*].sessionReference"), sessions);
            assertFalse(sessions.contains(ticketId), sessions);
        }

        @Test
        void verifyEvaluateAccess() throws Throwable {
            val allowedUrl = newServiceUrl();
            servicesManager.save(newRegisteredService(allowedUrl,
                Map.of("mail", Set.of("casuser@apereo.org")), new ReturnAllAttributeReleasePolicy()));
            val deniedUrl = newServiceUrl();
            servicesManager.save(newRegisteredService(deniedUrl,
                Map.of("mail", Set.of("someone-else@apereo.org")), new ReturnAllAttributeReleasePolicy()));
            val sessionId = initialize(MCP_ADMIN);

            val allowed = toolResult(sessionId, "evaluateAccess", allowedUrl);
            assertTrue(JsonPath.<Boolean>read(allowed, "$.accessAllowed"), allowed);

            val denied = toolResult(sessionId, "evaluateAccess", deniedUrl);
            assertFalse(JsonPath.<Boolean>read(denied, "$.accessAllowed"), denied);
            assertFalse(JsonPath.<String>read(denied, "$.reason").isBlank(), denied);

            val unregistered = toolResult(sessionId, "evaluateAccess", "https://unknown.example.net/" + UUID.randomUUID());
            assertFalse(JsonPath.<Boolean>read(unregistered, "$.accessAllowed"), unregistered);
            assertTrue(JsonPath.<String>read(unregistered, "$.reason").startsWith("No registered service"), unregistered);
        }

        @Test
        void verifyPreviewAttributeRelease() throws Throwable {
            val releaseAllUrl = newServiceUrl();
            servicesManager.save(newRegisteredService(releaseAllUrl, Map.of(), new ReturnAllAttributeReleasePolicy()));
            val releaseNoneUrl = newServiceUrl();
            servicesManager.save(newRegisteredService(releaseNoneUrl, Map.of(), new ReturnAllowedAttributeReleasePolicy(List.of("cn"))));
            val sessionId = initialize(MCP_ADMIN);

            val releaseAll = toolResult(sessionId, "previewAttributeRelease", releaseAllUrl);
            assertEquals("casuser", JsonPath.read(releaseAll, "$.releasedUsername"), releaseAll);
            assertEquals(List.of("casuser@apereo.org"), JsonPath.read(releaseAll, "$.releasedAttributes.mail"), releaseAll);

            val releaseNone = toolResult(sessionId, "previewAttributeRelease", releaseNoneUrl);
            assertFalse(JsonPath.<Map<String, Object>>read(releaseNone, "$.releasedAttributes").containsKey("mail"), releaseNone);
        }

        @Test
        void verifySearchServices() throws Throwable {
            val marker = "search-" + UUID.randomUUID();
            val registeredService = newRegisteredService("https://" + marker + ".example.org", Map.of(), new ReturnAllAttributeReleasePolicy());
            servicesManager.save(registeredService);
            val response = send(MCP_ADMIN, initialize(MCP_ADMIN), callToolRequest("searchServices", "{\"query\":\"%s\"}".formatted(marker)));
            assertFalse(isToolError(response), response);
            val result = JsonPath.<String>read(response, "$.result.content[0].text");
            assertEquals(1, JsonPath.<Number>read(result, "$.count").intValue(), result);
            assertEquals(registeredService.getId(), JsonPath.<Number>read(result, "$.services[0].id").longValue(), result);
        }

        @Test
        void verifyFindSessionsWithAttribute() throws Throwable {
            val department = "department-" + UUID.randomUUID();
            val username = "casuser-" + UUID.randomUUID();
            val ticketId = new DefaultUniqueTicketIdGenerator().getNewTicketId(TicketGrantingTicket.PREFIX);
            ticketRegistry.addTicket(new TicketGrantingTicketImpl(ticketId,
                CoreAuthenticationTestUtils.getAuthentication(username, Map.<String, List<Object>>of("department", List.of(department))),
                NeverExpiresExpirationPolicy.INSTANCE));
            val response = send(MCP_ADMIN, initialize(MCP_ADMIN), callToolRequest("findSessionsWithAttribute",
                "{\"attributeName\":\"department\",\"attributeValue\":\"%s\"}".formatted(department)));
            assertFalse(isToolError(response), response);
            val result = JsonPath.<String>read(response, "$.result.content[0].text");
            assertEquals(List.of(CasMcpSessionReferences.of(ticketId)), JsonPath.read(result, "$.sessions[*].sessionReference"), result);
            assertFalse(result.contains(ticketId), result);
            assertEquals(List.of(username), JsonPath.read(result, "$.sessions[*].principal"), result);
        }

        @Test
        void verifyFindAuthenticationEvents() throws Throwable {
            val username = "casuser-" + UUID.randomUUID();
            val event = new CasEvent();
            event.setType("org.apereo.cas.support.events.ticket.CasTicketGrantingTicketCreatedEvent");
            event.setPrincipalId(username);
            event.setCreationTime(Instant.now(Clock.systemUTC()));
            event.putClientIpAddress("192.0.2.10");
            event.putGeoAddress("Paris");
            event.putDeviceFingerprint("secret-device-fingerprint");
            casEventRepository.save(event);
            val sessionId = initialize(MCP_ADMIN);

            val response = send(MCP_ADMIN, sessionId,
                callToolRequest("findAuthenticationEvents", "{\"username\":\"%s\"}".formatted(username)));
            assertFalse(isToolError(response), response);
            val result = JsonPath.<String>read(response, "$.result.content[0].text");
            assertEquals(List.of("CasTicketGrantingTicketCreatedEvent"), JsonPath.read(result, "$.events[*].type"), result);
            assertEquals("Paris", JsonPath.read(result, "$.events[0].geoAddress"), result);
            assertFalse(result.contains("secret-device-fingerprint"), result);
        }

        @Test
        void verifyPreviewInterrupt() throws Throwable {
            val serviceUrl = newServiceUrl();
            servicesManager.save(newRegisteredService(serviceUrl, Map.of(), new ReturnAllAttributeReleasePolicy()));
            val username = "interrupted-" + UUID.randomUUID();
            val sessionId = initialize(MCP_ADMIN);
            val response = send(MCP_ADMIN, sessionId, callToolRequest("previewInterrupt",
                "{\"username\":\"%s\",\"service\":\"%s\"}".formatted(username, serviceUrl)));
            assertFalse(isToolError(response), response);
            val result = JsonPath.<String>read(response, "$.result.content[0].text");
            assertEquals("Accept the terms of %s as %s".formatted(serviceUrl, username), JsonPath.read(result, "$.interrupt.message"), result);
            assertEquals(List.of("FAILED", "INTERRUPT"), JsonPath.read(result, "$.inquirers[*].outcome"), result);
            val definition = send(MCP_ADMIN, sessionId, jsonRpcRequest("tools/list", "{}"));
            assertEquals(List.of(true), JsonPath.read(definition, "$.result.tools[?(@.name == 'previewInterrupt')].annotations.openWorldHint"));
        }

        @Test
        void verifySettingResource() throws Throwable {
            mockMvc.perform(post(MCP_ENDPOINT)
                    .with(MCP_ADMIN)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .content(jsonRpcRequest("initialize", """
                        {"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"cas-tests","version":"1.0.0"}}
                        """)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.result.capabilities.resources").exists());
            val sessionId = initialize(MCP_ADMIN);
            val templates = send(MCP_ADMIN, sessionId, jsonRpcRequest("resources/templates/list", "{}"));
            assertEquals(Set.of("cas://settings/{name}", "cas://services/{id}"),
                Set.copyOf(JsonPath.<List<String>>read(templates, "$.result.resourceTemplates[*].uriTemplate")), templates);
            assertEquals(List.of("application/json", "application/json"), JsonPath.read(templates, "$.result.resourceTemplates[*].mimeType"), templates);

            val known = send(MCP_ADMIN, sessionId, jsonRpcRequest("resources/read", "{\"uri\":\"cas://settings/cas.server.name\"}"));
            assertEquals("cas://settings/cas.server.name", JsonPath.read(known, "$.result.contents[0].uri"), known);
            val setting = JsonPath.<String>read(known, "$.result.contents[0].text");
            assertEquals("cas-server-core", JsonPath.read(setting, "$.setting.module"), setting);
            assertEquals(Boolean.TRUE, JsonPath.read(setting, "$.setting.required"), setting);
            assertEquals("https://cas.example.org:8443", JsonPath.read(setting, "$.setting.defaultValue"), setting);
            assertEquals(Boolean.FALSE, JsonPath.read(setting, "$.defined"), setting);

            val defined = send(MCP_ADMIN, sessionId, jsonRpcRequest("resources/read", "{\"uri\":\"cas://settings/spring.ai.mcp.server.name\"}"));
            val definedSetting = JsonPath.<String>read(defined, "$.result.contents[0].text");
            assertEquals(Boolean.TRUE, JsonPath.read(definedSetting, "$.defined"), definedSetting);
            assertFalse(definedSetting.contains("Apereo CAS MCP Server"), definedSetting);

            val unknown = send(MCP_ADMIN, sessionId, jsonRpcRequest("resources/read", "{\"uri\":\"cas://settings/cas.unknown.setting\"}"));
            val unknownSetting = JsonPath.<String>read(unknown, "$.result.contents[0].text");
            assertEquals("No setting is named cas.unknown.setting", JsonPath.read(unknownSetting, "$.reason"), unknownSetting);
        }

        @Test
        void verifyFindAuditRecords() throws Throwable {
            val username = "casuser-" + UUID.randomUUID();
            val clientInfo = new ClientInfo("192.0.2.10", "192.0.2.1", "Firefox", "Earth");
            auditTrailManager.record(new AuditActionContext(username, "https://app.example.org",
                "AUTHENTICATION_FAILED", "CAS", LocalDateTime.now(Clock.systemUTC()).minusHours(1), clientInfo));
            auditTrailManager.record(new AuditActionContext(username, "https://app.example.org",
                "AUTHENTICATION_SUCCESS", "CAS", LocalDateTime.now(Clock.systemUTC()), clientInfo));
            auditTrailManager.record(new AuditActionContext(username, "https://app.example.org",
                "AUTHENTICATION_SUCCESS", "CAS", LocalDateTime.now(Clock.systemUTC()).minusDays(30), clientInfo));
            val sessionId = initialize(MCP_ADMIN);

            val all = send(MCP_ADMIN, sessionId, callToolRequest("findAuditRecords", "{\"username\":\"%s\"}".formatted(username)));
            assertFalse(isToolError(all), all);
            val records = JsonPath.<String>read(all, "$.result.content[0].text");
            assertEquals(List.of("AUTHENTICATION_SUCCESS", "AUTHENTICATION_FAILED"), JsonPath.read(records, "$.records[*].action"), records);
            assertEquals("192.0.2.10", JsonPath.read(records, "$.records[0].clientIpAddress"), records);

            val failures = send(MCP_ADMIN, sessionId, callToolRequest("findAuditRecords",
                "{\"username\":\"%s\",\"days\":60,\"action\":\"failed\"}".formatted(username)));
            val failed = JsonPath.<String>read(failures, "$.result.content[0].text");
            assertEquals(List.of("AUTHENTICATION_FAILED"), JsonPath.read(failed, "$.records[*].action"), failed);
        }

        @Test
        void verifyFindConsentDecisions() throws Throwable {
            val username = "casuser-" + UUID.randomUUID();
            val serviceUrl = newServiceUrl();
            val decision = consentDecisionBuilder.build(RegisteredServiceTestUtils.getService(serviceUrl),
                newRegisteredService(serviceUrl, Map.of(), new ReturnAllAttributeReleasePolicy()),
                username, Map.of("mail", List.of("casuser@apereo.org"), "cn", List.of("CAS")));
            consentRepository.storeConsentDecision(decision);

            val response = send(MCP_ADMIN, initialize(MCP_ADMIN),
                callToolRequest("findConsentDecisions", "{\"username\":\"%s\"}".formatted(username)));
            assertFalse(isToolError(response), response);
            val result = JsonPath.<String>read(response, "$.result.content[0].text");
            assertEquals(1, JsonPath.<Number>read(result, "$.count").intValue(), result);
            assertEquals(serviceUrl, JsonPath.read(result, "$.decisions[0].service"), result);
            assertEquals(List.of("cn", "mail"), JsonPath.read(result, "$.decisions[0].attributes"), result);
            assertFalse(result.contains("casuser@apereo.org"), result);
        }

        @Test
        void verifyMultifactorProviders() throws Throwable {
            val response = send(MCP_ADMIN, initialize(MCP_ADMIN), callToolRequest("listMultifactorProviders", "{}"));
            assertFalse(isToolError(response), response);
            val result = JsonPath.<String>read(response, "$.result.content[0].text");
            assertTrue(JsonPath.<List<String>>read(result, "$.providers[*].id").contains(TestMultifactorAuthenticationProvider.ID), result);
        }

        @Test
        void verifyEvaluateMultifactorTriggers() throws Throwable {
            val mfaUrl = newServiceUrl();
            val mfaService = newRegisteredService(mfaUrl, Map.of(), new ReturnAllAttributeReleasePolicy());
            val policy = new DefaultRegisteredServiceMultifactorPolicy();
            policy.setMultifactorAuthenticationProviders(Set.of(TestMultifactorAuthenticationProvider.ID));
            mfaService.setMultifactorAuthenticationPolicy(policy);
            servicesManager.save(mfaService);

            val bypassUrl = newServiceUrl();
            val bypassService = newRegisteredService(bypassUrl, Map.of(), new ReturnAllAttributeReleasePolicy());
            val bypassPolicy = new DefaultRegisteredServiceMultifactorPolicy();
            bypassPolicy.setMultifactorAuthenticationProviders(Set.of(TestMultifactorAuthenticationProvider.ID));
            bypassPolicy.setBypassEnabled(true);
            bypassService.setMultifactorAuthenticationPolicy(bypassPolicy);
            servicesManager.save(bypassService);

            val plainUrl = newServiceUrl();
            servicesManager.save(newRegisteredService(plainUrl, Map.of(), new ReturnAllAttributeReleasePolicy()));
            val sessionId = initialize(MCP_ADMIN);

            val required = toolResult(sessionId, "evaluateMultifactorTriggers", mfaUrl);
            assertEquals(TestMultifactorAuthenticationProvider.ID, JsonPath.read(required, "$.provider.id"), required);
            assertEquals(List.of("ACTIVATED"), JsonPath.read(required, "$.triggers[?(@.outcome == 'ACTIVATED')].outcome"), required);

            val bypassed = toolResult(sessionId, "evaluateMultifactorTriggers", bypassUrl);
            assertTrue(JsonPath.<Boolean>read(bypassed, "$.bypassedByService"), bypassed);
            assertFalse(JsonPath.<Map<String, Object>>read(bypassed, "$").containsKey("provider"), bypassed);

            val notRequired = toolResult(sessionId, "evaluateMultifactorTriggers", plainUrl);
            assertFalse(JsonPath.<Map<String, Object>>read(notRequired, "$").containsKey("provider"), notRequired);
            assertTrue(JsonPath.<List<String>>read(notRequired, "$.triggers[*].outcome").stream()
                .noneMatch("ACTIVATED"::equals), notRequired);
            assertNull(JsonPath.read(notRequired, "$.client.clientIpAddress"), notRequired);

            val adaptive = send(MCP_ADMIN, sessionId, callToolRequest("evaluateMultifactorTriggers",
                "{\"username\":\"casuser\",\"service\":\"%s\",\"clientIpAddress\":\"198.51.100.7\"}".formatted(plainUrl)));
            assertFalse(isToolError(adaptive), adaptive);
            val adaptiveResult = JsonPath.<String>read(adaptive, "$.result.content[0].text");
            assertEquals(TestMultifactorAuthenticationProvider.ID, JsonPath.read(adaptiveResult, "$.provider.id"), adaptiveResult);
            assertEquals("198.51.100.7", JsonPath.read(adaptiveResult, "$.client.clientIpAddress"), adaptiveResult);
        }

        @Test
        void verifyPreviewLogout() throws Throwable {
            val backChannelUrl = newServiceUrl();
            servicesManager.save(newRegisteredService(backChannelUrl, Map.of(), new ReturnAllAttributeReleasePolicy()));
            val silentUrl = newServiceUrl();
            val silentService = newRegisteredService(silentUrl, Map.of(), new ReturnAllAttributeReleasePolicy());
            silentService.setLogoutType(RegisteredServiceLogoutType.NONE);
            servicesManager.save(silentService);

            val ticketId = new DefaultUniqueTicketIdGenerator().getNewTicketId(TicketGrantingTicket.PREFIX);
            val ticketGrantingTicket = new TicketGrantingTicketImpl(ticketId,
                CoreAuthenticationTestUtils.getAuthentication("casuser-" + UUID.randomUUID()), NeverExpiresExpirationPolicy.INSTANCE);
            ticketGrantingTicket.getServices().put("ST-1-" + UUID.randomUUID(), RegisteredServiceTestUtils.getService(backChannelUrl));
            ticketGrantingTicket.getServices().put("ST-2-" + UUID.randomUUID(), RegisteredServiceTestUtils.getService(silentUrl));
            ticketGrantingTicket.getServices().put("ST-3-" + UUID.randomUUID(),
                RegisteredServiceTestUtils.getService("https://unknown.example.net/" + UUID.randomUUID()));
            ticketRegistry.addTicket(ticketGrantingTicket);
            val sessionId = initialize(MCP_ADMIN);

            val response = send(MCP_ADMIN, sessionId, callToolRequest("previewLogout", "{\"ticketId\":\"%s\"}".formatted(ticketId)));
            assertFalse(isToolError(response), response);
            val result = JsonPath.<String>read(response, "$.result.content[0].text");
            assertEquals(3, JsonPath.<Number>read(result, "$.count").intValue(), result);
            assertEquals(List.of(true), JsonPath.read(result, "$.applications[?(@.service == '%s')].notified".formatted(backChannelUrl)), result);
            assertEquals(List.of(false), JsonPath.read(result, "$.applications[?(@.service == '%s')].notified".formatted(silentUrl)), result);
            assertEquals(2, JsonPath.<List<Boolean>>read(result, "$.applications[?(@.notified == false)].notified").size(), result);

            val missing = send(MCP_ADMIN, sessionId, callToolRequest("previewLogout", "{\"ticketId\":\"TGT-unknown\"}"));
            assertTrue(JsonPath.<String>read(JsonPath.<String>read(missing, "$.result.content[0].text"), "$.reason")
                .startsWith("No active single sign-on session"), missing);
        }

        @Test
        void verifyRegistryStatistics() throws Throwable {
            servicesManager.save(newRegisteredService(newServiceUrl(), Map.of(), new ReturnAllAttributeReleasePolicy()));
            ticketRegistry.addTicket(new TicketGrantingTicketImpl(new DefaultUniqueTicketIdGenerator().getNewTicketId(TicketGrantingTicket.PREFIX),
                CoreAuthenticationTestUtils.getAuthentication("casuser-" + UUID.randomUUID()), NeverExpiresExpirationPolicy.INSTANCE));
            val response = send(MCP_ADMIN, initialize(MCP_ADMIN), callToolRequest("getRegistryStatistics", "{}"));
            assertFalse(isToolError(response), response);
            val result = JsonPath.<String>read(response, "$.result.content[0].text");
            assertTrue(JsonPath.<Number>read(result, "$.registeredServices").longValue() >= 1, result);
            assertTrue(JsonPath.<Number>read(result, "$.singleSignOnSessions").longValue() >= 1, result);
            assertTrue(JsonPath.<Number>read(result, "$.tickets").longValue() >= 1, result);
        }

        @Test
        void verifyFindTenant() throws Throwable {
            val tenant = new TenantDefinition();
            tenant.setId("tenant-" + UUID.randomUUID());
            tenant.setDescription("MCP tenant");
            tenant.setProperties(Map.<String, Object>of("cas.tgc.crypto.signing.key", "super-secret-signing-key"));
            tenantsManager.save(tenant);
            val sessionId = initialize(MCP_ADMIN);

            val found = send(MCP_ADMIN, sessionId, callToolRequest("findTenant", "{\"tenantId\":\"%s\"}".formatted(tenant.getId())));
            assertFalse(isToolError(found), found);
            val result = JsonPath.<String>read(found, "$.result.content[0].text");
            assertEquals("MCP tenant", JsonPath.read(result, "$.tenant.description"), result);
            assertEquals(List.of("cas.tgc.crypto.signing.key"), JsonPath.read(result, "$.tenant.overriddenSettings"), result);
            assertFalse(result.contains("super-secret-signing-key"), result);

            val missing = send(MCP_ADMIN, sessionId, callToolRequest("findTenant", "{\"tenantId\":\"unknown-tenant\"}"));
            val unknown = JsonPath.<String>read(missing, "$.result.content[0].text");
            assertTrue(JsonPath.<List<String>>read(unknown, "$.knownTenants").contains(tenant.getId()), unknown);
        }

        private String toolResult(final String sessionId, final String tool, final String serviceUrl) throws Exception {
            val response = send(MCP_ADMIN, sessionId,
                callToolRequest(tool, "{\"username\":\"casuser\",\"service\":\"%s\"}".formatted(serviceUrl)));
            assertFalse(isToolError(response), response);
            return JsonPath.read(response, "$.result.content[0].text");
        }

        @Test
        void verifyToolsRequireRole() throws Throwable {
            val sessionId = initialize(CAS_USER);
            assertTrue(listTools(CAS_USER).containsAll(CAS_TOOLS));
            val calls = List.of(
                callToolRequest("findService", "{\"serviceId\":1}"),
                callToolRequest("matchService", "{\"service\":\"https://mcp.example.org\"}"),
                callToolRequest("findTicket", "{\"ticketId\":\"TGT-1\"}"),
                callToolRequest("findSessions", "{\"username\":\"casuser\"}"),
                callToolRequest("findPerson", "{\"username\":\"casuser\"}"),
                callToolRequest("evaluateAccess", "{\"username\":\"casuser\",\"service\":\"https://mcp.example.org\"}"),
                callToolRequest("previewAttributeRelease", "{\"username\":\"casuser\",\"service\":\"https://mcp.example.org\"}"),
                callToolRequest("searchServices", "{\"query\":\"mcp\"}"),
                callToolRequest("findSessionsWithAttribute", "{\"attributeName\":\"mail\",\"attributeValue\":\"casuser@apereo.org\"}"),
                callToolRequest("findAuditRecords", "{\"username\":\"casuser\"}"),
                callToolRequest("findConsentDecisions", "{\"username\":\"casuser\"}"),
                callToolRequest("listMultifactorProviders", "{}"),
                callToolRequest("evaluateMultifactorTriggers", "{\"username\":\"casuser\",\"service\":\"https://mcp.example.org\"}"),
                callToolRequest("previewLogout", "{\"ticketId\":\"TGT-1\"}"),
                callToolRequest("getRegistryStatistics", "{}"),
                callToolRequest("findTenant", "{\"tenantId\":\"unknown\"}"),
                callToolRequest("findAuthenticationEvents", "{\"username\":\"casuser\"}"),
                callToolRequest("findTrustedDevices", "{\"username\":\"casuser\"}"),
                callToolRequest("findSurrogateAccounts", "{\"username\":\"casuser\"}"),
                callToolRequest("findOneTimeTokenAccounts", "{\"username\":\"casuser\"}"),
                callToolRequest("findWebAuthnDevices", "{\"username\":\"casuser\"}"),
                callToolRequest("findPasswordlessAccount", "{\"username\":\"casuser\"}"),
                callToolRequest("listIdentityProviders", "{}"),
                callToolRequest("findAuthorizableResources", "{\"namespace\":\"API\"}"),
                callToolRequest("searchSettings", "{\"query\":\"server\"}"),
                callToolRequest("previewInterrupt", "{\"username\":\"casuser\",\"service\":\"https://mcp.example.org\"}"),
                callToolRequest("evaluateAuthenticationRisk",
                    "{\"username\":\"casuser\",\"service\":\"https://mcp.example.org\",\"clientIpAddress\":\"192.0.2.10\",\"userAgent\":\"Firefox\"}"),
                callToolRequest("describeDeployment", "{}"),
                callToolRequest("findThrottledLogins", "{}"),
                callToolRequest("findAttributeSources", "{\"username\":\"casuser\"}"),
                callToolRequest("findAttributeDefinitions", "{}"),
                callToolRequest("validateServiceDefinition", "{\"definition\":\"{}\"}"),
                callToolRequest("explainLogin", "{\"username\":\"casuser\",\"service\":\"https://mcp.example.org\"}"),
                callToolRequest("explainExpiration", "{}"),
                callToolRequest("describeLoginFlow", "{}"),
                callToolRequest("previewValidationResponse", "{\"username\":\"casuser\",\"service\":\"https://mcp.example.org\"}"),
                callToolRequest("geolocateAddress", "{\"address\":\"192.0.2.10\"}"),
                callToolRequest("findOAuthTokens", "{\"username\":\"casuser\"}"),
                callToolRequest("findServiceHistory", "{\"serviceId\":1}"),
                callToolRequest("diffServiceVersions", "{\"serviceId\":1,\"fromVersion\":\"1.0\"}"),
                callToolRequest("findAccountStatus", "{\"username\":\"casuser\"}"),
                callToolRequest("inspectCertificate", "{\"certificate\":\"none\"}"),
                callToolRequest("decodeJwtTicket", "{\"token\":\"none\",\"service\":\"https://mcp.example.org\"}"),
                callToolRequest("checkAuthorization", "{\"username\":\"casuser\",\"resourceType\":\"document\",\"action\":\"can_read\"}"),
                callToolRequest("resolveOidcTrustChain", "{\"entityId\":\"https://rp.example.org\"}"),
                callToolRequest("findVerifiableCredentialStatus", "{\"username\":\"casuser\"}"),
                callToolRequest("findGroupMemberships", "{\"username\":\"casuser\"}"));
            for (val call : calls) {
                val response = send(CAS_USER, sessionId, call);
                assertTrue(isToolError(response), response);
            }
        }
    }
    
    @Nested
    @SpringBootTest(classes = BaseCasMcpTests.SharedTestConfiguration.class,
        properties = {
            "cas.server.prefix=https://cas.example.org/cas",
            "cas.mcp.oauth.required-attributes.mail=casuser@apereo.org"
        },
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    class OAuthTests extends BaseCasMcpTests {
        private static final String RESOURCE = "https://cas.example.org/cas/mcp";

        private static final String RESOURCE_METADATA = "https://cas.example.org/cas/.well-known/oauth-protected-resource/mcp";

        @Autowired
        @Qualifier(ServicesManager.BEAN_NAME)
        private ServicesManager servicesManager;

        @Autowired
        @Qualifier(TicketRegistry.BEAN_NAME)
        private TicketRegistry ticketRegistry;

        @Autowired
        @Qualifier("casMcpAuditor")
        private RecordingCasMcpAuditor casMcpAuditor;

        @Test
        void verifyAdministratorToken() throws Throwable {
            val clientId = registerOidcClient(servicesManager, true);
            val token = bearer(newAccessToken(ticketRegistry, clientId, Set.of("openid", "mcp:read"), Set.of(RESOURCE), Map.of(), Map.of()));
            val username = "agent-" + UUID.randomUUID();
            val response = send(token, initialize(token), callToolRequest("findPerson", "{\"username\":\"%s\"}".formatted(username)));
            assertFalse(isToolError(response), response);
            val operation = casMcpAuditor.getOperations()
                .stream()
                .filter(entry -> username.equals(entry.arguments().get("username")))
                .findFirst()
                .orElseThrow();
            assertEquals(CasMcpOperation.Outcome.SUCCESS, operation.outcome());
            assertEquals(clientId, operation.client());
            assertTrue(operation.operator().startsWith("agent-principal-"), operation::toString);
        }

        @Test
        void verifyResourceSchemeAndHostIgnoreCase() throws Throwable {
            val clientId = registerOidcClient(servicesManager, true);
            val token = bearer(newAccessToken(ticketRegistry, clientId, Set.of("mcp:read"), Set.of("HTTPS://CAS.Example.org/cas/mcp"),
                Map.of("memberOf", List.of("mcp-operators")), Map.of()));
            assertNotNull(initialize(token));
        }

        @Test
        void verifyInsufficientScope() throws Throwable {
            val clientId = registerOidcClient(servicesManager, true);
            val token = newAccessToken(ticketRegistry, clientId, Set.of("openid"), Set.of(RESOURCE),
                Map.of("memberOf", List.of("mcp-admins")), Map.of());
            mockMvc.perform(post(MCP_ENDPOINT)
                    .with(bearer(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .content(jsonRpcRequest("initialize", "{}")))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                    "Bearer error=\"insufficient_scope\", error_description=\"The access token does not grant the mcp:read scope\", "
                        + "scope=\"mcp:read\", resource_metadata=\"%s\"".formatted(RESOURCE_METADATA)));
        }

        @Test
        void verifyRefusedTokens() throws Throwable {
            val allowedClient = registerOidcClient(servicesManager, true);
            val disabledClient = registerOidcClient(servicesManager, false);
            val attributes = Map.<String, List<Object>>of("memberOf", List.of("mcp-admins"));
            val tokens = List.of(
                "AT-" + UUID.randomUUID(),
                "eyJhbGciOiJub25lIn0.eyJqdGkiOiJBVC0xIn0.",
                newAccessToken(ticketRegistry, allowedClient, Set.of("mcp:read"), Set.of(), attributes, Map.of()),
                newAccessToken(ticketRegistry, allowedClient, Set.of("mcp:read"), Set.of("https://cas.example.org/cas/mcp/other"), attributes, Map.of()),
                newAccessToken(ticketRegistry, disabledClient, Set.of("mcp:read"), Set.of(RESOURCE), attributes, Map.of()),
                newAccessToken(ticketRegistry, "unknown-" + UUID.randomUUID(), Set.of("mcp:read"), Set.of(RESOURCE), attributes, Map.of()),
                newAccessToken(ticketRegistry, allowedClient, Set.of("mcp:read"), Set.of(RESOURCE), attributes,
                    Map.of(OAuth20Constants.DPOP_CONFIRMATION, List.of("thumbprint"))));
            for (val token : tokens) {
                val challenge = mockMvc.perform(post(MCP_ENDPOINT)
                        .with(bearer(token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                        .content(jsonRpcRequest("initialize", "{}")))
                    .andExpect(status().isUnauthorized())
                    .andReturn()
                    .getResponse()
                    .getHeader(HttpHeaders.WWW_AUTHENTICATE);
                assertNotNull(challenge, token);
                assertTrue(challenge.startsWith("Bearer error=\"invalid_token\""), challenge);
                assertTrue(challenge.endsWith("resource_metadata=\"%s\"".formatted(RESOURCE_METADATA)), challenge);
            }
        }

        @Test
        void verifyBasicAuthenticationStillWorks() throws Throwable {
            assertNotNull(initialize(MCP_ADMIN));
        }

        @Test
        void verifyDPoPBoundToken() throws Throwable {
            val clientId = registerOidcClient(servicesManager, true);
            val key = new ECKeyGenerator(Curve.P_256).generate();
            val token = newAccessToken(ticketRegistry, clientId, Set.of("mcp:read"), Set.of(RESOURCE), Map.of(),
                Map.of(OAuth20Constants.DPOP_CONFIRMATION, List.of(key.computeThumbprint().toString())));
            val proofs = new DefaultDPoPProofFactory(key, JWSAlgorithm.ES256);
            val dpop = dpop(token, proofs);
            val username = "agent-" + UUID.randomUUID();
            val response = send(dpop, initialize(dpop), callToolRequest("findPerson", "{\"username\":\"%s\"}".formatted(username)));
            assertFalse(isToolError(response), response);

            val downgraded = refuse(bearer(token));
            assertTrue(downgraded.startsWith("Bearer error=\"invalid_token\""), downgraded);
            assertTrue(downgraded.endsWith("resource_metadata=\"%s\"".formatted(RESOURCE_METADATA)), downgraded);

            val target = URI.create("http://localhost" + MCP_ENDPOINT);
            val presented = new DPoPAccessToken(token);
            val proof = proofs.createDPoPJWT("POST", target, presented).serialize();
            mockMvc.perform(post(MCP_ENDPOINT)
                    .with(dpop(token, proof))
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .content(jsonRpcRequest("initialize", """
                        {"protocolVersion":"2025-11-25","capabilities":{},"clientInfo":{"name":"cas-tests","version":"1.0.0"}}
                        """)))
                .andExpect(status().isOk());
            val invalidProofs = new ArrayList<String>();
            invalidProofs.add(null);
            invalidProofs.add(proof);
            invalidProofs.add(new DefaultDPoPProofFactory(new ECKeyGenerator(Curve.P_256).generate(), JWSAlgorithm.ES256)
                .createDPoPJWT("POST", target, presented).serialize());
            invalidProofs.add(proofs.createDPoPJWT("POST", target, new DPoPAccessToken("AT-" + UUID.randomUUID())).serialize());
            invalidProofs.add(proofs.createDPoPJWT("GET", target, presented).serialize());
            invalidProofs.add(proofs.createDPoPJWT("POST", URI.create("http://localhost/other"), presented).serialize());
            for (val invalidProof : invalidProofs) {
                val challenge = refuse(dpop(token, invalidProof));
                assertTrue(challenge.startsWith("DPoP error=\"invalid_dpop_proof\""), challenge);
                assertTrue(challenge.contains("algs=\"RS256 RS384 RS512 ES256 ES384 ES512\""), challenge);
                assertTrue(challenge.endsWith("resource_metadata=\"%s\"".formatted(RESOURCE_METADATA)), challenge);
            }

            val unbound = newAccessToken(ticketRegistry, clientId, Set.of("mcp:read"), Set.of(RESOURCE), Map.of(), Map.of());
            val challenge = refuse(dpop(unbound, proofs));
            assertTrue(challenge.startsWith("DPoP error=\"invalid_token\""), challenge);
            assertTrue(challenge.endsWith("resource_metadata=\"%s\"".formatted(RESOURCE_METADATA)), challenge);
        }

        @Test
        void verifyCertificateBoundToken() throws Throwable {
            val clientId = registerOidcClient(servicesManager, true);
            val encoding = RandomUtils.randomAlphanumeric(64).getBytes(StandardCharsets.UTF_8);
            val thumbprint = Base64.getUrlEncoder().withoutPadding().encodeToString(MessageDigest.getInstance("SHA-256").digest(encoding));
            val token = newAccessToken(ticketRegistry, clientId, Set.of("mcp:read"), Set.of(RESOURCE), Map.of(),
                Map.of(OAuth20Constants.X509_CERTIFICATE_DIGEST, List.of(thumbprint)));
            val certificate = mock(X509Certificate.class);
            when(certificate.getEncoded()).thenReturn(encoding);
            val otherCertificate = mock(X509Certificate.class);
            when(otherCertificate.getEncoded()).thenReturn(RandomUtils.randomAlphanumeric(64).getBytes(StandardCharsets.UTF_8));

            for (val credentials : List.of(bearer(token), certificate(bearer(token), otherCertificate))) {
                val challenge = refuse(credentials);
                assertTrue(challenge.startsWith("Bearer error=\"invalid_token\""), challenge);
                assertTrue(challenge.endsWith("resource_metadata=\"%s\"".formatted(RESOURCE_METADATA)), challenge);
            }
            val bound = certificate(bearer(token), certificate);
            val response = send(bound, initialize(bound), callToolRequest("findPerson", "{\"username\":\"casuser\"}"));
            assertFalse(isToolError(response), response);
        }

        private String refuse(final RequestPostProcessor credentials) throws Exception {
            val challenge = mockMvc.perform(post(MCP_ENDPOINT)
                    .with(credentials)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .content(jsonRpcRequest("initialize", "{}")))
                .andExpect(status().isUnauthorized())
                .andReturn()
                .getResponse()
                .getHeader(HttpHeaders.WWW_AUTHENTICATE);
            assertNotNull(challenge);
            return challenge;
        }
    }

    @Nested
    @SpringBootTest(classes = BaseCasMcpTests.SharedTestConfiguration.class,
        properties = "CasFeatureModule.AI.mcp-oauth.enabled=false",
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    class OAuthDisabledTests extends BaseCasMcpTests {
        @Autowired
        @Qualifier(ServicesManager.BEAN_NAME)
        private ServicesManager servicesManager;

        @Autowired
        @Qualifier(TicketRegistry.BEAN_NAME)
        private TicketRegistry ticketRegistry;

        @Test
        void verifyAccessTokensAreNotAccepted() throws Throwable {
            assertFalse(webApplicationContext.containsBean("casMcpOAuthEndpointConfigurer"));
            assertFalse(webApplicationContext.containsBean("casMcpProtectedResourceMetadataController"));
            val clientId = registerOidcClient(servicesManager, true);
            val token = newAccessToken(ticketRegistry, clientId, Set.of("mcp:read"), Set.of("https://cas.example.org:8443/cas/mcp"),
                Map.of("memberOf", List.of("mcp-admins")), Map.of());
            val challenges = mockMvc.perform(post(MCP_ENDPOINT)
                    .with(bearer(token))
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .content(jsonRpcRequest("initialize", "{}")))
                .andExpect(status().isUnauthorized())
                .andReturn()
                .getResponse()
                .getHeaders(HttpHeaders.WWW_AUTHENTICATE);
            assertEquals(basicChallenge(), challenges);
            mockMvc.perform(get("/.well-known/oauth-protected-resource/mcp")).andExpect(status().is4xxClientError());
        }
    }

    @Nested
    @SpringBootTest(classes = BaseCasMcpTests.SharedTestConfiguration.class,
        properties = "CasFeatureModule.AI.mcp.enabled=false",
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    class FeatureDisabledTests extends BaseCasMcpTests {
        @Test
        void verifyToolsAreNotRegistered() {
            assertFalse(webApplicationContext.containsBean("casServiceManagementTools"));
            assertFalse(webApplicationContext.containsBean("casTicketRegistryTools"));
            assertFalse(webApplicationContext.containsBean("casPersonDirectoryTools"));
            assertFalse(webApplicationContext.containsBean("casServiceAccessTools"));
            assertFalse(webApplicationContext.containsBean("casAuditTools"));
            assertFalse(webApplicationContext.containsBean("casConsentTools"));
            assertFalse(webApplicationContext.containsBean("casMultifactorAuthenticationTools"));
            assertFalse(webApplicationContext.containsBean("casSingleLogoutTools"));
            assertFalse(webApplicationContext.containsBean("casServerStatisticsTools"));
            assertFalse(webApplicationContext.containsBean("casTenantTools"));
            assertFalse(webApplicationContext.containsBean("casSamlIdPMetadataTools"));
            assertFalse(webApplicationContext.containsBean("casOidcTools"));
            assertFalse(webApplicationContext.containsBean("casAuthenticationEventTools"));
            assertFalse(webApplicationContext.containsBean("casTrustedDeviceTools"));
            assertFalse(webApplicationContext.containsBean("casSurrogateTools"));
            assertFalse(webApplicationContext.containsBean("casInterruptTools"));
            assertFalse(webApplicationContext.containsBean("casOneTimeTokenTools"));
            assertFalse(webApplicationContext.containsBean("casWebAuthnTools"));
            assertFalse(webApplicationContext.containsBean("casPasswordlessTools"));
            assertFalse(webApplicationContext.containsBean("casDelegatedAuthenticationTools"));
            assertFalse(webApplicationContext.containsBean("casHeimdallTools"));
            assertFalse(webApplicationContext.containsBean("casSettingResources"));
            assertFalse(webApplicationContext.containsBean("casSettingTools"));
            assertFalse(webApplicationContext.containsBean("casMcpAuditAdvisor"));
            assertFalse(webApplicationContext.containsBean("casAuthenticationRiskTools"));
            assertFalse(webApplicationContext.containsBean("casMcpEvaluationContextFactory"));
            assertFalse(webApplicationContext.containsBean("casMcpEndpointConfigurer"));
            assertFalse(webApplicationContext.containsBean("casMcpOAuthEndpointConfigurer"));
            assertFalse(webApplicationContext.containsBean("casMcpProtectedResourceMetadataController"));
            assertFalse(webApplicationContext.containsBean("casDeploymentTools"));
            assertFalse(webApplicationContext.containsBean("casThrottleTools"));
            assertFalse(webApplicationContext.containsBean("casAttributeTools"));
            assertFalse(webApplicationContext.containsBean("casLoginExplanationTools"));
            assertFalse(webApplicationContext.containsBean("casServiceResources"));
            assertFalse(webApplicationContext.containsBean("casAdministrationTools"));
            assertFalse(webApplicationContext.containsBean("casOAuthAdministrationTools"));
            assertFalse(webApplicationContext.containsBean("casConsentAdministrationTools"));
            assertFalse(webApplicationContext.containsBean("casTrustedDeviceAdministrationTools"));
            assertFalse(webApplicationContext.containsBean("casOneTimeTokenAdministrationTools"));
            assertFalse(webApplicationContext.containsBean("casWebAuthnAdministrationTools"));
            List.of("casTicketExpirationTools", "casWebflowTools", "casValidationTools", "casGeoLocationTools", "casOAuthTools",
                    "casServiceHistoryTools", "casPasswordManagementTools", "casX509Tools", "casJwtTokenTools", "casOidcFederationTools",
                    "casVerifiableCredentialTools", "casGroupMembershipTools", "casServiceAdministrationTools",
                    "casNotificationAdministrationTools", "casSamlIdPAdministrationTools", "casPasswordManagementAdministrationTools")
                .forEach(bean -> assertFalse(webApplicationContext.containsBean(bean), bean));
        }
    }

    @Nested
    @SpringBootTest(classes = BaseCasMcpTests.SharedTestConfiguration.class,
        properties = {
            "CasFeatureModule.AI.mcp-write.enabled=true",
            "cas.mcp.oauth.operator-required-attributes.mail=casuser@apereo.org"
        },
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    class WriteToolsTests extends BaseCasMcpTests {
        private static final String RESOURCE = "https://cas.example.org:8443/cas/mcp";

        @Autowired
        @Qualifier(ServicesManager.BEAN_NAME)
        private ServicesManager servicesManager;

        @Autowired
        @Qualifier(TicketRegistry.BEAN_NAME)
        private TicketRegistry ticketRegistry;

        @Test
        void verifyWriteToolsAreListed() throws Throwable {
            val response = send(MCP_OPERATOR, initialize(MCP_OPERATOR), jsonRpcRequest("tools/list", "{}"));
            val tools = JsonPath.<List<String>>read(response, "$.result.tools[*].name");
            assertTrue(tools.containsAll(WRITE_TOOLS), response);
            for (val tool : WRITE_TOOLS) {
                val prefix = "$.result.tools[?(@.name == '%s')]".formatted(tool);
                assertEquals(List.of(false), JsonPath.read(response, prefix + ".annotations.readOnlyHint"), response);
                assertEquals(List.of(!NON_DESTRUCTIVE_WRITE_TOOLS.contains(tool)), JsonPath.read(response, prefix + ".annotations.destructiveHint"), response);
                assertFalse(JsonPath.<List<Object>>read(response, prefix + ".outputSchema").isEmpty(), tool);
                assertEquals(List.of(), JsonPath.read(response, prefix + ".inputSchema.properties.exchange"), response);
                assertEquals(List.of(), JsonPath.read(response, prefix + ".inputSchema.properties.request"), response);
            }
        }

        @Test
        void verifyWriteToolsRequireOperatorRole() throws Throwable {
            val sessionId = initialize(MCP_ADMIN);
            val calls = List.of(
                callToolRequest("revokeSessions", "{\"username\":\"casuser\"}"),
                callToolRequest("releaseThrottledLogins", "{\"username\":\"casuser\"}"),
                callToolRequest("setServiceEnabled", "{\"serviceId\":1,\"enabled\":false}"),
                callToolRequest("setLogLevel", "{\"loggerName\":\"org.apereo.cas\",\"level\":\"DEBUG\"}"),
                callToolRequest("revokeOAuthTokens", "{\"username\":\"casuser\"}"),
                callToolRequest("revokeConsentDecisions", "{\"username\":\"casuser\"}"),
                callToolRequest("removeTrustedDevices", "{\"username\":\"casuser\"}"),
                callToolRequest("removeOneTimeTokenAccounts", "{\"username\":\"casuser\"}"),
                callToolRequest("removeWebAuthnDevices", "{\"username\":\"casuser\"}"),
                callToolRequest("rotateClientSecret", "{\"clientId\":\"unknown\"}"),
                callToolRequest("saveServiceDefinition", "{\"definition\":\"{}\"}"),
                callToolRequest("refreshSamlMetadata", "{\"entityId\":\"https://sp.example.org\"}"),
                callToolRequest("unlockAccount", "{\"username\":\"casuser\"}"),
                callToolRequest("sendTestNotification", "{\"username\":\"casuser\",\"channel\":\"EMAIL\",\"from\":\"cas@example.org\"}"));
            for (val call : calls) {
                assertTrue(isToolError(send(MCP_ADMIN, sessionId, call)), call);
            }
        }

        @Test
        void verifyFindOAuthTokensAndRotateClientSecret() throws Throwable {
            val clientId = registerOidcClient(servicesManager, true);
            val token = newAccessToken(ticketRegistry, clientId, Set.of("mcp:read"), Set.of(RESOURCE), Map.of(), Map.of());
            val tokens = send(MCP_ADMIN, initialize(MCP_ADMIN), callToolRequest("findOAuthTokens", "{\"clientId\":\"%s\"}".formatted(clientId)));
            assertFalse(isToolError(tokens), tokens);
            assertEquals(1, JsonPath.<Number>read(tokens, "$.result.structuredContent.count").intValue(), tokens);
            assertEquals("ACCESS_TOKEN", JsonPath.read(tokens, "$.result.structuredContent.tokens[0].kind"), tokens);
            assertTrue(JsonPath.<String>read(tokens, "$.result.structuredContent.tokens[0].reference").startsWith("token:"), tokens);
            assertFalse(tokens.contains(token), tokens);

            val operatorSession = initialize(MCP_OPERATOR);
            val first = send(MCP_OPERATOR, operatorSession, callToolRequest("rotateClientSecret", "{\"clientId\":\"%s\"}".formatted(clientId)));
            assertFalse(isToolError(first), first);
            val firstSecret = JsonPath.<String>read(first, "$.result.structuredContent.clientSecret");
            assertFalse(firstSecret.isBlank(), first);
            assertEquals(0, JsonPath.<Number>read(first, "$.result.structuredContent.previousSecrets").intValue(), first);

            val second = send(MCP_OPERATOR, operatorSession,
                callToolRequest("rotateClientSecret", "{\"clientId\":\"%s\",\"gracePeriod\":\"PT1H\",\"expiresIn\":\"P30D\"}".formatted(clientId)));
            assertFalse(isToolError(second), second);
            assertEquals(1, JsonPath.<Number>read(second, "$.result.structuredContent.previousSecrets").intValue(), second);
            assertNotNull(JsonPath.read(second, "$.result.structuredContent.previousSecretsExpireAt"), second);
            assertNotNull(JsonPath.read(second, "$.result.structuredContent.clientSecretExpiresAt"), second);
            val service = (OidcRegisteredService) servicesManager.findServiceBy(
                JsonPath.<Number>read(second, "$.result.structuredContent.serviceId").longValue());
            assertEquals(2, service.getClientSecrets().size());
            assertTrue(service.getClientSecrets().stream().anyMatch(secret -> firstSecret.equals(secret.getValue()) && !secret.isWithoutExpiration()));

            val refused = send(MCP_OPERATOR, operatorSession,
                callToolRequest("rotateClientSecret", "{\"clientId\":\"%s\",\"gracePeriod\":\"soon\"}".formatted(clientId)));
            assertNotNull(JsonPath.read(refused, "$.result.structuredContent.reason"), refused);
        }

        @Test
        void verifyOperatorRevokesOAuthTokens() throws Throwable {
            val clientId = registerOidcClient(servicesManager, true);
            val revoked = newAccessToken(ticketRegistry, clientId, Set.of("mcp:read"), Set.of(RESOURCE), Map.of(), Map.of());
            val response = send(MCP_OPERATOR, initialize(MCP_OPERATOR),
                callToolRequest("revokeOAuthTokens", "{\"clientId\":\"%s\"}".formatted(clientId)));
            assertFalse(isToolError(response), response);
            assertEquals(1, JsonPath.<Number>read(response, "$.result.structuredContent.accessTokens").intValue(), response);
            assertFalse(response.contains(revoked), response);
            assertNull(ticketRegistry.getTicket(revoked));
        }

        @Test
        void verifyAccessTokenNeedsWriteScopeForOperatorRole() throws Throwable {
            val clientId = registerOidcClient(servicesManager, true);
            val logger = "{\"loggerName\":\"org.apereo.cas.mcp.%s\",\"level\":\"INFO\"}".formatted(RandomUtils.randomAlphabetic(12));
            val operator = bearer(newAccessToken(ticketRegistry, clientId, Set.of("mcp:read", "mcp:write"), Set.of(RESOURCE), Map.of(), Map.of()));
            val allowed = send(operator, initialize(operator), callToolRequest("setLogLevel", logger));
            assertFalse(isToolError(allowed), allowed);
            assertEquals("INFO", JsonPath.read(allowed, "$.result.structuredContent.level"), allowed);
            assertTrue(isToolError(send(operator, initialize(operator), callToolRequest("findPerson", "{\"username\":\"casuser\"}"))));

            val reader = bearer(newAccessToken(ticketRegistry, clientId, Set.of("mcp:read"), Set.of(RESOURCE), Map.of(), Map.of()));
            val readerSession = initialize(reader);
            mockMvc.perform(post(MCP_ENDPOINT)
                    .with(reader)
                    .header(MCP_SESSION_ID, readerSession)
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM)
                    .content(callToolRequest("setLogLevel", logger)))
                .andExpect(status().isForbidden())
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE,
                    "Bearer error=\"insufficient_scope\", error_description=\"The tool changes CAS and requires the mcp:write scope\", "
                        + "scope=\"mcp:read mcp:write\", resource_metadata=\"https://cas.example.org:8443/cas/.well-known/oauth-protected-resource/mcp\""));
            assertTrue(isToolError(send(reader, readerSession, callToolRequest("findPerson", "{\"username\":\"casuser\"}"))));
        }

        @Test
        void verifyProtectedResourceMetadataListsWriteScope() throws Throwable {
            mockMvc.perform(get("/.well-known/oauth-protected-resource/mcp").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scopes_supported.length()").value(2))
                .andExpect(jsonPath("$.scopes_supported[0]").value("mcp:read"))
                .andExpect(jsonPath("$.scopes_supported[1]").value("mcp:write"));
        }
    }

    private static List<String> basicChallenge() throws Exception {
        val entryPoint = new BasicAuthenticationEntryPoint();
        entryPoint.setRealmName(CasMcpAuthenticationEntryPoint.BASIC_REALM);
        val response = new MockHttpServletResponse();
        entryPoint.commence(new MockHttpServletRequest(), response, new InsufficientAuthenticationException("none"));
        return response.getHeaders(HttpHeaders.WWW_AUTHENTICATE);
    }

    private static RequestPostProcessor bearer(final String token) {
        return request -> {
            request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            return request;
        };
    }

    private static RequestPostProcessor dpop(final String token, final DPoPProofFactory proofs) {
        return request -> {
            request.addHeader(HttpHeaders.AUTHORIZATION, "DPoP " + token);
            request.addHeader(OAuth20Constants.DPOP, FunctionUtils.doUnchecked(() -> proofs.createDPoPJWT(request.getMethod(),
                URI.create(request.getRequestURL().toString()), new DPoPAccessToken(token)).serialize()));
            return request;
        };
    }

    private static RequestPostProcessor dpop(final String token, final @Nullable String proof) {
        return request -> {
            request.addHeader(HttpHeaders.AUTHORIZATION, "DPoP " + token);
            if (proof != null) {
                request.addHeader(OAuth20Constants.DPOP, proof);
            }
            return request;
        };
    }

    private static RequestPostProcessor certificate(final RequestPostProcessor credentials, final X509Certificate certificate) {
        return request -> {
            request.setAttribute("jakarta.servlet.request.X509Certificate", new X509Certificate[]{certificate});
            return credentials.postProcessRequest(request);
        };
    }

    private static String registerOidcClient(final ServicesManager servicesManager, final boolean enabled) {
        val clientId = "agent-" + UUID.randomUUID();
        val service = new OidcRegisteredService();
        service.setId(ThreadLocalRandom.current().nextLong(1, Integer.MAX_VALUE));
        service.setName("Agent-" + service.getId());
        service.setServiceId("^https://agent.example.org/.*");
        service.setClientId(clientId);
        service.setAccessStrategy(new DefaultRegisteredServiceAccessStrategy(enabled, true));
        servicesManager.save(service);
        return clientId;
    }

    private static String newAccessToken(final TicketRegistry ticketRegistry, final String clientId, final Set<String> scopes,
                                         final Set<String> resources, final Map<String, List<Object>> principalAttributes,
                                         final Map<String, List<Object>> authenticationAttributes)
            throws Exception {
        val principal = RegisteredServiceTestUtils.getPrincipal("agent-principal-" + UUID.randomUUID(), principalAttributes);
        val authentication = RegisteredServiceTestUtils.getAuthentication(principal, authenticationAttributes);
        val ticketGrantingTicket = new TicketGrantingTicketImpl(new DefaultUniqueTicketIdGenerator().getNewTicketId(TicketGrantingTicket.PREFIX),
            authentication, NeverExpiresExpirationPolicy.INSTANCE);
        val id = new DefaultUniqueTicketIdGenerator().getNewTicketId(OAuth20AccessToken.PREFIX);
        val accessToken = new OAuth20DefaultAccessToken(id, RegisteredServiceTestUtils.getService("https://agent.example.org/callback"),
            authentication, NeverExpiresExpirationPolicy.INSTANCE, ticketGrantingTicket, id, scopes, clientId, Map.of(),
            OAuth20ResponseTypes.CODE, OAuth20GrantTypes.AUTHORIZATION_CODE, List.of());
        accessToken.setResources(resources);
        ticketRegistry.addTicket(accessToken);
        return id;
    }
}
