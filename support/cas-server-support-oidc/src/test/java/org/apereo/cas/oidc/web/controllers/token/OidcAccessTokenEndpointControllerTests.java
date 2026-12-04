package org.apereo.cas.oidc.web.controllers.token;

import module java.base;
import org.apereo.cas.authentication.CoreAuthenticationTestUtils;
import org.apereo.cas.oidc.AbstractOidcTests;
import org.apereo.cas.oidc.OidcConstants;
import org.apereo.cas.services.RegisteredServiceTestUtils;
import org.apereo.cas.support.oauth.OAuth20ClientAuthenticationMethods;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.profile.DefaultOAuth20UserProfile;
import org.apereo.cas.support.oauth.services.DefaultRegisteredServiceOAuthTokenExchangePolicy;
import org.apereo.cas.support.oauth.util.OAuth20Utils;
import org.apereo.cas.ticket.TicketGrantingTicket;
import org.apereo.cas.ticket.TicketGrantingTicketImpl;
import org.apereo.cas.ticket.expiration.TimeoutExpirationPolicy;
import org.apereo.cas.ticket.idtoken.IdTokenGenerationContext;
import org.apereo.cas.token.JwtBuilder;
import org.apereo.cas.util.EncodingUtils;
import org.apereo.cas.util.crypto.CertUtils;
import com.jayway.jsonpath.JsonPath;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.Curve;
import com.nimbusds.jose.jwk.gen.ECKeyGenerator;
import com.nimbusds.jwt.JWTParser;
import com.nimbusds.oauth2.sdk.dpop.DefaultDPoPProofFactory;
import com.nimbusds.oauth2.sdk.token.DPoPAccessToken;
import lombok.val;
import org.apache.hc.core5.http.HttpHeaders;
import org.jose4j.keys.AesKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import java.security.cert.X509Certificate;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * This is {@link OidcAccessTokenEndpointControllerTests}.
 *
 * @author Misagh Moayyed
 * @since 6.3.0
 */
@Tag("OIDCWeb")
class OidcAccessTokenEndpointControllerTests {

    @Nested
    @TestPropertySource(properties = "cas.authn.oidc.core.accepted-issuers-pattern=.*")
    class MvcTests extends AbstractOidcTests {
        private MockMvc mvc;

        @BeforeEach
        void setup() {
            mvc = MockMvcBuilders
                .webAppContextSetup(applicationContext)
                .apply(springSecurity())
                .defaultRequest(post("/")
                    .contextPath("/cas")
                    .header("Host", "sso.example.org")
                    .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_PLAIN)
                    .contentType(MediaType.APPLICATION_JSON)
                )
                .build();
        }

        @Test
        void verifyClientCredentialsWithPrivateJWT() throws Throwable {
            val key = EncodingUtils.generateJsonWebKey(512);
            val registeredService = getOidcRegisteredService(UUID.randomUUID().toString());
            registeredService.setEncryptIdToken(false);
            registeredService.setJwks(key);
            registeredService.setTokenEndpointAuthenticationMethod(OAuth20ClientAuthenticationMethods.PRIVATE_KEY_JWT.getType());

            val audience = casProperties.getServer().getPrefix().concat('/'
                + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.ACCESS_TOKEN_URL);
            val claims = getClaims(registeredService.getClientId(),
                registeredService.getClientId(),
                registeredService.getClientId(),
                audience);
            registeredService.setSupportedGrantTypes(Set.of(OAuth20GrantTypes.CLIENT_CREDENTIALS.getType()));
            servicesManager.save(registeredService);

            val jwt = new String(EncodingUtils.signJwsHMACSha512(new AesKey(key.getBytes(StandardCharsets.UTF_8)),
                claims.toJson().getBytes(StandardCharsets.UTF_8), Map.of()), StandardCharsets.UTF_8);

            mvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.ACCESS_TOKEN_URL)
                    .secure(true)
                    .queryParam(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                    .queryParam(OAuth20Constants.CLIENT_ASSERTION_TYPE, OAuth20Constants.CLIENT_ASSERTION_TYPE_JWT_BEARER)
                    .queryParam(OAuth20Constants.CLIENT_ASSERTION, jwt)
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.name()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").exists())
                .andReturn();
        }

        @Test
        void verifyClientCredentialsWithFormPost() throws Throwable {
            val registeredService = getOidcRegisteredService(UUID.randomUUID().toString());
            registeredService.setEncryptIdToken(false);
            registeredService.setJwtAccessToken(true);
            registeredService.setSupportedGrantTypes(Set.of(OAuth20GrantTypes.CLIENT_CREDENTIALS.getType()));
            registeredService.setTokenEndpointAuthenticationMethod(OAuth20ClientAuthenticationMethods.CLIENT_SECRET_POST.getType());
            servicesManager.save(registeredService);
            mvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.TOKEN_URL)
                    .secure(true)
                    .param(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, registeredService.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.name()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").exists())
                .andReturn();
        }

        @Test
        void verifyClientCredentialsWithTlsEnabled() throws Throwable {
            val registeredService = getOidcRegisteredService(UUID.randomUUID().toString());
            registeredService.setEncryptIdToken(false);
            registeredService.setJwtAccessToken(true);
            registeredService.setSupportedGrantTypes(Set.of(OAuth20GrantTypes.CLIENT_CREDENTIALS.getType()));
            registeredService.setTokenEndpointAuthenticationMethod(OAuth20ClientAuthenticationMethods.TLS_CLIENT_AUTH.getType());
            registeredService.setTlsClientAuthSubjectDn("CN=apereo.org,OU=CAS,O=Apereo,L=Gilbert,ST=AZ,C=US");
            servicesManager.save(registeredService);
            val certificate = CertUtils.readCertificate(new ClassPathResource("RSA1024x509Cert.pem").getInputStream());
            mvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.TOKEN_URL)
                    .secure(true)
                    .queryParam(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.CLIENT_CREDENTIALS.name())
                    .requestAttr("jakarta.servlet.request.X509Certificate", new X509Certificate[]{certificate}))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").exists())
                .andReturn();
        }

        @Test
        void verifyExchangeAccessTokenWithActorTokenIdToken() throws Throwable {
            val registeredService = getOidcRegisteredService(UUID.randomUUID().toString());
            registeredService.setSupportedGrantTypes(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE.getType()));
            val tokenExchangePolicy = new DefaultRegisteredServiceOAuthTokenExchangePolicy()
                .setAllowedActorTokenTypes(Set.of(OAuth20TokenExchangeTypes.ID_TOKEN.getType()))
                .setAllowedTokenTypes(Set.of(OAuth20TokenExchangeTypes.JWT.getType()));
            registeredService.setTokenExchangePolicy(tokenExchangePolicy);
            servicesManager.save(registeredService);

            val accessToken = getAccessToken(registeredService.getClientId());
            ticketRegistry.addTicket(accessToken);
            
            val userProfile = new DefaultOAuth20UserProfile("casuser");
            userProfile.addAttributes((Map) RegisteredServiceTestUtils.getTestAttributes());
            
            val idTokenContext = IdTokenGenerationContext.builder()
                .accessToken(accessToken)
                .userProfile(userProfile)
                .responseType(OAuth20ResponseTypes.CODE)
                .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
                .registeredService(registeredService)
                .build();
            val idToken = oidcIdTokenGenerator.generate(idTokenContext);
            
            val resource = "https://api.example.org/%s".formatted(UUID.randomUUID().toString());
            val result = mvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.TOKEN_URL)
                    .secure(true)
                    .param(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, registeredService.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.RESOURCE, resource)
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN, accessToken.getId())
                    .queryParam(OAuth20Constants.ACTOR_TOKEN, idToken.token())
                    .queryParam(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.ID_TOKEN.getType())
                    .queryParam(OAuth20Constants.SCOPE, OidcConstants.StandardScopes.OPENID.getScope()
                        + ' ' + OidcConstants.StandardScopes.EMAIL.getScope())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())
                    .queryParam(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType())
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").exists())
                .andReturn();

            val json = result.getResponse().getContentAsString();
            val accessTokenAsJwt = JsonPath.read(json, "$.access_token");
            val claims = JwtBuilder.parse(accessTokenAsJwt.toString());
            assertNotNull(claims);
            assertTrue(claims.getClaims().containsKey(OAuth20Constants.CLAIM_ACT));
        }

        @Test
        void verifyExchangeAccessTokenWithIdToken() throws Throwable {
            val registeredService = getOidcRegisteredService(UUID.randomUUID().toString());
            registeredService.setSupportedGrantTypes(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE.getType()));
            val tokenExchangePolicy = new DefaultRegisteredServiceOAuthTokenExchangePolicy()
                .setAllowedTokenTypes(Set.of(OAuth20TokenExchangeTypes.ID_TOKEN.getType()));
            registeredService.setTokenExchangePolicy(tokenExchangePolicy);
            servicesManager.save(registeredService);

            val accessToken = getAccessToken(registeredService.getClientId());
            ticketRegistry.addTicket(accessToken);

            val resource = "https://api.example.org/%s".formatted(UUID.randomUUID().toString());
            mvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.TOKEN_URL)
                    .secure(true)
                    .param(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, registeredService.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.RESOURCE, resource)
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN, accessToken.getId())
                    .queryParam(OAuth20Constants.SCOPE, OidcConstants.StandardScopes.OPENID.getScope()
                        + ' ' + OidcConstants.StandardScopes.EMAIL.getScope())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())
                    .queryParam(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.ID_TOKEN.getType())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id_token").doesNotExist())
                .andExpect(jsonPath("$.access_token").exists())
                .andExpect(jsonPath("$.token_type").value(OAuth20Constants.TOKEN_TYPE_NOT_APPLICABLE))
                .andExpect(jsonPath("$.issued_token_type").value(OAuth20TokenExchangeTypes.ID_TOKEN.getType()))
                .andExpect(jsonPath("$.expires_in").exists())
                .andReturn();

            mvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.TOKEN_URL)
                    .secure(true)
                    .param(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, registeredService.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.RESOURCE, resource)
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN, accessToken.getId())
                    .queryParam(OAuth20Constants.SCOPE, OidcConstants.StandardScopes.EMAIL.getScope())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())
                    .queryParam(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.ID_TOKEN.getType())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_REQUEST))
                .andExpect(jsonPath("$.access_token").doesNotExist());
        }

        @Test
        void verifyExchangeIdTokenRequiresDeviceSecret() throws Throwable {
            val registeredService = getOidcRegisteredService(UUID.randomUUID().toString());
            registeredService.setEncryptIdToken(false);
            registeredService.setSupportedGrantTypes(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE.getType()));
            servicesManager.save(registeredService);

            val accessToken = getAccessToken(registeredService.getClientId(), Set.of(
                OidcConstants.StandardScopes.OPENID.getScope(), OidcConstants.StandardScopes.DEVICE_SSO.getScope()));
            ticketRegistry.addTicket(accessToken.getTicketGrantingTicket());
            ticketRegistry.addTicket(accessToken);
            val idToken = oidcIdTokenGenerator.generate(IdTokenGenerationContext.builder()
                .accessToken(accessToken)
                .userProfile(new DefaultOAuth20UserProfile("casuser"))
                .responseType(OAuth20ResponseTypes.CODE)
                .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
                .registeredService(registeredService)
                .build());

            mvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.TOKEN_URL)
                    .secure(true)
                    .param(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, registeredService.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN, idToken.token())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ID_TOKEN.getType())
                    .queryParam(OAuth20Constants.SCOPE, OidcConstants.StandardScopes.OPENID.getScope())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_REQUEST))
                .andExpect(jsonPath("$.access_token").doesNotExist());

            val issuer = oidcIssuerService.determineIssuer(Optional.empty());
            val nativeSsoExchange = post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.TOKEN_URL)
                .secure(true)
                .param(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                .param(OAuth20Constants.CLIENT_SECRET, registeredService.getClientSecrets().getFirst().getValue())
                .queryParam(OAuth20Constants.SUBJECT_TOKEN, idToken.token())
                .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ID_TOKEN.getType())
                .queryParam(OAuth20Constants.ACTOR_TOKEN, idToken.deviceSecret())
                .queryParam(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.DEVICE_SECRET.getType())
                .queryParam(OAuth20Constants.AUDIENCE, issuer)
                .queryParam(OAuth20Constants.SCOPE, OidcConstants.StandardScopes.OPENID.getScope())
                .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
            mvc.perform(nativeSsoExchange)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INTERACTION_REQUIRED))
                .andExpect(jsonPath("$.access_token").doesNotExist());

            registeredService.setBypassApprovalPrompt(true);
            registeredService.setGenerateRefreshToken(true);
            registeredService.setJwtAccessToken(false);
            servicesManager.save(registeredService);
            val result = mvc.perform(nativeSsoExchange)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").exists())
                .andExpect(jsonPath("$.refresh_token").exists())
                .andExpect(jsonPath("$.id_token").exists())
                .andExpect(jsonPath("$.token_type").value(OAuth20Constants.TOKEN_TYPE_BEARER))
                .andExpect(jsonPath("$.issued_token_type").value(OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType()))
                .andReturn();
            val exchangedToken = OAuth20Utils.resolveAccessToken(ticketRegistry, oidcAccessTokenJwtBuilder,
                JsonPath.read(result.getResponse().getContentAsString(), "$.access_token").toString());
            assertFalse(exchangedToken.getAuthentication().containsAttribute(OAuth20Constants.CLAIM_ACT));
            assertFalse(exchangedToken.getAudience().contains(issuer));
        }

        @Test
        void verifyRefreshKeepsValidDeviceSecret() throws Throwable {
            val registeredService = getOidcRegisteredService(UUID.randomUUID().toString());
            registeredService.setEncryptIdToken(false);
            registeredService.setSupportedGrantTypes(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE.getType()));
            registeredService.setBypassApprovalPrompt(true);
            registeredService.setJwtAccessToken(false);
            servicesManager.save(registeredService);

            val accessToken = getAccessToken(registeredService.getClientId(), Set.of(
                OidcConstants.StandardScopes.OPENID.getScope(), OidcConstants.StandardScopes.DEVICE_SSO.getScope()));
            ticketRegistry.addTicket(accessToken.getTicketGrantingTicket());
            ticketRegistry.addTicket(accessToken);
            val idTokenContext = IdTokenGenerationContext.builder()
                .accessToken(accessToken)
                .userProfile(new DefaultOAuth20UserProfile("casuser"))
                .responseType(OAuth20ResponseTypes.CODE)
                .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
                .registeredService(registeredService)
                .build();
            val codeIdToken = oidcIdTokenGenerator.generate(idTokenContext);
            val deviceSecret = codeIdToken.deviceSecret();
            assertFalse(deviceSecret.isBlank());

            val refreshContext = idTokenContext.withGrantType(OAuth20GrantTypes.REFRESH_TOKEN).withResponseType(OAuth20ResponseTypes.NONE);
            val refreshedIdToken = oidcIdTokenGenerator.generate(refreshContext.withDeviceSecret(deviceSecret));
            assertTrue(refreshedIdToken.deviceSecret().isBlank());
            assertEquals(codeIdToken.claims().getStringClaimValue(OidcConstants.DS_HASH),
                refreshedIdToken.claims().getStringClaimValue(OidcConstants.DS_HASH));
            assertTrue(refreshedIdToken.claims().hasClaim(OidcConstants.CLAIM_SESSION_REF));

            val otherAccessToken = getAccessToken(registeredService.getClientId(), Set.of(
                OidcConstants.StandardScopes.OPENID.getScope(), OidcConstants.StandardScopes.DEVICE_SSO.getScope()));
            ticketRegistry.addTicket(otherAccessToken.getTicketGrantingTicket());
            val otherSessionDeviceSecret = oidcIdTokenGenerator.generate(idTokenContext.withAccessToken(otherAccessToken)).deviceSecret();
            assertFalse(otherSessionDeviceSecret.isBlank());

            for (val presented : Arrays.asList(otherSessionDeviceSecret, "ODS-" + UUID.randomUUID(), null)) {
                val reissued = oidcIdTokenGenerator.generate(refreshContext.withDeviceSecret(presented));
                assertFalse(reissued.deviceSecret().isBlank());
                assertNotEquals(deviceSecret, reissued.deviceSecret());
                assertNotEquals(codeIdToken.claims().getStringClaimValue(OidcConstants.DS_HASH),
                    reissued.claims().getStringClaimValue(OidcConstants.DS_HASH));
            }

            mvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.TOKEN_URL)
                    .secure(true)
                    .param(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, registeredService.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN, refreshedIdToken.token())
                    .queryParam(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ID_TOKEN.getType())
                    .queryParam(OAuth20Constants.ACTOR_TOKEN, deviceSecret)
                    .queryParam(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.DEVICE_SECRET.getType())
                    .queryParam(OAuth20Constants.AUDIENCE, oidcIssuerService.determineIssuer(Optional.empty()))
                    .queryParam(OAuth20Constants.SCOPE, OidcConstants.StandardScopes.OPENID.getScope())
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").exists());
        }

        @Test
        void verifyRefreshTokenUpdatesTicketGrantingTicket() throws Throwable {
            val registeredService = getOidcRegisteredService(UUID.randomUUID().toString());
            registeredService.setSupportedGrantTypes(Set.of(OAuth20GrantTypes.REFRESH_TOKEN.getType(), OAuth20GrantTypes.AUTHORIZATION_CODE.getType()));
            registeredService.setGenerateRefreshToken(true);
            servicesManager.save(registeredService);

            val expirationPolicy = new TimeoutExpirationPolicy(5);
            val ticketGrantingTicket = new TicketGrantingTicketImpl(UUID.randomUUID().toString(),
                RegisteredServiceTestUtils.getAuthentication(), expirationPolicy);
            val expirationTime = expirationPolicy.getIdleExpirationTime(ticketGrantingTicket);
            val lastTimeUsed = ticketGrantingTicket.getLastTimeUsed();
            
            ticketRegistry.addTicket(ticketGrantingTicket);
            val code = addCode(ticketGrantingTicket, registeredService);
            val result = mvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.TOKEN_URL)
                    .secure(true)
                    .param(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, registeredService.getClientSecrets().getFirst().getValue())
                    .queryParam(OAuth20Constants.SCOPE, OidcConstants.StandardScopes.OPENID.getScope())
                    .queryParam(OAuth20Constants.CODE, code.getId())
                    .queryParam(OAuth20Constants.REDIRECT_URI, "https://oauth.example.org")
                    .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.getType()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id_token").exists())
                .andExpect(jsonPath("$.access_token").exists())
                .andExpect(jsonPath("$.refresh_token").exists())
                .andReturn();

            val refreshToken = result.getModelAndView().getModel().get(OAuth20Constants.REFRESH_TOKEN).toString();
            val auth = EncodingUtils.encodeBase64(registeredService.getClientId() + ':' + registeredService.getClientSecrets().getFirst().getValue());

            for (var i = 0; i < 5; i++) {
                mvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.TOKEN_URL)
                        .secure(true)
                        .header(HttpHeaders.AUTHORIZATION, "Basic " + auth)
                        .param(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                        .param(OAuth20Constants.CLIENT_SECRET, registeredService.getClientSecrets().getFirst().getValue())
                        .queryParam(OAuth20Constants.SCOPE, OidcConstants.StandardScopes.OPENID.getScope())
                        .queryParam(OAuth20Constants.REFRESH_TOKEN, refreshToken)
                        .queryParam(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.REFRESH_TOKEN.getType()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id_token").exists())
                    .andExpect(jsonPath("$.access_token").exists());
                Thread.sleep(1000);
            }
            val tgt = ticketRegistry.getTicket(ticketGrantingTicket.getId(), TicketGrantingTicket.class);
            assertNotNull(tgt);
            val updatedExpirationTime = expirationPolicy.getIdleExpirationTime(tgt);
            val updatedLastTimeUsed = tgt.getLastTimeUsed();
            assertTrue(updatedExpirationTime.isAfter(expirationTime));
            assertTrue(updatedLastTimeUsed.isAfter(lastTimeUsed));
        }
    }

    @Nested
    class DefaultTests extends AbstractOidcTests {
        @Test
        void verifyBadEndpointRequest() throws Throwable {
            mockMvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.TOKEN_URL)
                    .with(withHttpRequestProcessor())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .with(request -> {
                        request.setServerName("unknown.issuer.org");
                        return request;
                    }))
                .andExpect(status().isUnauthorized());

            val registeredService = getOidcRegisteredService(UUID.randomUUID().toString());
            servicesManager.save(registeredService);
            val principal = CoreAuthenticationTestUtils.getPrincipal("casuser");
            val code = addCode(principal, registeredService);
            val ecJwk = new ECKeyGenerator(Curve.P_256).keyID("1234567890").generate();
            val proofFactory = new DefaultDPoPProofFactory(ecJwk, JWSAlgorithm.ES256);
            val invalidDpopProof = proofFactory.createDPoPJWT(HttpMethod.POST.name(),
                new URI("https://sso.example.org/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.PROFILE_URL));

            mockMvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.TOKEN_URL)
                    .with(withHttpRequestProcessor())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .header(OAuth20Constants.DPOP, invalidDpopProof.serialize())
                    .param(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, registeredService.getClientSecret())
                    .param(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.getType())
                    .param(OAuth20Constants.REDIRECT_URI, "https://oauth.example.org")
                    .param(OAuth20Constants.CODE, code.getId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_DPOP_PROOF));
        }

        @Test
        void verifyClientNoCode() throws Throwable {
            mockMvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.ACCESS_TOKEN_URL)
                    .with(withHttpRequestProcessor())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(status().isUnauthorized());

            mockMvc.perform(get("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.ACCESS_TOKEN_URL)
                    .with(withHttpRequestProcessor()))
                .andExpect(status().isUnauthorized());
        }

        @Test
        void verifyDPoPRequest() throws Throwable {
            val ecJWK = new ECKeyGenerator(Curve.P_256).keyID("1234567890").generate();
            val proofFactory = new DefaultDPoPProofFactory(ecJWK, JWSAlgorithm.ES256);

            val principal = CoreAuthenticationTestUtils.getPrincipal("casuser");
            val oidcRegisteredService = getOidcRegisteredService(UUID.randomUUID().toString());
            servicesManager.save(oidcRegisteredService);
            val code = addCode(principal, oidcRegisteredService);
            val tokenUri = new URI("https://sso.example.org/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.TOKEN_URL);
            var dpopProof = proofFactory.createDPoPJWT(HttpMethod.POST.name(), tokenUri);
            val result = mockMvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.TOKEN_URL)
                    .with(withHttpRequestProcessor())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .header(OAuth20Constants.DPOP, dpopProof.serialize())
                    .param(OAuth20Constants.CLIENT_ID, oidcRegisteredService.getClientId())
                    .param(OAuth20Constants.CLIENT_SECRET, oidcRegisteredService.getClientSecret())
                    .param(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.AUTHORIZATION_CODE.getType())
                    .param(OAuth20Constants.REDIRECT_URI, "https://oauth.example.org")
                    .param(OAuth20Constants.CODE, code.getId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").exists())
                .andReturn();
            val accessToken = JsonPath.read(result.getResponse().getContentAsString(), "$.access_token").toString();
            assertNotNull(accessToken);
            val dpopAccessToken = JWTParser.parse(accessToken);
            assertNotNull(dpopAccessToken);

            val profileUri = new URI("https://sso.example.org/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.PROFILE_URL);
            dpopProof = proofFactory.createDPoPJWT(HttpMethod.POST.name(), profileUri, new DPoPAccessToken(accessToken));

            mockMvc.perform(post("/cas/" + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.PROFILE_URL)
                    .with(withHttpRequestProcessor())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .header(OAuth20Constants.DPOP, dpopProof.serialize())
                    .header(HttpHeaders.AUTHORIZATION, OAuth20Constants.TOKEN_TYPE_DPOP + ' ' + accessToken))
                .andExpect(status().isOk());
        }
    }

}
