package org.apereo.cas.support.oauth.web.endpoints;

import module java.base;
import org.apereo.cas.AbstractOAuth20Tests;
import org.apereo.cas.CasProtocolConstants;
import org.apereo.cas.authentication.Authentication;
import org.apereo.cas.authentication.CoreAuthenticationTestUtils;
import org.apereo.cas.authentication.principal.Principal;
import org.apereo.cas.mock.MockTicketGrantingTicket;
import org.apereo.cas.services.DefaultRegisteredServiceProperty;
import org.apereo.cas.services.RegisteredServiceProperty.RegisteredServiceProperties;
import org.apereo.cas.support.oauth.OAuth20ClientAuthenticationMethods;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.profile.DefaultOAuth20UserProfile;
import org.apereo.cas.support.oauth.services.DefaultRegisteredServiceOAuthTokenExchangePolicy;
import org.apereo.cas.support.oauth.services.OAuthRegisteredService;
import org.apereo.cas.support.oauth.util.OAuth20Utils;
import org.apereo.cas.support.oauth.web.response.accesstoken.response.OAuth20JwtAccessTokenEncoder;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessToken;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessTokenExpirationPolicy;
import org.apereo.cas.ticket.code.OAuth20DefaultOAuthCodeFactory;
import org.apereo.cas.ticket.device.OAuth20DeviceUserCode;
import org.apereo.cas.ticket.refreshtoken.OAuth20DefaultRefreshTokenFactory;
import org.apereo.cas.ticket.refreshtoken.OAuth20RefreshToken;
import org.apereo.cas.util.CollectionUtils;
import org.apereo.cas.util.DefaultUniqueTicketIdGenerator;
import org.apereo.cas.util.EncodingUtils;
import org.apereo.cas.util.RandomUtils;
import org.apereo.cas.util.crypto.CertUtils;
import org.apereo.cas.util.crypto.CipherExecutor;
import org.apereo.cas.util.http.HttpUtils;
import org.apereo.cas.web.cookie.CasCookieBuilder;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jose.util.X509CertUtils;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.oauth2.sdk.dpop.DefaultDPoPProofFactory;
import lombok.val;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.apache.hc.core5.http.HttpStatus;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.security.cert.X509Certificate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;

/**
 * This class tests the {@link OAuth20AccessTokenEndpointController} class.
 *
 * @author Jerome Leleu
 * @since 3.5.2
 */
@Tag("OAuthWeb")
class OAuth20AccessTokenEndpointControllerTests {

    @Nested
    @TestPropertySource(properties = "cas.authn.oidc.discovery.scopes=openid,profile,create,email,read,update")
    class MvcTests extends AbstractOAuth20Tests {
        private MockMvc mvc;

        @BeforeEach
        void setup() {
            mvc = MockMvcBuilders
                .webAppContextSetup(applicationContext)
                .defaultRequest(get("/")
                    .contextPath("/cas")
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_PLAIN)
                    .contentType(MediaType.APPLICATION_JSON))
                .build();
        }

        @Test
        void verifyClientCredentialsWithTlsEnabled() throws Throwable {
            val service = getRegisteredService(OAuth20GrantTypes.CLIENT_CREDENTIALS);
            service.setTokenEndpointAuthenticationMethod(OAuth20ClientAuthenticationMethods.TLS_CLIENT_AUTH.getType());
            servicesManager.save(service);
            val certificate = CertUtils.readCertificate(new ClassPathResource("RSA1024x509Cert.pem").getInputStream());
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .queryParam(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.name())
                    .requestAttr("jakarta.servlet.request.X509Certificate", new X509Certificate[]{certificate}))
                .andExpect(status().isUnauthorized());

            service.setTlsClientAuthSubjectDn("CN=other.org,OU=CAS,O=Apereo,L=Gilbert,ST=AZ,C=US");
            servicesManager.save(service);
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .queryParam(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.name())
                    .requestAttr("jakarta.servlet.request.X509Certificate", new X509Certificate[]{certificate}))
                .andExpect(status().isUnauthorized());

            service.setTlsClientAuthSubjectDn("CN=apereo.org,OU=CAS,O=Apereo,L=Gilbert,ST=AZ,C=US");
            servicesManager.save(service);
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .queryParam(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.name())
                    .requestAttr("jakarta.servlet.request.X509Certificate", new X509Certificate[]{certificate}))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").exists())
                .andReturn();
        }

        @Test
        void verifyAuthorizationCodeWithTlsIsCertificateBound() throws Throwable {
            val service = getRegisteredService(OAuth20GrantTypes.AUTHORIZATION_CODE);
            service.setTokenEndpointAuthenticationMethod(OAuth20ClientAuthenticationMethods.TLS_CLIENT_AUTH.getType());
            service.setTlsClientAuthSubjectDn("CN=([^,]+),OU=CAS,O=Apereo,L=Gilbert,ST=AZ,C=US");
            servicesManager.save(service);
            val certificate = CertUtils.readCertificate(new ClassPathResource("RSA1024x509Cert.pem").getInputStream());
            val certificates = new X509Certificate[]{certificate};
            val code = addCode(createPrincipal(), service);
            val accessToken = mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .queryParam(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.getType())
                    .queryParam(OAuth20Constants.REDIRECT_URI, service.getServiceId())
                    .queryParam(OAuth20Constants.CODE, code.getId())
                    .requestAttr("jakarta.servlet.request.X509Certificate", certificates))
                .andExpect(status().isOk())
                .andReturn().getModelAndView().getModel().get(OAuth20Constants.ACCESS_TOKEN).toString();
            val ticket = ticketRegistry.getTicket(accessToken, OAuth20AccessToken.class);
            val thumbprint = X509CertUtils.computeSHA256Thumbprint(certificate).toString();
            assertEquals(thumbprint, OAuth20Utils.getBoundCertificateThumbprint(ticket).orElseThrow());
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.INTROSPECTION_URL)
                    .param(OAuth20Constants.TOKEN, accessToken)
                    .headers(HttpUtils.createBasicAuthHeaders(service.getClientId(), service.getClientSecrets().getFirst().getValue())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cnf.x5t#S256").value(thumbprint));

            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.PROFILE_URL)
                    .header(HttpHeaders.AUTHORIZATION, OAuth20Constants.TOKEN_TYPE_BEARER + ' ' + accessToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_TOKEN))
                .andExpect(header().string(HttpHeaders.WWW_AUTHENTICATE, org.hamcrest.Matchers.startsWith("Bearer error=\"invalid_token\"")));
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.PROFILE_URL)
                    .header(HttpHeaders.AUTHORIZATION, OAuth20Constants.TOKEN_TYPE_BEARER + ' ' + accessToken)
                    .requestAttr("jakarta.servlet.request.X509Certificate", certificates))
                .andExpect(status().isOk());
        }

        @Test
        void verifyClientWithCertificateBoundAccessTokensRequiresTls() throws Throwable {
            val service = getRegisteredService(OAuth20GrantTypes.AUTHORIZATION_CODE);
            service.setTlsClientCertificateBoundAccessTokens(true);
            service.setTlsClientAuthSubjectDn("CN=apereo.org,OU=CAS,O=Apereo,L=Gilbert,ST=AZ,C=US");
            servicesManager.save(service);
            val code = addCode(createPrincipal(), service);
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .queryParam(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .queryParam(OAuth20Constants.CLIENT_SECRET, service.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.getType())
                    .queryParam(OAuth20Constants.REDIRECT_URI, service.getServiceId())
                    .queryParam(OAuth20Constants.CODE, code.getId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_REQUEST));

            val certificate = CertUtils.readCertificate(new ClassPathResource("RSA1024x509Cert.pem").getInputStream());
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .queryParam(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.getType())
                    .queryParam(OAuth20Constants.REDIRECT_URI, service.getServiceId())
                    .queryParam(OAuth20Constants.CODE, code.getId())
                    .requestAttr("jakarta.servlet.request.X509Certificate", new X509Certificate[]{certificate}))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").exists());
        }

        @Test
        void verifyClientCredentialsWithTlsUnknown() throws Throwable {
            val service = getRegisteredService(OAuth20GrantTypes.CLIENT_CREDENTIALS);
            service.setTokenEndpointAuthenticationMethod("unknown");
            servicesManager.save(service);
            val certificate = CertUtils.readCertificate(new ClassPathResource("RSA1024x509Cert.pem").getInputStream());
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .queryParam(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.name())
                    .requestAttr("jakarta.servlet.request.X509Certificate", new X509Certificate[]{certificate}))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.access_token").doesNotExist())
                .andReturn();
        }

        @Test
        void verifyX509ClientCredentialsFailsToPassIP() throws Throwable {
            val service = getRegisteredService(OAuth20GrantTypes.CLIENT_CREDENTIALS);
            service.setJwtAccessToken(true);
            service.setTokenEndpointAuthenticationMethod(OAuth20ClientAuthenticationMethods.TLS_CLIENT_AUTH.getType());
            service.setTlsClientAuthSanIp("1.2.3.4");
            servicesManager.save(service);
            val certificate = CertUtils.readCertificate(new ClassPathResource("RSA1024x509Cert.pem").getInputStream());
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .queryParam(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.name())
                    .requestAttr("jakarta.servlet.request.X509Certificate", new X509Certificate[]{certificate}))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.access_token").doesNotExist());
        }

        @Test
        void verifyX509ClientCredentialsAsJWT() throws Throwable {
            val service = getRegisteredService(OAuth20GrantTypes.CLIENT_CREDENTIALS);
            service.setJwtAccessToken(true);
            service.setTokenEndpointAuthenticationMethod(OAuth20ClientAuthenticationMethods.TLS_CLIENT_AUTH.getType());
            service.setTlsClientAuthSubjectDn("CN=apereo.org,OU=CAS,O=Apereo,L=Gilbert,ST=AZ,C=US");
            servicesManager.save(service);
            val certificate = CertUtils.readCertificate(new ClassPathResource("RSA1024x509Cert.pem").getInputStream());
            val accessToken = mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .queryParam(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.name())
                    .requestAttr("jakarta.servlet.request.X509Certificate", new X509Certificate[]{certificate}))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").exists())
                .andExpect(request().attribute(OAuth20Constants.REQUEST_ATTRIBUTE_ACCESS_TOKEN_REQUEST, Boolean.TRUE))
                .andReturn()
                .getModelAndView()
                .getModel()
                .get("access_token");

            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.INTROSPECTION_URL)
                    .param(OAuth20Constants.TOKEN, accessToken.toString())
                    .headers(HttpUtils.createBasicAuthHeaders(service.getClientId(), service.getClientSecrets().getFirst().getValue()))
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cnf.x5t#S256").value(X509CertUtils.computeSHA256Thumbprint(certificate).toString()))
                .andReturn();

        }

        @Test
        void verifyClientCredentialsWithBasicAuth() throws Throwable {
            val service = getRegisteredService(OAuth20GrantTypes.CLIENT_CREDENTIALS);
            service.setJwtAccessToken(true);
            service.setTokenEndpointAuthenticationMethod(OAuth20ClientAuthenticationMethods.CLIENT_SECRET_BASIC.getType());
            servicesManager.save(service);
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .headers(HttpUtils.createBasicAuthHeaders(service.getClientId(), service.getClientSecrets().getFirst().getValue()))
                    .queryParam(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.name()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").exists())
                .andReturn();
        }

        @Test
        void verifyClientCredentialsWithFormPost() throws Throwable {
            val service = getRegisteredService(OAuth20GrantTypes.CLIENT_CREDENTIALS);
            service.setJwtAccessToken(true);
            service.setTokenEndpointAuthenticationMethod(OAuth20ClientAuthenticationMethods.CLIENT_SECRET_POST.getType());
            servicesManager.save(service);
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .param(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, service.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.name()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").exists())
                .andReturn();
        }

        @Test
        void verifyClientCredentialsWithResource() throws Throwable {
            val service = getRegisteredService(OAuth20GrantTypes.CLIENT_CREDENTIALS);
            val resource = "https://api.example.org/";
            service.setAllowedResources(Set.of(resource));
            servicesManager.save(service);
            val accessToken = mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .headers(HttpUtils.createBasicAuthHeaders(service.getClientId(), service.getClientSecret()))
                    .queryParam(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.name())
                    .queryParam(OAuth20Constants.RESOURCE, resource))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").exists())
                .andReturn()
                .getModelAndView()
                .getModel()
                .get("access_token");

            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.INTROSPECTION_URL)
                    .param(OAuth20Constants.TOKEN, accessToken.toString())
                    .headers(HttpUtils.createBasicAuthHeaders(service.getClientId(), service.getClientSecret())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aud[0]").value(service.getClientId()))
                .andExpect(jsonPath("$.aud[1]").value(resource));
        }

        @Test
        void verifyClientCredentialsWithUnauthorizedResource() throws Throwable {
            val service = getRegisteredService(OAuth20GrantTypes.CLIENT_CREDENTIALS);
            service.setAllowedResources(Set.of("https://api.example.org/"));
            servicesManager.save(service);
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .headers(HttpUtils.createBasicAuthHeaders(service.getClientId(), service.getClientSecret()))
                    .queryParam(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.name())
                    .queryParam(OAuth20Constants.RESOURCE, "https://other.example.org/"))
                .andExpect(status().is4xxClientError())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_TARGET))
                .andExpect(jsonPath("$.access_token").doesNotExist());
        }

        @Test
        void verifyClientCredentialsUnauthorized() throws Throwable {
            val service = getRegisteredService(OAuth20GrantTypes.CLIENT_CREDENTIALS);
            service.setJwtAccessToken(true);
            service.setTokenEndpointAuthenticationMethod("authn_method_invalid");
            servicesManager.save(service);
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .param(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, service.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.name()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.access_token").doesNotExist())
                .andReturn();
        }

        @Test
        void verifyAccessTokenToAccessTokenExchange() throws Throwable {
            val service = getRegisteredService(UUID.randomUUID().toString(), OAuth20GrantTypes.TOKEN_EXCHANGE);
            val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
            when(subjectToken.getScopes()).thenReturn(Set.of("create", "update"));
            service.setScopes(Set.of("create", "update"));
            servicesManager.save(service);
            ticketRegistry.addTicket(subjectToken);

            val resource = "https://api.example.org/%s".formatted(UUID.randomUUID().toString());
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .param(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, service.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.RESOURCE, resource)
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())
                    .queryParam(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType())
                    .queryParam(OAuth20Constants.SCOPE, "update")
                )
                .andExpect(jsonPath("$.scope").value("update"))
                .andExpect(jsonPath("$.access_token").exists())
                .andExpect(jsonPath("$.issued_token_type").value(OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType()));
        }

        @Test
        void verifyAccessTokenToJWTExchange() throws Throwable {
            val service = getRegisteredService(UUID.randomUUID().toString(), OAuth20GrantTypes.TOKEN_EXCHANGE);
            val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
            when(subjectToken.getScopes()).thenReturn(Set.of("create", "update"));
            service.setScopes(Set.of("create", "update"));
            servicesManager.save(service);
            ticketRegistry.addTicket(subjectToken);

            val resource = "https://api.example.org/%s".formatted(UUID.randomUUID().toString());
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .param(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, service.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.RESOURCE, resource)
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())
                    .queryParam(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType())
                    .queryParam(OAuth20Constants.SCOPE, "update")
                )
                .andExpect(jsonPath("$.scope").value("update"))
                .andExpect(jsonPath("$.access_token").exists())
                .andExpect(jsonPath("$.issued_token_type").value(OAuth20TokenExchangeTypes.JWT.getType()));
        }

        @Test
        void verifyJwtSignedWithServiceKeysExchangedByAnotherClient() throws Throwable {
            val subjectService = getRegisteredService(UUID.randomUUID().toString(), OAuth20GrantTypes.CLIENT_CREDENTIALS);
            subjectService.setScopes(Set.of("create", "update"));
            subjectService.getProperties().put(RegisteredServiceProperties.ACCESS_TOKEN_AS_JWT_SIGNING_KEY.getPropertyName(),
                new DefaultRegisteredServiceProperty(EncodingUtils.generateJsonWebKey(512)));
            servicesManager.save(subjectService);
            val subjectToken = getAccessToken(subjectService.getServiceId(), subjectService.getClientId());
            when(subjectToken.getScopes()).thenReturn(Set.of("create", "update"));
            ticketRegistry.addTicket(subjectToken);
            val subjectJwt = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, subjectService,
                subjectToken, subjectToken.getService(), true).encode(subjectToken.getId());

            val actorToken = getAccessToken(CoreAuthenticationTestUtils.getAuthentication("adminuser"),
                subjectService.getServiceId(), subjectService.getClientId());
            ticketRegistry.addTicket(actorToken);
            val actorJwt = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, subjectService,
                actorToken, actorToken.getService(), true).encode(actorToken.getId());

            val requestingService = getRegisteredService(UUID.randomUUID().toString(), OAuth20GrantTypes.TOKEN_EXCHANGE);
            requestingService.setScopes(Set.of("create", "update"));
            servicesManager.save(requestingService);

            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .param(OAuth20Constants.CLIENT_ID, requestingService.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, requestingService.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN, subjectJwt)
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_REQUEST));

            requestingService.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
                .setAllowedSubjectClientIds(Set.of(subjectService.getClientId())));
            servicesManager.save(requestingService);
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .param(OAuth20Constants.CLIENT_ID, requestingService.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, requestingService.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN, subjectJwt)
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType())
                    .queryParam(OAuth20Constants.ACTOR_TOKEN, actorJwt)
                    .queryParam(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_REQUEST));

            requestingService.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
                .setAllowedSubjectClientIds(Set.of(subjectService.getClientId()))
                .setAllowedActorClientIds(Set.of(subjectService.getClientId())));
            servicesManager.save(requestingService);

            for (val subjectTokenType : List.of(OAuth20TokenExchangeTypes.JWT, OAuth20TokenExchangeTypes.ACCESS_TOKEN)) {
                val result = mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                        .param(OAuth20Constants.CLIENT_ID, requestingService.getClientId())
                        .param(OAuth20Constants.CLIENT_SECRET, requestingService.getClientSecrets().getFirst().getValue())
                        .queryParam(OAuth20Constants.SUBJECT_TOKEN, subjectJwt)
                        .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, subjectTokenType.getType())
                        .queryParam(OAuth20Constants.ACTOR_TOKEN, actorJwt)
                        .queryParam(OAuth20Constants.ACTOR_TOKEN_TYPE, subjectTokenType.getType())
                        .queryParam(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType())
                        .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType())
                        .queryParam(OAuth20Constants.SCOPE, "update"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.scope").value("update"))
                    .andExpect(jsonPath("$.issued_token_type").value(OAuth20TokenExchangeTypes.JWT.getType()))
                    .andReturn();
                val claims = accessTokenJwtBuilder.unpack(Optional.of(requestingService),
                    JsonPath.read(result.getResponse().getContentAsString(), "$.access_token").toString());
                assertNotNull(claims);
                assertEquals(subjectToken.getAuthentication().getPrincipal().getId(), claims.getSubject());
                assertEquals(requestingService.getClientId(), claims.getStringClaim(OAuth20Constants.CLIENT_ID));
                assertEquals("adminuser", claims.getJSONObjectClaim(OAuth20Constants.CLAIM_ACT).get(OAuth20Constants.CLAIM_SUB));
            }
        }

        @Test
        void verifyExchangedTokenEndsWithSubjectToken() throws Throwable {
            val service = getRegisteredService(UUID.randomUUID().toString(), OAuth20GrantTypes.TOKEN_EXCHANGE);
            servicesManager.save(service);
            val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
            when(subjectToken.getExpirationPolicy()).thenReturn(new OAuth20AccessTokenExpirationPolicy(60, 60));
            ticketRegistry.addTicket(subjectToken.getTicketGrantingTicket());
            ticketRegistry.addTicket(subjectToken);

            val result = mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .param(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, service.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType()))
                .andExpect(status().isOk())
                .andReturn();
            val json = result.getResponse().getContentAsString();
            val exchangedToken = ticketRegistry.getTicket(JsonPath.read(json, "$.access_token").toString(), OAuth20AccessToken.class);
            assertEquals(subjectToken.getTicketGrantingTicket().getId(), exchangedToken.getTicketGrantingTicket().getId());
            assertTrue(exchangedToken.getExpiresIn() <= 60);
            assertTrue(Long.parseLong(JsonPath.read(json, "$.expires_in").toString()) <= 60);
        }

        @Test
        void verifyExchangeKeepsAndNestsActor() throws Throwable {
            val service = getRegisteredService(UUID.randomUUID().toString(), OAuth20GrantTypes.TOKEN_EXCHANGE);
            servicesManager.save(service);
            val subjectToken = getAccessToken(getAuthenticationWithAttribute(OAuth20Constants.CLAIM_ACT,
                Map.of(OAuth20Constants.CLAIM_SUB, "previous")), service.getServiceId(), service.getClientId());
            ticketRegistry.addTicket(subjectToken);
            val actorToken = getAccessToken(CoreAuthenticationTestUtils.getAuthentication("adminuser"),
                service.getServiceId(), service.getClientId());
            ticketRegistry.addTicket(actorToken);

            val actorClaims = exchangeForJwt(service, subjectToken.getId(), actorToken.getId());
            val actor = actorClaims.getJSONObjectClaim(OAuth20Constants.CLAIM_ACT);
            assertEquals("adminuser", actor.get(OAuth20Constants.CLAIM_SUB));
            assertEquals("previous", ((Map) actor.get(OAuth20Constants.CLAIM_ACT)).get(OAuth20Constants.CLAIM_SUB));

            val subjectClaims = exchangeForJwt(service, subjectToken.getId(), null);
            assertEquals("previous", subjectClaims.getJSONObjectClaim(OAuth20Constants.CLAIM_ACT).get(OAuth20Constants.CLAIM_SUB));

            service.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
                .setAllowedActorTokenTypes(Set.of(OAuth20TokenExchangeTypes.JWT.getType())));
            servicesManager.save(service);
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .param(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, service.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())
                    .queryParam(OAuth20Constants.ACTOR_TOKEN, actorToken.getId())
                    .queryParam(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_REQUEST))
                .andExpect(jsonPath("$.access_token").doesNotExist());
        }

        @Test
        void verifyTokenExchangeErrorCodes() throws Throwable {
            val service = getRegisteredService(UUID.randomUUID().toString(), OAuth20GrantTypes.TOKEN_EXCHANGE);
            service.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
                .setAllowedResources(Set.of("https://api\\.example\\.org/.+"))
                .setAllowedTokenTypes(Set.of(OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())));
            servicesManager.save(service);
            val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
            ticketRegistry.addTicket(subjectToken);

            mvc.perform(exchangeWithProof(service, subjectToken.getId(), null)
                    .queryParam(OAuth20Constants.RESOURCE, "https://other.example.org/backend"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_TARGET));
            mvc.perform(exchangeWithProof(service, subjectToken.getId(), null)
                    .queryParam(OAuth20Constants.RESOURCE, "https://api.example.org/backend")
                    .queryParam(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_REQUEST));
            mvc.perform(exchangeWithProof(service, subjectToken.getId(), null)
                    .queryParam(OAuth20Constants.RESOURCE, "https://api.example.org/backend")
                    .queryParam(OAuth20Constants.REQUESTED_TOKEN_TYPE, "urn:example:unknown"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_REQUEST));
            mvc.perform(exchangeWithProof(service, subjectToken.getId(), null)
                    .queryParam(OAuth20Constants.RESOURCE, "https://api.example.org/backend")
                    .queryParam(OAuth20Constants.ACTOR_TOKEN, UUID.randomUUID().toString())
                    .queryParam(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_REQUEST));
            mvc.perform(exchangeWithProof(service, subjectToken.getId(), null)
                    .queryParam(OAuth20Constants.RESOURCE, "https://api.example.org/backend"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").exists());
        }

        @Test
        void verifyExchangeIsIssuedForEveryTarget() throws Throwable {
            val service = getRegisteredService(UUID.randomUUID().toString(), OAuth20GrantTypes.TOKEN_EXCHANGE);
            servicesManager.save(service);
            val otherService = getRegisteredService(UUID.randomUUID().toString(), OAuth20GrantTypes.CLIENT_CREDENTIALS);
            servicesManager.save(otherService);
            val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
            ticketRegistry.addTicket(subjectToken);

            val result = mvc.perform(exchangeWithProof(service, subjectToken.getId(), null)
                    .queryParam(OAuth20Constants.AUDIENCE, service.getClientId(), otherService.getClientId())
                    .queryParam(OAuth20Constants.RESOURCE, "https://api.example.org/one", "https://api.example.org/two")
                    .queryParam(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType()))
                .andExpect(status().isOk())
                .andReturn();
            val claims = accessTokenJwtBuilder.unpack(Optional.of(service),
                JsonPath.read(result.getResponse().getContentAsString(), "$.access_token").toString());
            assertNotNull(claims);
            assertEquals(Set.of(service.getClientId(), otherService.getClientId(), "https://api.example.org/one", "https://api.example.org/two"),
                Set.copyOf(claims.getAudience()));

            mvc.perform(exchangeWithProof(service, subjectToken.getId(), null)
                    .queryParam(OAuth20Constants.RESOURCE, "https://api.example.org/one#fragment"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_TARGET));

            service.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
                .setAllowedResources(Set.of("https://api\\.example\\.org/one")));
            servicesManager.save(service);
            mvc.perform(exchangeWithProof(service, subjectToken.getId(), null)
                    .queryParam(OAuth20Constants.RESOURCE, "https://api.example.org/one", "https://api.example.org/two"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_TARGET));
        }

        @Test
        void verifyExchangeKeepsDPoPBinding() throws Throwable {
            val service = getRegisteredService(UUID.randomUUID().toString(), OAuth20GrantTypes.TOKEN_EXCHANGE);
            servicesManager.save(service);
            val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
            ticketRegistry.addTicket(subjectToken);
            val tokenUri = new URI("http://localhost/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            val proofFactory = new DefaultDPoPProofFactory(new ECKeyGenerator(Curve.P_256).generate(), JWSAlgorithm.ES256);

            val result = mvc.perform(exchangeWithProof(service, subjectToken.getId(),
                    proofFactory.createDPoPJWT(HttpMethod.POST.name(), tokenUri).serialize()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token_type").value(OAuth20Constants.TOKEN_TYPE_DPOP))
                .andReturn();
            val exchangedTokenId = JsonPath.read(result.getResponse().getContentAsString(), "$.access_token").toString();
            val exchangedToken = OAuth20Utils.resolveAccessToken(ticketRegistry, accessTokenJwtBuilder, exchangedTokenId);
            assertNotNull(exchangedToken.getAuthentication().getAttributes().get(OAuth20Constants.DPOP_CONFIRMATION));

            mvc.perform(exchangeWithProof(service, exchangedTokenId, null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_DPOP_PROOF));
            val otherProof = new DefaultDPoPProofFactory(new ECKeyGenerator(Curve.P_256).generate(), JWSAlgorithm.ES256)
                .createDPoPJWT(HttpMethod.POST.name(), tokenUri);
            mvc.perform(exchangeWithProof(service, exchangedTokenId, otherProof.serialize()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_DPOP_PROOF));
            mvc.perform(exchangeWithProof(service, exchangedTokenId, proofFactory.createDPoPJWT(HttpMethod.POST.name(), tokenUri).serialize()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token_type").value(OAuth20Constants.TOKEN_TYPE_DPOP));
        }

        @Test
        void verifyCertificateBoundTokensNeedCertificate() throws Throwable {
            val service = getRegisteredService(UUID.randomUUID().toString(), OAuth20GrantTypes.TOKEN_EXCHANGE);
            servicesManager.save(service);
            val boundToken = getAccessToken(getAuthenticationWithAttribute(OAuth20Constants.X509_CERTIFICATE_DIGEST,
                UUID.randomUUID().toString()), service.getServiceId(), service.getClientId());
            ticketRegistry.addTicket(boundToken);
            mvc.perform(exchangeWithProof(service, boundToken.getId(), null))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_REQUEST));

            val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
            ticketRegistry.addTicket(subjectToken);
            mvc.perform(exchangeWithProof(service, subjectToken.getId(), null)
                    .queryParam(OAuth20Constants.ACTOR_TOKEN, boundToken.getId())
                    .queryParam(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_REQUEST))
                .andExpect(jsonPath("$.access_token").doesNotExist());
        }

        private static Authentication getAuthenticationWithAttribute(final String name, final Object value) {
            val attributes = new HashMap<String, List<Object>>();
            attributes.put(name, new ArrayList<>(List.of(value)));
            return CoreAuthenticationTestUtils.getAuthentication(CoreAuthenticationTestUtils.getPrincipal("casuser"),
                attributes, ZonedDateTime.now(ZoneOffset.UTC));
        }

        private MockHttpServletRequestBuilder exchangeWithProof(final OAuthRegisteredService service, final String subjectToken,
                                                                @Nullable final String proof) {
            val builder = post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                .param(OAuth20Constants.CLIENT_ID, service.getClientId())
                .param(OAuth20Constants.CLIENT_SECRET, service.getClientSecrets().getFirst().getValue())
                .queryParam(OAuth20Constants.SUBJECT_TOKEN, subjectToken)
                .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())
                .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
            return proof == null ? builder : builder.header(OAuth20Constants.DPOP, proof);
        }

        /*
         * A user signs in to APP01 with the authorization code grant, and the token travels APP01 -> APP02 -> APP03 -> APP04:
         * each application exchanges the token it received for one of its own, with the application it came from as the
         * actor. The last token is still the user's, for APP04, and names the whole chain of actors, the latest first.
         * Revoking the token the user signed in with revokes every token exchanged from it.
         */
        @Test
        void verifyUserTokenTravelsThroughDelegationChain() throws Throwable {
            val suffix = RandomUtils.randomAlphabetic(6);
            val app01 = getRegisteredService("APP01-" + suffix, OAuth20GrantTypes.AUTHORIZATION_CODE, OAuth20GrantTypes.CLIENT_CREDENTIALS);
            val app02 = getRegisteredService("APP02-" + suffix, OAuth20GrantTypes.TOKEN_EXCHANGE, OAuth20GrantTypes.CLIENT_CREDENTIALS);
            val app03 = getRegisteredService("APP03-" + suffix, OAuth20GrantTypes.TOKEN_EXCHANGE, OAuth20GrantTypes.CLIENT_CREDENTIALS);
            val app04 = getRegisteredService("APP04-" + suffix, OAuth20GrantTypes.TOKEN_EXCHANGE);
            servicesManager.save(app01, app02, app03, app04);

            val code = addCode(CoreAuthenticationTestUtils.getPrincipal("user123",
                Map.of("delegates", List.of(app01.getClientId()))), app01);
            val userToken = mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .queryParam(OAuth20Constants.CLIENT_ID, app01.getClientId())
                    .queryParam(OAuth20Constants.CLIENT_SECRET, app01.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.getType())
                    .queryParam(OAuth20Constants.REDIRECT_URI, app01.getServiceId())
                    .queryParam(OAuth20Constants.CODE, code.getId()))
                .andExpect(status().isOk())
                .andReturn().getModelAndView().getModel().get(OAuth20Constants.ACCESS_TOKEN).toString();
            val signedIn = ticketRegistry.getTicket(userToken, OAuth20AccessToken.class);
            assertEquals("user123", signedIn.getAuthentication().getPrincipal().getId());

            val app01Token = issueClientCredentialsToken(app01);
            mvc.perform(exchangeRequest(app02, userToken, OAuth20TokenExchangeTypes.ACCESS_TOKEN, app01Token,
                    OAuth20TokenExchangeTypes.ACCESS_TOKEN, app02.getClientId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_REQUEST));

            for (val pair : List.of(Pair.of(app02, app01), Pair.of(app03, app02), Pair.of(app04, app03))) {
                pair.getLeft().setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
                    .setAllowedSubjectClientIds(Set.of(pair.getRight().getClientId()))
                    .setAllowedActorClientIds(Set.of(pair.getRight().getClientId()))
                    .setRequireActorToken(true)
                    .setAllowedActorsAttribute(Objects.equals(pair.getLeft().getClientId(), app02.getClientId()) ? "delegates" : null));
                servicesManager.save(pair.getLeft());
            }
            mvc.perform(exchangeRequest(app02, userToken, OAuth20TokenExchangeTypes.ACCESS_TOKEN, issueClientCredentialsToken(app02),
                    OAuth20TokenExchangeTypes.ACCESS_TOKEN, app02.getClientId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_REQUEST));

            val app02Exchanged = exchangeToken(app02, userToken, OAuth20TokenExchangeTypes.ACCESS_TOKEN, app01Token,
                OAuth20TokenExchangeTypes.ACCESS_TOKEN, app02.getClientId());
            val app02Token = ticketRegistry.getTicket(app02Exchanged, OAuth20AccessToken.class);
            assertEquals(app02.getClientId(), app02Token.getClientId());
            assertEquals(List.of(app02.getClientId()), app02Token.getService().getAttributes().get(OAuth20Constants.CLIENT_ID));
            assertEquals(signedIn.getTicketGrantingTicket().getId(), app02Token.getTicketGrantingTicket().getId());
            assertEquals(OAuth20GrantTypes.TOKEN_EXCHANGE, app02Token.getGrantType());
            assertEquals("user123", app02Token.getAuthentication().getPrincipal().getId());

            val app03Exchanged = exchangeToken(app03, app02Exchanged, OAuth20TokenExchangeTypes.ACCESS_TOKEN,
                issueClientCredentialsToken(app02), OAuth20TokenExchangeTypes.JWT, app03.getClientId());
            val app04Exchanged = exchangeToken(app04, app03Exchanged, OAuth20TokenExchangeTypes.JWT,
                issueClientCredentialsToken(app03), OAuth20TokenExchangeTypes.JWT, app04.getClientId());

            val claims = Objects.requireNonNull(accessTokenJwtBuilder.unpack(Optional.of(app04), app04Exchanged));
            assertEquals("user123", claims.getSubject());
            assertEquals(List.of(app04.getClientId()), claims.getAudience());
            val firstActor = claims.getJSONObjectClaim(OAuth20Constants.CLAIM_ACT);
            assertEquals(app03.getClientId(), firstActor.get(OAuth20Constants.CLAIM_SUB));
            assertEquals(app03.getClientId(), firstActor.get(OAuth20Constants.CLIENT_ID));
            val secondActor = (Map) firstActor.get(OAuth20Constants.CLAIM_ACT);
            assertEquals(app02.getClientId(), secondActor.get(OAuth20Constants.CLAIM_SUB));
            assertEquals(app02.getClientId(), secondActor.get(OAuth20Constants.CLIENT_ID));
            val thirdActor = (Map) secondActor.get(OAuth20Constants.CLAIM_ACT);
            assertEquals(app01.getClientId(), thirdActor.get(OAuth20Constants.CLAIM_SUB));
            assertEquals(app01.getClientId(), thirdActor.get(OAuth20Constants.CLIENT_ID));
            assertFalse(thirdActor.containsKey(OAuth20Constants.CLAIM_ACT));

            val app03TokenId = OAuth20Utils.resolveAccessToken(ticketRegistry, accessTokenJwtBuilder, app03Exchanged).getId();
            val app04TokenId = OAuth20Utils.resolveAccessToken(ticketRegistry, accessTokenJwtBuilder, app04Exchanged).getId();
            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.REVOCATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, app01.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, app01.getClientSecrets().getFirst().getValue())
                    .param(OAuth20Constants.TOKEN, userToken))
                .andExpect(status().isOk());
            for (val tokenId : List.of(userToken, app02Exchanged, app03TokenId, app04TokenId)) {
                assertNull(ticketRegistry.getTicket(tokenId), () -> "Token was not revoked: " + tokenId);
            }
        }

        /**
         * APP02 exchanges the token the user signed in with at APP01 for a refresh token of its own, with APP01 as the
         * actor (RFC 8693, section 3). The refresh token is the issued token, and the access tokens APP02 refreshes from it
         * keep the exchanged audience and actor. Revoking the user's token revokes the refresh token and what was
         * refreshed from it.
         */
        @Test
        void verifyRefreshTokenIssuedByTokenExchange() throws Throwable {
            val suffix = RandomUtils.randomAlphabetic(6);
            val app01 = getRegisteredService("APP01-" + suffix, OAuth20GrantTypes.AUTHORIZATION_CODE, OAuth20GrantTypes.CLIENT_CREDENTIALS);
            val app02 = getRegisteredService("APP02-" + suffix, OAuth20GrantTypes.TOKEN_EXCHANGE, OAuth20GrantTypes.REFRESH_TOKEN);
            app02.setGenerateRefreshToken(true);
            app02.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
                .setAllowedSubjectClientIds(Set.of(app01.getClientId()))
                .setAllowedActorClientIds(Set.of(app01.getClientId())));
            servicesManager.save(app01, app02);

            val code = addCode(CoreAuthenticationTestUtils.getPrincipal("user123"), app01);
            val userToken = mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .queryParam(OAuth20Constants.CLIENT_ID, app01.getClientId())
                    .queryParam(OAuth20Constants.CLIENT_SECRET, app01.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.getType())
                    .queryParam(OAuth20Constants.REDIRECT_URI, app01.getServiceId())
                    .queryParam(OAuth20Constants.CODE, code.getId()))
                .andExpect(status().isOk())
                .andReturn().getModelAndView().getModel().get(OAuth20Constants.ACCESS_TOKEN).toString();

            val exchange = mvc.perform(exchangeRequest(app02, userToken, OAuth20TokenExchangeTypes.ACCESS_TOKEN,
                    issueClientCredentialsToken(app01), OAuth20TokenExchangeTypes.REFRESH_TOKEN, app02.getClientId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issued_token_type").value(OAuth20TokenExchangeTypes.REFRESH_TOKEN.getType()))
                .andExpect(jsonPath("$.token_type").value(OAuth20Constants.TOKEN_TYPE_NOT_APPLICABLE))
                .andExpect(jsonPath("$.refresh_token").doesNotExist())
                .andReturn();
            val refreshTokenId = JsonPath.read(exchange.getResponse().getContentAsString(), "$.access_token").toString();
            val refreshToken = ticketRegistry.getTicket(refreshTokenId, OAuth20RefreshToken.class);
            assertEquals(app02.getClientId(), refreshToken.getClientId());
            assertEquals("user123", refreshToken.getAuthentication().getPrincipal().getId());

            val refreshed = mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .param(OAuth20Constants.CLIENT_ID, app02.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, app02.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.REFRESH_TOKEN.getType())
                    .queryParam(OAuth20Constants.REFRESH_TOKEN, refreshTokenId))
                .andExpect(status().isOk())
                .andReturn();
            val accessTokenId = JsonPath.read(refreshed.getResponse().getContentAsString(), "$.access_token").toString();
            val accessToken = ticketRegistry.getTicket(accessTokenId, OAuth20AccessToken.class);
            assertEquals("user123", accessToken.getAuthentication().getPrincipal().getId());
            assertEquals(Set.of(app02.getClientId()), accessToken.getAudience());
            val actor = (Map) accessToken.getAuthentication().getAttributes().get(OAuth20Constants.CLAIM_ACT).getFirst();
            assertEquals(app01.getClientId(), actor.get(OAuth20Constants.CLAIM_SUB));

            mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.REVOCATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, app01.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, app01.getClientSecrets().getFirst().getValue())
                    .param(OAuth20Constants.TOKEN, userToken))
                .andExpect(status().isOk());
            assertNull(ticketRegistry.getTicket(refreshTokenId));
            assertNull(ticketRegistry.getTicket(accessTokenId));
        }

        private String issueClientCredentialsToken(final OAuthRegisteredService service) throws Exception {
            val result = mvc.perform(post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                    .param(OAuth20Constants.CLIENT_ID, service.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, service.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.getType()))
                .andExpect(status().isOk())
                .andReturn();
            return JsonPath.read(result.getResponse().getContentAsString(), "$.access_token").toString();
        }

        private MockHttpServletRequestBuilder exchangeRequest(final OAuthRegisteredService requester, final String subjectToken,
                                                              final OAuth20TokenExchangeTypes subjectTokenType, final String actorToken,
                                                              final OAuth20TokenExchangeTypes requestedTokenType, final String audience) {
            return post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                .param(OAuth20Constants.CLIENT_ID, requester.getClientId())
                .param(OAuth20Constants.CLIENT_SECRET, requester.getClientSecrets().getFirst().getValue())
                .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType())
                .queryParam(OAuth20Constants.SUBJECT_TOKEN, subjectToken)
                .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, subjectTokenType.getType())
                .queryParam(OAuth20Constants.ACTOR_TOKEN, actorToken)
                .queryParam(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())
                .queryParam(OAuth20Constants.REQUESTED_TOKEN_TYPE, requestedTokenType.getType())
                .queryParam(OAuth20Constants.AUDIENCE, audience);
        }

        private String exchangeToken(final OAuthRegisteredService requester, final String subjectToken,
                                     final OAuth20TokenExchangeTypes subjectTokenType, final String actorToken,
                                     final OAuth20TokenExchangeTypes requestedTokenType, final String audience)
                throws Exception {
            val result = mvc.perform(exchangeRequest(requester, subjectToken, subjectTokenType, actorToken, requestedTokenType, audience))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.issued_token_type").value(requestedTokenType.getType()))
                .andReturn();
            return JsonPath.read(result.getResponse().getContentAsString(), "$.access_token").toString();
        }

        private JWTClaimsSet exchangeForJwt(final OAuthRegisteredService service, final String subjectToken,
                                            @Nullable final String actorToken)
                throws Exception {
            val request = post("/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL)
                .param(OAuth20Constants.CLIENT_ID, service.getClientId())
                .param(OAuth20Constants.CLIENT_SECRET, service.getClientSecrets().getFirst().getValue())
                .queryParam(OAuth20Constants.SUBJECT_TOKEN, subjectToken)
                .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())
                .queryParam(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType())
                .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
            if (actorToken != null) {
                request.queryParam(OAuth20Constants.ACTOR_TOKEN, actorToken)
                    .queryParam(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
            }
            val result = mvc.perform(request).andExpect(status().isOk()).andReturn();
            return Objects.requireNonNull(accessTokenJwtBuilder.unpack(Optional.of(service),
                JsonPath.read(result.getResponse().getContentAsString(), "$.access_token").toString()));
        }
    }

    @Nested
    @TestPropertySource(properties = "cas.ticket.track-descendant-tickets=false")
    class DefaultTests extends AbstractOAuth20Tests {
        @Autowired
        @Qualifier(CasCookieBuilder.BEAN_NAME_TICKET_GRANTING_COOKIE_BUILDER)
        private CasCookieBuilder ticketGrantingTicketCookieGenerator;

        /**
         * Check the registered services always contain empty allowed grant types.
         * These tests are run to ensure that
         * the change that adds proper support for supported grant types does not break existing CAS
         * setups that does not specify allowed grant types. Briefly, it checks that empty  supported grant types
         * is equivalent to supported grant types with all valid values.
         *
         * @return stream of services for tests
         */
        public static Stream<OAuthRegisteredService> getParameters() {
            return Stream.of(
                getRegisteredService(REDIRECT_URI, CLIENT_SECRET, CollectionUtils.wrapSet(OAuth20GrantTypes.AUTHORIZATION_CODE)),
                getRegisteredService(REDIRECT_URI, CLIENT_SECRET, EnumSet.noneOf(OAuth20GrantTypes.class))
            );
        }

        @ParameterizedTest
        @MethodSource("getParameters")
        void verifyClientNoClientId(final OAuthRegisteredService registeredService) throws Throwable {
            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));
            val principal = createPrincipal();
            servicesManager.save(registeredService);
            val code = addCode(principal, registeredService);
            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_UNAUTHORIZED, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get("error"));
        }

        @Test
        void verifyClientNoRedirectUri() throws Throwable {
            val principal = createPrincipal();
            val service = addRegisteredService(CollectionUtils.wrapSet(OAuth20GrantTypes.AUTHORIZATION_CODE));
            val code = addCode(principal, service);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_BAD_REQUEST, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get("error"));
        }


        @Test
        void verifyClientNoAuthorizationCode() throws Throwable {
            val principal = createPrincipal();
            val service = addRegisteredService(CollectionUtils.wrapSet(OAuth20GrantTypes.AUTHORIZATION_CODE));
            val code = addCode(principal, service);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_BAD_REQUEST, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_REQUEST, mv.getModel().get("error"));
        }

        @Test
        void verifyClientBadGrantType() throws Throwable {
            val principal = createPrincipal();
            val service = addRegisteredService(CollectionUtils.wrapSet(OAuth20GrantTypes.AUTHORIZATION_CODE));
            val code = addCode(principal, service);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, "badValue");
            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_BAD_REQUEST, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_REQUEST, mv.getModel().get("error"));
        }

        @Test
        void verifyClientDisallowedGrantType() throws Throwable {
            val principal = createPrincipal();
            val service = addRegisteredService(CollectionUtils.wrapSet(OAuth20GrantTypes.AUTHORIZATION_CODE));
            val code = addCode(principal, service);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.getType());

            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_BAD_REQUEST, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get("error"));
        }

        @Test
        void verifyClientNoClientSecret() throws Throwable {
            val principal = createPrincipal();
            val service = addRegisteredService(CollectionUtils.wrapSet(OAuth20GrantTypes.AUTHORIZATION_CODE));
            val code = addCode(principal, service);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_UNAUTHORIZED, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get("error"));
        }

        @Test
        void verifyClientNoCode() throws Throwable {
            val principal = createPrincipal();
            val service = addRegisteredService(CollectionUtils.wrapSet(OAuth20GrantTypes.AUTHORIZATION_CODE));

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));

            addCode(principal, service);

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_BAD_REQUEST, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get(OAuth20Constants.ERROR));
        }

        @ParameterizedTest
        @MethodSource("getParameters")
        void verifyClientNoCasService(final OAuthRegisteredService registeredService) throws Throwable {
            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, registeredService.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));
            val principal = createPrincipal();
            val code = addCode(principal, registeredService);
            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_UNAUTHORIZED, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get(OAuth20Constants.ERROR));
        }

        @ParameterizedTest
        @MethodSource("getParameters")
        void verifyClientRedirectUriDoesNotStartWithServiceId(final OAuthRegisteredService registeredService) throws Throwable {
            val principal = createPrincipal();
            servicesManager.save(registeredService);
            val code = addCode(principal, registeredService);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, registeredService.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, OTHER_REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));

            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_BAD_REQUEST, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get(OAuth20Constants.ERROR));
        }

        @ParameterizedTest
        @MethodSource("getParameters")
        void verifyClientWrongSecret(final OAuthRegisteredService registeredService) throws Throwable {
            val principal = createPrincipal();
            servicesManager.save(registeredService);
            val code = addCode(principal, registeredService);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, registeredService.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, WRONG_CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_UNAUTHORIZED, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get(OAuth20Constants.ERROR));
        }

        @Test
        void verifyClientEmptySecret() throws Throwable {
            val principal = createPrincipal();
            val service = addRegisteredService(CollectionUtils.wrapSet(OAuth20GrantTypes.AUTHORIZATION_CODE), StringUtils.EMPTY);
            val code = addCode(principal, service);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, StringUtils.EMPTY);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_OK, mockResponse.getStatus());
            assertTrue(mv.getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));
        }

        @Test
        void verifyPKCEPublicClientWithAuthenticationMethodNone() throws Throwable {
            val principal = createPrincipal();
            val service = addRegisteredService(CollectionUtils.wrapSet(OAuth20GrantTypes.AUTHORIZATION_CODE), CLIENT_SECRET);
            service.setClientSecrets(new ArrayList<>());
            service.setTokenEndpointAuthenticationMethod(OAuth20ClientAuthenticationMethods.NONE.getType());
            servicesManager.save(service);
            val code = addCodeWithChallenge(principal, service, CODE_CHALLENGE, CODE_CHALLENGE_METHOD_PLAIN);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CODE_VERIFIER, CODE_CHALLENGE);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            assertEquals(HttpStatus.SC_OK, result.getResponse().getStatus());
            assertTrue(getModelAndView(result).getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));
        }

        @Test
        void verifyPKCECodeVerifier() throws Throwable {
            val principal = createPrincipal();
            val service = addRegisteredService(CollectionUtils.wrapSet(OAuth20GrantTypes.AUTHORIZATION_CODE), CLIENT_SECRET);
            val code = addCodeWithChallenge(principal, service, CODE_CHALLENGE, CODE_CHALLENGE_METHOD_PLAIN);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.CODE_VERIFIER, CODE_CHALLENGE);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));

            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_OK, mockResponse.getStatus());
            assertTrue(mv.getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));
        }

        @ParameterizedTest
        @MethodSource("getParameters")
        void verifyPKCEInvalidCodeVerifier(final OAuthRegisteredService registeredService) throws Throwable {
            val principal = createPrincipal();
            servicesManager.save(registeredService);
            val code = addCodeWithChallenge(principal, registeredService, CODE_CHALLENGE, CODE_CHALLENGE_METHOD_PLAIN);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, registeredService.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.CODE_VERIFIER, "invalidcode");
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));

            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_UNAUTHORIZED, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get(OAuth20Constants.ERROR));
        }

        @Test
        void verifyPKCEEmptySecret() throws Throwable {
            val principal = createPrincipal();
            val service = addRegisteredService(CollectionUtils.wrapSet(OAuth20GrantTypes.AUTHORIZATION_CODE), StringUtils.EMPTY);
            val code = addCodeWithChallenge(principal, service, CODE_CHALLENGE, CODE_CHALLENGE_METHOD_PLAIN);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, StringUtils.EMPTY);
            mockRequest.setParameter(OAuth20Constants.CODE_VERIFIER, CODE_CHALLENGE);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));

            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_OK, mockResponse.getStatus());
            assertTrue(mv.getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));
        }

        @ParameterizedTest
        @MethodSource("getParameters")
        void verifyPKCEWrongSecret(final OAuthRegisteredService registeredService) throws Throwable {
            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, registeredService.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, WRONG_CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.CODE_VERIFIER, CODE_CHALLENGE);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));
            val principal = createPrincipal();
            servicesManager.save(registeredService);
            val code = addCodeWithChallenge(principal, registeredService, CODE_CHALLENGE, CODE_CHALLENGE_METHOD_PLAIN);

            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_UNAUTHORIZED, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get(OAuth20Constants.ERROR));
        }

        @ParameterizedTest
        @MethodSource("getParameters")
        void verifyClientExpiredCode(final OAuthRegisteredService registeredService) throws Throwable {
            servicesManager.save(registeredService);

            val map = new HashMap<String, List<Object>>();
            map.put(NAME, List.of(VALUE));
            val list = List.of(VALUE, VALUE);
            map.put(NAME2, (List) list);

            val principal = CoreAuthenticationTestUtils.getPrincipal(ID, map);
            val authentication = getAuthentication(principal);
            val expiringOAuthCodeFactory = new OAuth20DefaultOAuthCodeFactory(new DefaultUniqueTicketIdGenerator(),
                alwaysExpiresExpirationPolicyBuilder(), servicesManager, CipherExecutor.noOpOfStringToString(),
                descendantTicketsTrackingPolicy);
            val service = serviceFactory.createService(registeredService.getServiceId());
            val code = expiringOAuthCodeFactory.create(service, authentication,
                new MockTicketGrantingTicket("casuser"), new ArrayList<>(), null,
                null, registeredService.getClientId(), new HashMap<>(),
                OAuth20ResponseTypes.CODE, OAuth20GrantTypes.AUTHORIZATION_CODE);
            ticketRegistry.addTicket(code);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, registeredService.getClientId());
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, REDIRECT_URI);
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.CODE, code.getId());
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_BAD_REQUEST, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get(OAuth20Constants.ERROR));
        }

        @ParameterizedTest
        @MethodSource("getParameters")
        void verifyClientAuthByParameter(final OAuthRegisteredService registeredService) throws Throwable {
            servicesManager.save(registeredService);
            assertClientOK(registeredService, false);
        }

        @ParameterizedTest
        @MethodSource("getParameters")
        void verifyClientAuthWithJwtAccessToken(final OAuthRegisteredService registeredService) throws Throwable {
            registeredService.setJwtAccessToken(true);
            servicesManager.save(registeredService);
            assertClientOK(registeredService, false);
        }

        @Test
        void verifyDeviceFlowGeneratesCode() throws Throwable {
            val service = addRegisteredService();
            val result = performOAuthRequest(approveDeviceCode(service));
            val mvApproved = getModelAndView(result);
            assertTrue(mvApproved.getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));
            assertEquals(getDefaultAccessTokenExpiration(), mvApproved.getModel().get(OAuth20Constants.EXPIRES_IN));
            assertTrue(mvApproved.getModel().containsKey(OAuth20Constants.TOKEN_TYPE));
        }

        @Test
        void verifyDeviceFlowBindsTokenToDPoPKey() throws Throwable {
            val service = addRegisteredService();
            service.setDpopBoundAccessTokens(true);
            servicesManager.save(service);
            val pollRequest = approveDeviceCode(service);
            pollRequest.setMethod(HttpMethod.POST.name());
            val rejected = performOAuthRequest(pollRequest);
            assertEquals(HttpStatus.SC_BAD_REQUEST, rejected.getResponse().getStatus());
            assertEquals(OAuth20Constants.INVALID_DPOP_PROOF, getModelAndView(rejected).getModel().get(OAuth20Constants.ERROR));

            val tokenUri = new URI(CAS_SCHEME + "://" + CAS_SERVER + "/cas" + CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            val proof = new DefaultDPoPProofFactory(new ECKeyGenerator(Curve.P_256).generate(), JWSAlgorithm.ES256)
                .createDPoPJWT(HttpMethod.POST.name(), tokenUri);
            pollRequest.addHeader(OAuth20Constants.DPOP, proof.serialize());
            val model = getModelAndView(performOAuthRequest(pollRequest)).getModel();
            assertTrue(model.containsKey(OAuth20Constants.ACCESS_TOKEN));
            assertEquals(OAuth20Constants.TOKEN_TYPE_DPOP, model.get(OAuth20Constants.TOKEN_TYPE));
        }

        private MockHttpServletRequest approveDeviceCode(final OAuthRegisteredService service) throws Throwable {
            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            val session = new MockHttpSession();
            mockRequest.setSession(session);
            mockRequest.addHeader(HttpHeaders.USER_AGENT, "MSIE");
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.RESPONSE_TYPE, OAuth20ResponseTypes.DEVICE_CODE.getType());
            val commonProfile = new DefaultOAuth20UserProfile("testuser");
            val mockResponse = new MockHttpServletResponse();
            oauthDistributedSessionStore.set(mockRequest, mockResponse, OAuth20Constants.SESSION_ATTRIBUTE_AUTHENTICATED_PROFILE, commonProfile);
            val tgt = new MockTicketGrantingTicket(UUID.randomUUID().toString());
            ticketRegistry.addTicket(tgt);
            val cookie = ticketGrantingTicketCookieGenerator.addCookie(mockRequest, mockResponse, tgt.getId());
            assertNotNull(cookie);
            mockRequest.setCookies(mockResponse.getCookies());

            val mv = getModelAndView(performOAuthRequest(mockRequest));
            val model = mv.getModel();
            assertTrue(model.containsKey(OAuth20Constants.DEVICE_CODE));
            assertTrue(model.containsKey(OAuth20Constants.DEVICE_VERIFICATION_URI));
            assertTrue(model.containsKey(OAuth20Constants.DEVICE_USER_CODE));
            assertTrue(model.containsKey(OAuth20Constants.DEVICE_INTERVAL));
            assertTrue(model.containsKey(OAuth20Constants.EXPIRES_IN));

            val devCode = model.get(OAuth20Constants.DEVICE_CODE).toString();
            val userCode = model.get(OAuth20Constants.DEVICE_USER_CODE).toString();

            val devReq = new MockHttpServletRequest(HttpMethod.POST.name(), CONTEXT + OAuth20Constants.DEVICE_AUTHZ_URL);
            devReq.setSession(session);
            devReq.setCookies(mockResponse.getCookies());
            devReq.addHeader(HttpHeaders.USER_AGENT, "MSIE");
            devReq.setParameter(OAuth20DeviceUserCodeApprovalEndpointController.PARAMETER_USER_CODE, userCode);
            val devResponse = performOAuthRequest(devReq).getResponse();
            assertEquals(org.springframework.http.HttpStatus.FOUND.value(), devResponse.getStatus());
            assertNotNull(devResponse.getRedirectedUrl());
            assertTrue(devResponse.getRedirectedUrl().contains(OAuth20Constants.CALLBACK_AUTHORIZE_URL));
            assertTrue(devResponse.getRedirectedUrl().contains(OAuth20DeviceUserCodeApprovalEndpointController.PARAMETER_USER_CODE));
            val deviceUserCode = ticketRegistry.getTicket(defaultDeviceUserCodeFactory.normalizeUserCode(userCode), OAuth20DeviceUserCode.class);
            assertNotNull(deviceUserCode);
            deviceUserCode.setUserCodeApproved(true);
            deviceUserCode.setAuthentication(tgt.getAuthentication());
            ticketRegistry.updateTicket(deviceUserCode);

            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.RESPONSE_TYPE, OAuth20ResponseTypes.DEVICE_CODE.getType());
            mockRequest.setParameter(OAuth20Constants.DEVICE_CODE, devCode);
            return mockRequest;
        }

        @ParameterizedTest
        @MethodSource("getParameters")
        void verifyClientAuthByHeader(final OAuthRegisteredService registeredService) throws Throwable {
            servicesManager.save(registeredService);
            assertClientOK(registeredService, false);
        }

        @Test
        void verifyClientAuthByParameterWithRefreshToken() throws Throwable {
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.AUTHORIZATION_CODE), randomServiceUrl());
            service.setGenerateRefreshToken(true);
            assertClientOK(service, true);
        }

        @Test
        void verifyClientAuthByHeaderWithRefreshToken() throws Throwable {
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.AUTHORIZATION_CODE), randomServiceUrl());
            service.setGenerateRefreshToken(true);
            assertClientOK(service, true);
        }

        @Test
        void verifyClientAuthJsonByParameterWithRefreshToken() throws Throwable {
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.AUTHORIZATION_CODE), randomServiceUrl());
            service.setGenerateRefreshToken(true);
            assertClientOK(service, true);
        }

        @Test
        void verifyClientAuthJsonByHeaderWithRefreshToken() throws Throwable {
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.AUTHORIZATION_CODE), randomServiceUrl());
            service.setGenerateRefreshToken(true);
            assertClientOK(service, true);
        }

        @Test
        void ensureOnlyRefreshTokenIsAcceptedForRefreshGrant() throws Throwable {
            val service = addRegisteredService(true, CollectionUtils.wrapSet(OAuth20GrantTypes.PASSWORD, OAuth20GrantTypes.REFRESH_TOKEN));
            val mockRequest = new MockHttpServletRequest(HttpMethod.POST.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            val mockSession = new MockHttpSession();
            mockRequest.setSession(mockSession);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.PASSWORD.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(USERNAME, GOOD_USERNAME);
            mockRequest.setParameter(PASSWORD, GOOD_PASSWORD);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET);

            var result = performOAuthRequest(mockRequest);
            var mv = getModelAndView(result);

            assertTrue(mv.getModel().containsKey(OAuth20Constants.REFRESH_TOKEN));
            assertTrue(mv.getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));
            val refreshToken = mv.getModel().get(OAuth20Constants.REFRESH_TOKEN).toString();
            val accessToken = mv.getModel().get(OAuth20Constants.ACCESS_TOKEN).toString();

            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.REFRESH_TOKEN.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.REFRESH_TOKEN, accessToken);

            result = performOAuthRequest(mockRequest);
            var mockResponse = result.getResponse();
            assertEquals(HttpStatus.SC_BAD_REQUEST, mockResponse.getStatus());

            mockRequest.setParameter(OAuth20Constants.REFRESH_TOKEN, refreshToken);
            result = performOAuthRequest(mockRequest);
            mockResponse = result.getResponse();
            mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_OK, mockResponse.getStatus());
            assertTrue(mv.getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));
        }

        @Test
        void verifyUserNoClientId() throws Throwable {
            addRegisteredService(CollectionUtils.wrapSet(OAuth20GrantTypes.PASSWORD));

            val mockRequest = new MockHttpServletRequest(HttpMethod.POST.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.PASSWORD.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(USERNAME, GOOD_USERNAME);
            mockRequest.setParameter(PASSWORD, GOOD_PASSWORD);
            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_UNAUTHORIZED, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get(OAuth20Constants.ERROR));
        }

        @Test
        void verifyUserNoCasService() throws Throwable {
            val mockRequest = new MockHttpServletRequest(HttpMethod.POST.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, "unknown-client-id");
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.PASSWORD.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(USERNAME, GOOD_USERNAME);
            mockRequest.setParameter(PASSWORD, GOOD_PASSWORD);
            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_UNAUTHORIZED, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get(OAuth20Constants.ERROR));
        }

        @Test
        void verifyUserBadAuthorizationCode() throws Throwable {
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.AUTHORIZATION_CODE), UUID.randomUUID().toString(), randomServiceUrl());
            val mockRequest = new MockHttpServletRequest(HttpMethod.POST.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, service.getClientSecrets().getFirst().getValue());
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(USERNAME, GOOD_USERNAME);
            mockRequest.setParameter(PASSWORD, GOOD_PASSWORD);
            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_BAD_REQUEST, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get(OAuth20Constants.ERROR));
        }

        @Test
        void verifyUserBadCredentials() throws Throwable {
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.PASSWORD), UUID.randomUUID().toString(), randomServiceUrl());
            val mockRequest = new MockHttpServletRequest(HttpMethod.POST.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.PASSWORD.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(USERNAME, GOOD_USERNAME);
            mockRequest.setParameter(PASSWORD, "badPassword");
            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_UNAUTHORIZED, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get(OAuth20Constants.ERROR));
        }

        @Test
        void verifyUserAuth() throws Throwable {
            val registeredService = addRegisteredService(CollectionUtils.wrapSet(OAuth20GrantTypes.PASSWORD));
            assertUserAuth(false, true, registeredService);
        }

        @Test
        void verifyUserAuthForServiceWithoutSecret() throws Throwable {
            val registeredService = addRegisteredService(CollectionUtils.wrapSet(OAuth20GrantTypes.PASSWORD), StringUtils.EMPTY);
            assertUserAuth(false, false, registeredService);
        }

        @Test
        void verifyUserAuthWithRefreshToken() throws Throwable {
            val registeredService = addRegisteredService(Set.of(OAuth20GrantTypes.PASSWORD), UUID.randomUUID().toString(), randomServiceUrl());
            registeredService.setGenerateRefreshToken(true);
            assertUserAuth(true, true, registeredService);
        }

        @Test
        void verifyJsonUserAuth() throws Throwable {
            val registeredService = addRegisteredService(Set.of(OAuth20GrantTypes.PASSWORD), UUID.randomUUID().toString(), randomServiceUrl());
            assertUserAuth(false, true, registeredService);
        }

        @Test
        void verifyJsonUserAuthWithRefreshToken() throws Throwable {
            val registeredService = addRegisteredService(Set.of(OAuth20GrantTypes.PASSWORD), UUID.randomUUID().toString(), randomServiceUrl());
            registeredService.setGenerateRefreshToken(true);
            assertUserAuth(true, true, registeredService);
        }

        @Test
        void verifyRefreshTokenExpiredToken() throws Throwable {
            val principal = createPrincipal();
            val registeredService = addRegisteredService(Set.of(OAuth20GrantTypes.REFRESH_TOKEN), UUID.randomUUID().toString(),
                randomServiceUrl());
            val authentication = getAuthentication(principal);
            val service = serviceFactory.createService(registeredService.getServiceId());
            val expiringRefreshTokenFactory = new OAuth20DefaultRefreshTokenFactory(
                alwaysExpiresExpirationPolicyBuilder(), ticketRegistry,
                servicesManager, descendantTicketsTrackingPolicy, casProperties);
            val refreshToken = expiringRefreshTokenFactory.create(service, authentication,
                new MockTicketGrantingTicket("casuser"), new ArrayList<>(), registeredService.getClientId(), StringUtils.EMPTY, new HashMap<>(),
                OAuth20ResponseTypes.CODE, OAuth20GrantTypes.AUTHORIZATION_CODE);
            ticketRegistry.addTicket(refreshToken);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.REFRESH_TOKEN.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, registeredService.getClientId());
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, registeredService.getClientSecrets().getFirst().getValue());
            mockRequest.setParameter(OAuth20Constants.REFRESH_TOKEN, refreshToken.getId());
            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_BAD_REQUEST, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get(OAuth20Constants.ERROR));
        }

        @Test
        void verifyRefreshTokenBadCredentials() throws Throwable {
            val principal = createPrincipal();
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.REFRESH_TOKEN), UUID.randomUUID().toString(), randomServiceUrl());
            val refreshToken = addRefreshToken(principal, service);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.REFRESH_TOKEN.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, WRONG_CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.REFRESH_TOKEN, refreshToken.getId());
            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_UNAUTHORIZED, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get(OAuth20Constants.ERROR));
        }

        @Test
        void verifyRefreshTokenEmptySecret() throws Throwable {
            val principal = createPrincipal();
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.REFRESH_TOKEN), UUID.randomUUID().toString(), StringUtils.EMPTY, randomServiceUrl());
            val refreshToken = addRefreshToken(principal, service);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.REFRESH_TOKEN.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, StringUtils.EMPTY);
            mockRequest.setParameter(OAuth20Constants.REFRESH_TOKEN, refreshToken.getId());
            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_OK, mockResponse.getStatus());
            assertTrue(mv.getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));
        }

        @Test
        void verifyRefreshTokenMissingToken() throws Throwable {
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.REFRESH_TOKEN), UUID.randomUUID().toString(), randomServiceUrl());

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.REFRESH_TOKEN.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, service.getClientSecrets().getFirst().getValue());
            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_BAD_REQUEST, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_GRANT, mv.getModel().get(OAuth20Constants.ERROR));
        }

        @Test
        void verifyRefreshTokenOKWithExpiredTicketGrantingTicket() throws Throwable {
            val principal = createPrincipal();
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.REFRESH_TOKEN), UUID.randomUUID().toString(), randomServiceUrl());
            val refreshToken = addRefreshToken(principal, service);

            refreshToken.getTicketGrantingTicket().markTicketExpired();
            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.REFRESH_TOKEN.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, service.getClientSecrets().getFirst().getValue());
            mockRequest.setParameter(OAuth20Constants.REFRESH_TOKEN, refreshToken.getId());
            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_OK, mockResponse.getStatus());

            val accessTokenId = mv.getModel().get(OAuth20Constants.ACCESS_TOKEN).toString();

            val accessToken = ticketRegistry.getTicket(accessTokenId, OAuth20AccessToken.class);
            assertEquals(principal, accessToken.getAuthentication().getPrincipal());

            val timeLeft = Integer.parseInt(mv.getModel().get(OAuth20Constants.EXPIRES_IN).toString());
            assertTrue(timeLeft >= TIMEOUT - 10 - DELTA);
        }

        @Test
        void verifyRefreshTokenOK() throws Throwable {
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.REFRESH_TOKEN),
                UUID.randomUUID().toString(), randomServiceUrl());
            assertRefreshTokenOk(service);
        }

        @Test
        void verifyRefreshTokenWithNoAuthentication() throws Throwable {
            val registeredService = addRegisteredService(Set.of(OAuth20GrantTypes.REFRESH_TOKEN),
                UUID.randomUUID().toString(), randomServiceUrl());
            val principal = createPrincipal();
            val service = serviceFactory.createService(registeredService.getServiceId());
            val ticketGrantingTicket = new MockTicketGrantingTicket("casuser");
            ticketRegistry.addTicket(ticketGrantingTicket);
            val refreshToken = defaultRefreshTokenFactory.create(service,
                ticketGrantingTicket, registeredService.getClientId(),
                OAuth20ResponseTypes.CODE, OAuth20GrantTypes.AUTHORIZATION_CODE);
            ticketRegistry.addTicket(refreshToken);
            assertRefreshTokenOk(registeredService, refreshToken, principal);
        }

        @Test
        void verifyRefreshTokenOKWithRefreshToken() throws Throwable {
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.REFRESH_TOKEN),
                UUID.randomUUID().toString(), randomServiceUrl());
            service.setGenerateRefreshToken(true);
            service.setRenewRefreshToken(true);
            assertRefreshTokenOk(service);
        }

        @Test
        void verifyJsonRefreshTokenOK() throws Throwable {
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.REFRESH_TOKEN),
                UUID.randomUUID().toString(), randomServiceUrl());
            assertRefreshTokenOk(service);
        }

        @Test
        void verifyJsonRefreshTokenOKWithRefreshToken() throws Throwable {
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.REFRESH_TOKEN),
                UUID.randomUUID().toString(), randomServiceUrl());
            service.setGenerateRefreshToken(true);
            service.setRenewRefreshToken(true);
            assertRefreshTokenOk(service);
        }

        @Test
        void verifyAccessTokenRequestWithRefreshTokenCannotExceedScopes() throws Throwable {
            val service = addRegisteredService(Set.of(OAuth20GrantTypes.REFRESH_TOKEN), UUID.randomUUID().toString(), randomServiceUrl());
            val principal = createPrincipal();
            val refreshToken = addRefreshTokenWithScope(principal, List.of("profile"), service);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.REFRESH_TOKEN.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, service.getClientSecrets().getFirst().getValue());
            mockRequest.setParameter(OAuth20Constants.REFRESH_TOKEN, refreshToken.getId());
            mockRequest.setParameter(OAuth20Constants.SCOPE, "email");

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_BAD_REQUEST, mockResponse.getStatus());
            assertEquals(OAuth20Constants.INVALID_SCOPE, mv.getModel().get(OAuth20Constants.ERROR).toString());
        }

        @Test
        void verifyAccessTokenRequestWithRefreshTokenWithoutRequestingScopes() throws Throwable {
            val service = addRegisteredService(CollectionUtils.wrapSet(OAuth20GrantTypes.REFRESH_TOKEN));
            val principal = createPrincipal();
            val refreshToken = addRefreshTokenWithScope(principal, List.of("profile"), service);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.REFRESH_TOKEN.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET);
            mockRequest.setParameter(OAuth20Constants.REFRESH_TOKEN, refreshToken.getId());

            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(HttpStatus.SC_OK, mockResponse.getStatus());
            assertTrue(mv.getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));

            if (service.isRenewRefreshToken()) {
                assertTrue(mv.getModel().containsKey(OAuth20Constants.REFRESH_TOKEN));
            } else {
                assertFalse(mv.getModel().containsKey(OAuth20Constants.REFRESH_TOKEN));
            }
            val newRefreshToken = service.isRenewRefreshToken()
                ? ticketRegistry.getTicket(mv.getModel().get(OAuth20Constants.REFRESH_TOKEN).toString(), OAuth20RefreshToken.class)
                : refreshToken;
            assertNotNull(newRefreshToken);
            assertTrue(mv.getModel().containsKey(OAuth20Constants.EXPIRES_IN));
            val accessTokenId = mv.getModel().get(OAuth20Constants.ACCESS_TOKEN).toString();

            val accessToken = ticketRegistry.getTicket(accessTokenId, OAuth20AccessToken.class);
            assertEquals(principal, accessToken.getAuthentication().getPrincipal());

            val timeLeft = Integer.parseInt(mv.getModel().get(OAuth20Constants.EXPIRES_IN).toString());
            assertTrue(timeLeft >= TIMEOUT - 10 - DELTA);
        }

        private void assertUserAuth(final boolean refreshToken, final boolean withClientSecret,
                                    final OAuthRegisteredService registeredService)
                throws Throwable {
            val mockRequest = new MockHttpServletRequest(HttpMethod.POST.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, registeredService.getClientId());
            if (withClientSecret) {
                mockRequest.setParameter(OAuth20Constants.CLIENT_SECRET, registeredService.getClientSecrets().getFirst().getValue());
            }
            mockRequest.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.PASSWORD.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(USERNAME, GOOD_USERNAME);
            mockRequest.setParameter(PASSWORD, GOOD_PASSWORD);
            mockRequest.addHeader(CasProtocolConstants.PARAMETER_SERVICE, REDIRECT_URI);
            val result = performOAuthRequest(mockRequest);
            val mockResponse = result.getResponse();
            val mv = getModelAndView(result);
            assertEquals(200, mockResponse.getStatus());
            assertTrue(mv.getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));
            if (refreshToken) {
                assertTrue(mv.getModel().containsKey(OAuth20Constants.REFRESH_TOKEN));
            }
            assertTrue(mv.getModel().containsKey(OAuth20Constants.EXPIRES_IN));

            val accessTokenId = mv.getModel().get(OAuth20Constants.ACCESS_TOKEN).toString();

            val accessToken = ticketRegistry.getTicket(accessTokenId, OAuth20AccessToken.class);
            assertEquals(GOOD_USERNAME, accessToken.getAuthentication().getPrincipal().getId());

            val timeLeft = Integer.parseInt(mv.getModel().get(OAuth20Constants.EXPIRES_IN).toString());
            assertTrue(timeLeft >= TIMEOUT - 10 - DELTA);
        }

        private OAuth20RefreshToken addRefreshTokenWithScope(
            final Principal principal, final List<String> scopes,
            final OAuthRegisteredService registeredService)
                throws Throwable {
            val authentication = getAuthentication(principal);
            val service = serviceFactory.createService(registeredService.getServiceId());
            val refreshToken = defaultRefreshTokenFactory.create(service, authentication,
                new MockTicketGrantingTicket("casuser"),
                scopes, registeredService.getClientId(), StringUtils.EMPTY, new HashMap<>(),
                OAuth20ResponseTypes.CODE, OAuth20GrantTypes.AUTHORIZATION_CODE);
            ticketRegistry.addTicket(refreshToken);
            return refreshToken;
        }
    }
}
