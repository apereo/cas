package org.apereo.cas.support.oauth.web.response.accesstoken;

import module java.base;
import org.apereo.cas.AbstractOAuth20Tests;
import org.apereo.cas.OAuth20TestUtils;
import org.apereo.cas.authentication.Authentication;
import org.apereo.cas.authentication.AuthenticationManager;
import org.apereo.cas.authentication.Credential;
import org.apereo.cas.authentication.DefaultAuthenticationBuilder;
import org.apereo.cas.mock.MockTicketGrantingTicket;
import org.apereo.cas.services.DefaultRegisteredServiceProperty;
import org.apereo.cas.services.RegisteredServiceProperty;
import org.apereo.cas.services.RegisteredServiceTestUtils;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.services.DefaultRegisteredServiceOAuthAccessTokenExpirationPolicy;
import org.apereo.cas.support.oauth.services.DefaultRegisteredServiceOAuthTokenExchangePolicy;
import org.apereo.cas.support.oauth.services.OAuthRegisteredService;
import org.apereo.cas.support.oauth.util.OAuth20Utils;
import org.apereo.cas.support.oauth.validator.token.OAuth20ExpiredTokenException;
import org.apereo.cas.support.oauth.validator.token.OAuth20InvalidTargetException;
import org.apereo.cas.support.oauth.validator.token.device.InvalidOAuth20DeviceTokenException;
import org.apereo.cas.support.oauth.validator.token.device.ThrottledOAuth20DeviceUserCodeApprovalException;
import org.apereo.cas.support.oauth.validator.token.device.UnapprovedOAuth20DeviceUserCodeException;
import org.apereo.cas.support.oauth.web.response.accesstoken.ext.AccessTokenRequestContext;
import org.apereo.cas.ticket.InvalidTicketException;
import org.apereo.cas.ticket.OAuth20Token;
import org.apereo.cas.ticket.TicketGrantingTicket;
import org.apereo.cas.ticket.TicketGrantingTicketImpl;
import org.apereo.cas.ticket.TransientSessionTicket;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessToken;
import org.apereo.cas.ticket.expiration.AlwaysExpiresExpirationPolicy;
import org.apereo.cas.ticket.expiration.TimeoutExpirationPolicy;
import org.apereo.cas.ticket.refreshtoken.OAuth20RefreshToken;
import org.apereo.cas.util.EncodingUtils;
import com.nimbusds.jwt.JWTParser;
import lombok.val;
import org.jooq.lambda.Unchecked;
import org.jose4j.jwe.ContentEncryptionAlgorithmIdentifiers;
import org.jose4j.jwt.JwtClaims;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.context.TestPropertySource;
import static org.awaitility.Awaitility.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * This is {@link OAuth20DefaultTokenGeneratorTests}.
 *
 * @author Misagh Moayyed
 * @since 6.1.0
 */
@Tag("OAuthToken")
class OAuth20DefaultTokenGeneratorTests {
    private static final String MFA_CONTEXT = "mfa-duo";

    @TestConfiguration(value = "ExchangedTokenCustomizerTestConfiguration", proxyBeanMethods = false)
    static class ExchangedTokenCustomizerTestConfiguration {
        @Bean
        public OAuth20AccessTokenGeneratorCustomizer grantTypeRecordingAccessTokenCustomizer() {
            return (tokenRequestContext, accessToken) ->
                accessToken.setCredentialConfigurationIds(List.of(tokenRequestContext.getGrantType().getType()));
        }
    }

    abstract static class BaseTokenExchangeTests extends AbstractOAuth20Tests {
        protected OAuth20AccessToken exchangeAccessToken(final OAuthRegisteredService registeredService,
                                                         final OAuth20AccessToken subjectToken,
                                                         final @Nullable TicketGrantingTicket ticketGrantingTicket)
                throws Throwable {
            return exchangeAccessToken(registeredService, subjectToken, ticketGrantingTicket, OAuth20TokenExchangeTypes.ACCESS_TOKEN);
        }

        protected OAuth20AccessToken exchangeAccessToken(final OAuthRegisteredService registeredService,
                                                         final OAuth20AccessToken subjectToken,
                                                         final @Nullable TicketGrantingTicket ticketGrantingTicket,
                                                         final OAuth20TokenExchangeTypes requestedTokenType)
                throws Throwable {
            ticketRegistry.addTicket(subjectToken);
            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, requestedTokenType.getType());
            mockRequest.setParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
            val tokenRequestContext = buildAccessTokenRequestContext(registeredService, subjectToken.getAuthentication(),
                    OAuth20GrantTypes.TOKEN_EXCHANGE, RegisteredServiceTestUtils.getService(SERVICE_URL), ticketGrantingTicket, mockRequest)
                .withSubjectTokenType(OAuth20TokenExchangeTypes.ACCESS_TOKEN)
                .withGenerateRefreshToken(false);
            return (OAuth20AccessToken) oauthTokenGenerator.generate(tokenRequestContext).getAccessToken().orElseThrow();
        }
    }

    private static Authentication signedInUser(final ZonedDateTime signedInAt) {
        return DefaultAuthenticationBuilder.newInstance(RegisteredServiceTestUtils.getAuthentication("casuser"))
            .setAuthenticationDate(signedInAt)
            .addAttribute(AuthenticationManager.AUTHENTICATION_METHOD_ATTRIBUTE, "LdapAuthenticationHandler")
            .addAttribute(Credential.CREDENTIAL_TYPE_ATTRIBUTE, "UsernamePasswordCredential")
            .addAttribute("authnContextClass", MFA_CONTEXT)
            .addAttribute(OAuth20Constants.SCOPE, "admin")
            .addAttribute(OAuth20Constants.DPOP_CONFIRMATION, "subject-thumbprint")
            .build();
    }

    private static void assertSignedInUser(final OAuth20AccessToken exchangedToken, final ZonedDateTime signedInAt) {
        assertEquals(OAuth20GrantTypes.TOKEN_EXCHANGE, exchangedToken.getGrantType());
        assertEquals(OAuth20ResponseTypes.NONE, exchangedToken.getResponseType());
        val authentication = exchangedToken.getAuthentication();
        assertEquals(signedInAt.toInstant(), authentication.getAuthenticationDate().toInstant());
        val attributes = authentication.getAttributes();
        assertEquals(List.of(OAuth20GrantTypes.TOKEN_EXCHANGE.getType()), attributes.get(OAuth20Constants.GRANT_TYPE));
        assertEquals(List.of("LdapAuthenticationHandler"), attributes.get(AuthenticationManager.AUTHENTICATION_METHOD_ATTRIBUTE));
        assertEquals(List.of("UsernamePasswordCredential"), attributes.get(Credential.CREDENTIAL_TYPE_ATTRIBUTE));
        assertEquals(List.of(MFA_CONTEXT), attributes.get("authnContextClass"));
        assertFalse(attributes.containsKey(OAuth20Constants.SCOPE));
        assertFalse(attributes.containsKey(OAuth20Constants.DPOP_CONFIRMATION));
    }

    @Nested
    @TestPropertySource(properties = {
        "cas.authn.oauth.access-token.crypto.alg=" + ContentEncryptionAlgorithmIdentifiers.AES_128_CBC_HMAC_SHA_256,
        "cas.authn.oauth.access-token.crypto.encryption.key=AZ5y4I9qzKPYUVNL2Td4RMbpg6Z-ldui8VEFg8hsj1M",
        "cas.authn.oauth.access-token.crypto.signing.key=cAPyoHMrOMWrwydOXzBA-ufZQM-TilnLjbRgMQWlUlwFmy07bOtAgCIdNBma3c5P4ae_JV6n1OpOAYqSh2NkmQ",
        "cas.authn.oauth.access-token.crypto.enabled=true",
        "cas.authn.oauth.device-token.refresh-interval=PT1S"
    })
    class DefaultTests extends BaseTokenExchangeTests {
        @Test
        void verifyExchangeTokensWithActor() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret",
                Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
            val key = EncodingUtils.generateJsonWebKey(512);
            registeredService.getProperties().put(
                RegisteredServiceProperty.RegisteredServiceProperties.ACCESS_TOKEN_AS_JWT_SIGNING_KEY.getPropertyName(),
                new DefaultRegisteredServiceProperty(key));
            servicesManager.save(registeredService);

            val subjectToken = getAccessToken(registeredService.getServiceId(), registeredService.getClientId());
            ticketRegistry.addTicket(subjectToken);

            val actorToken = getAccessToken(RegisteredServiceTestUtils.getAuthentication("adminuser"),
                registeredService.getServiceId(), registeredService.getClientId());
            ticketRegistry.addTicket(actorToken);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType());
            mockRequest.setParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
            mockRequest.setParameter(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
            mockRequest.setParameter(OAuth20Constants.ACTOR_TOKEN, actorToken.getId());

            val service = RegisteredServiceTestUtils.getService(SERVICE_URL);
            val authentication = RegisteredServiceTestUtils.getAuthentication("casuser");
            val actorAuthentication = DefaultAuthenticationBuilder.newInstance(actorToken.getAuthentication())
                .addAttribute(OAuth20Constants.CLIENT_ID, "actor-client")
                .build();
            val tokenRequestContext = buildAccessTokenRequestContext(registeredService, authentication,
                OAuth20GrantTypes.TOKEN_EXCHANGE, service, mockRequest).withActorToken(actorAuthentication);
            val result = oauthTokenGenerator.generate(tokenRequestContext);
            assertNotNull(result);
            val mv = generateAccessTokenResponse(registeredService, service, result, tokenRequestContext);
            val id = mv.getModel().get(OAuth20Constants.ACCESS_TOKEN).toString();
            val claims = accessTokenJwtBuilder.unpack(Optional.of(registeredService), id);
            assertNotNull(claims);
            val actor = claims.getJSONObjectClaim(OAuth20Constants.CLAIM_ACT);
            assertEquals("adminuser", actor.get(OAuth20Constants.CLAIM_SUB));
            assertEquals("actor-client", actor.get(OAuth20Constants.CLIENT_ID));
        }

        @Test
        void verifyExchangeKeepsHowTheUserSignedIn() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret",
                Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
            servicesManager.save(registeredService);
            val signedInAt = ZonedDateTime.now(ZoneOffset.UTC).minusHours(2).truncatedTo(ChronoUnit.SECONDS);

            val sessionToken = getAccessToken(RegisteredServiceTestUtils.getAuthentication("casuser"),
                registeredService.getServiceId(), registeredService.getClientId());
            val fromSession = exchangeAccessToken(registeredService, sessionToken,
                new MockTicketGrantingTicket(signedInUser(signedInAt)));
            assertSignedInUser(fromSession, signedInAt);

            val sessionlessToken = getAccessToken(signedInUser(signedInAt),
                registeredService.getServiceId(), registeredService.getClientId());
            val withoutSession = exchangeAccessToken(registeredService, sessionlessToken, null);
            assertSignedInUser(withoutSession, signedInAt);
        }

        @Test
        void verifyExchangedTokenCarriesNoAuthorizationDetails() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret",
                Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
            servicesManager.save(registeredService);
            val subjectToken = getAccessToken(registeredService.getServiceId(), registeredService.getClientId());
            doReturn(List.of(new LinkedHashMap<>(Map.of("type", "openid_credential")))).when(subjectToken).getAuthorizationDetails();
            when(subjectToken.hasAuthorizationDetails()).thenReturn(true);
            val exchangedToken = exchangeAccessToken(registeredService, subjectToken, new MockTicketGrantingTicket("casuser"));
            assertFalse(exchangedToken.hasAuthorizationDetails());
            assertTrue(exchangedToken.getAuthorizationDetails().isEmpty());
        }

        @Test
        void verifyExchangedTokensAreLimitedByPolicy() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret",
                Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
            registeredService.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy().setMaxTimeToLive("PT60S"));
            servicesManager.save(registeredService);

            val subjectToken = getAccessToken(registeredService.getServiceId(), registeredService.getClientId());
            ticketRegistry.addTicket(subjectToken);
            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
            mockRequest.setParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
            val tokenRequestContext = buildAccessTokenRequestContext(registeredService, subjectToken.getAuthentication(),
                    OAuth20GrantTypes.TOKEN_EXCHANGE, RegisteredServiceTestUtils.getService(SERVICE_URL),
                    new MockTicketGrantingTicket("casuser"), mockRequest)
                .withSubjectTokenType(OAuth20TokenExchangeTypes.ACCESS_TOKEN);
            val result = oauthTokenGenerator.generate(tokenRequestContext);
            val accessToken = (OAuth20AccessToken) result.getAccessToken().orElseThrow();
            assertEquals(60L, accessToken.getExpirationPolicy().getTimeToLive());
            val refreshToken = (OAuth20RefreshToken) result.getRefreshToken().orElseThrow();
            assertEquals(60L, refreshToken.getExpirationPolicy().getTimeToLive());

            registeredService.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy().setMaxTimeToLive("P30D"));
            servicesManager.save(registeredService);
            val uncapped = (OAuth20AccessToken) oauthTokenGenerator.generate(tokenRequestContext.withRegisteredService(registeredService))
                .getAccessToken().orElseThrow();
            assertTrue(uncapped.getExpirationPolicy().getTimeToLive() > 60L);
        }

        @Test
        void verifyRevokingSubjectRevokesExchangedTokens() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret",
                Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
            servicesManager.save(registeredService);
            val subjectToken = getAccessToken(registeredService.getServiceId(), registeredService.getClientId());
            val exchanged = exchangeAccessToken(registeredService, subjectToken, new MockTicketGrantingTicket("casuser"));
            val exchangedAgain = exchangeAccessToken(registeredService, exchanged, new MockTicketGrantingTicket("casuser"));
            val unrelated = exchangeAccessToken(registeredService,
                getAccessToken(registeredService.getServiceId(), registeredService.getClientId()), new MockTicketGrantingTicket("casuser"));

            val recordId = OAuth20Utils.getExchangedTokensTicketId(subjectToken.getId());
            val exchangeRecord = ticketRegistry.getTicket(recordId, TransientSessionTicket.class);
            assertEquals(List.of(exchanged.getId()), exchangeRecord.getProperty(OAuth20Utils.EXCHANGED_TOKENS, List.class));
            assertEquals(exchanged.getExpirationPolicy().toMaximumExpirationTime(exchanged).toInstant(),
                exchangeRecord.getExpirationPolicy().toMaximumExpirationTime(exchangeRecord).toInstant());
            assertNull(exchangeRecord.getService());

            assertTrue(OAuth20Utils.revokeToken(ticketRegistry, subjectToken.getId()) > 0);
            assertNull(ticketRegistry.getTicket(subjectToken.getId()));
            assertNull(ticketRegistry.getTicket(exchanged.getId()));
            assertNull(ticketRegistry.getTicket(exchangedAgain.getId()));
            assertNull(ticketRegistry.getTicket(recordId));
            assertNull(ticketRegistry.getTicket(OAuth20Utils.getExchangedTokensTicketId(exchanged.getId())));
            assertNotNull(ticketRegistry.getTicket(unrelated.getId()));
        }

        @Test
        void verifyStatelessSubjectRecordsNothing() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret",
                Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
            servicesManager.save(registeredService);
            val subjectToken = getAccessToken(registeredService.getServiceId(), registeredService.getClientId());
            when(subjectToken.isStateless()).thenReturn(true);
            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
            val tokenRequestContext = buildAccessTokenRequestContext(registeredService, subjectToken.getAuthentication(),
                    OAuth20GrantTypes.TOKEN_EXCHANGE, RegisteredServiceTestUtils.getService(SERVICE_URL),
                    new MockTicketGrantingTicket("casuser"), mockRequest)
                .withSubjectTokenType(OAuth20TokenExchangeTypes.ACCESS_TOKEN)
                .withSubjectToken(subjectToken)
                .withGenerateRefreshToken(false);
            val exchanged = oauthTokenGenerator.generate(tokenRequestContext).getAccessToken().orElseThrow();
            assertNotNull(ticketRegistry.getTicket(exchanged.getId()));
            assertNull(ticketRegistry.getTicket(OAuth20Utils.getExchangedTokensTicketId(subjectToken.getId())));
        }

        @Test
        void verifyExchangedRefreshTokenKeepsTheLimitsOfTheExchange() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret",
                Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE, OAuth20GrantTypes.REFRESH_TOKEN));
            registeredService.setGenerateRefreshToken(true);
            registeredService.setRenewRefreshToken(true);
            registeredService.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy().setMaxTimeToLive("PT60S"));
            servicesManager.save(registeredService);
            val ticketGrantingTicket = new MockTicketGrantingTicket("casuser");
            val audience = "https://api.example.org";
            val otherAudience = "https://other.example.org";
            val subjectToken = getAccessToken(registeredService.getServiceId(), registeredService.getClientId());
            val actorToken = getAccessToken(RegisteredServiceTestUtils.getAuthentication("adminuser"),
                registeredService.getServiceId(), registeredService.getClientId());
            ticketRegistry.addTicket(subjectToken);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.REFRESH_TOKEN.getType());
            mockRequest.setParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
            mockRequest.setParameter(OAuth20Constants.AUDIENCE, audience);
            mockRequest.addParameter(OAuth20Constants.AUDIENCE, otherAudience);
            val exchangeContext = buildAccessTokenRequestContext(registeredService, subjectToken.getAuthentication(),
                    OAuth20GrantTypes.TOKEN_EXCHANGE, RegisteredServiceTestUtils.getService(SERVICE_URL), ticketGrantingTicket, mockRequest)
                .withSubjectTokenType(OAuth20TokenExchangeTypes.ACCESS_TOKEN)
                .withGenerateRefreshToken(false)
                .withResources(new LinkedHashSet<>(Set.of(otherAudience)))
                .withActorToken(actorToken.getAuthentication());
            val result = oauthTokenGenerator.generate(exchangeContext);
            assertTrue(result.getAccessToken().isEmpty());
            val exchanged = (OAuth20RefreshToken) result.getRefreshToken().orElseThrow();
            assertNotNull(ticketRegistry.getTicket(exchanged.getId()));
            assertEquals(Set.of(audience, otherAudience), exchanged.getAudience());
            assertEquals(Set.of(otherAudience), exchanged.getResources());
            assertEquals(60L, exchanged.getExpirationPolicy().getTimeToLive());
            assertEquals(OAuth20GrantTypes.TOKEN_EXCHANGE, exchanged.getGrantType());
            assertTrue(exchanged.getAuthentication().containsAttribute(OAuth20Constants.CLAIM_ACT));
            assertTrue(exchanged.getAccessTokens().isEmpty());
            val subjectRecordId = OAuth20Utils.getExchangedTokensTicketId(subjectToken.getId());
            assertEquals(List.of(exchanged.getId()), ticketRegistry.getTicket(subjectRecordId, TransientSessionTicket.class)
                .getProperty(OAuth20Utils.EXCHANGED_TOKENS, List.class));

            val refreshContext = AccessTokenRequestContext.builder()
                .clientId(registeredService.getClientId())
                .authentication(exchanged.getAuthentication())
                .service(RegisteredServiceTestUtils.getService(SERVICE_URL))
                .scopes(exchanged.getScopes())
                .token(exchanged)
                .grantType(OAuth20GrantTypes.REFRESH_TOKEN)
                .generateRefreshToken(true)
                .expireOldRefreshToken(true)
                .registeredService(registeredService)
                .ticketGrantingTicket(ticketGrantingTicket)
                .build();
            val beyondTargets = refreshContext.withResources(new LinkedHashSet<>(Set.of("https://elsewhere.example.org")));
            assertThrows(OAuth20InvalidTargetException.class, () -> oauthTokenGenerator.generate(beyondTargets));
            assertNotNull(ticketRegistry.getTicket(exchanged.getId()));

            val refreshed = oauthTokenGenerator.generate(refreshContext.withResources(new LinkedHashSet<>(Set.of(audience))));
            val accessToken = (OAuth20AccessToken) refreshed.getAccessToken().orElseThrow();
            assertEquals(Set.of(audience), accessToken.getAudience());
            assertTrue(accessToken.getExpirationPolicy().getTimeToLive() <= 60L);
            assertTrue(accessToken.getAuthentication().containsAttribute(OAuth20Constants.CLAIM_ACT));
            val replacement = (OAuth20RefreshToken) refreshed.getRefreshToken().orElseThrow();
            assertNull(ticketRegistry.getTicket(exchanged.getId()));
            assertEquals(Set.of(audience, otherAudience), replacement.getAudience());
            assertEquals(Set.of(otherAudience), replacement.getResources());
            assertTrue(replacement.getExpirationPolicy().getTimeToLive() <= 60L);
            assertTrue(replacement.getAuthentication().containsAttribute(OAuth20Constants.CLAIM_ACT));
            val exchangedRecordId = OAuth20Utils.getExchangedTokensTicketId(exchanged.getId());
            assertEquals(List.of(accessToken.getId(), replacement.getId()),
                ticketRegistry.getTicket(exchangedRecordId, TransientSessionTicket.class).getProperty(OAuth20Utils.EXCHANGED_TOKENS, List.class));

            assertTrue(OAuth20Utils.revokeToken(ticketRegistry, subjectToken.getId()) > 0);
            assertNull(ticketRegistry.getTicket(replacement.getId()));
            assertNull(ticketRegistry.getTicket(accessToken.getId()));
            assertNull(ticketRegistry.getTicket(subjectRecordId));
            assertNull(ticketRegistry.getTicket(exchangedRecordId));
        }

        @Test
        void verifyExchangedRefreshTokenIsTheIssuedToken() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret",
                Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE, OAuth20GrantTypes.REFRESH_TOKEN));
            registeredService.setGenerateRefreshToken(true);
            registeredService.setJwtRefreshToken(true);
            servicesManager.save(registeredService);
            val subjectToken = getAccessToken(registeredService.getServiceId(), registeredService.getClientId());
            ticketRegistry.addTicket(subjectToken);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.REFRESH_TOKEN.getType());
            mockRequest.setParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
            val service = RegisteredServiceTestUtils.getService(SERVICE_URL);
            val exchangeContext = buildAccessTokenRequestContext(registeredService, subjectToken.getAuthentication(),
                    OAuth20GrantTypes.TOKEN_EXCHANGE, service, new MockTicketGrantingTicket("casuser"), mockRequest)
                .withSubjectTokenType(OAuth20TokenExchangeTypes.ACCESS_TOKEN)
                .withGenerateRefreshToken(false);
            val result = oauthTokenGenerator.generate(exchangeContext);
            val refreshToken = result.getRefreshToken().orElseThrow();
            val model = generateAccessTokenResponse(registeredService, service, result, exchangeContext).getModel();
            assertEquals(OAuth20TokenExchangeTypes.REFRESH_TOKEN.getType(), model.get(OAuth20Constants.ISSUED_TOKEN_TYPE));
            assertEquals(OAuth20Constants.TOKEN_TYPE_NOT_APPLICABLE, model.get(OAuth20Constants.TOKEN_TYPE));
            assertFalse(model.containsKey(OAuth20Constants.REFRESH_TOKEN));
            assertTrue((Long) model.get(OAuth20Constants.EXPIRES_IN) > 0);
            val issued = model.get(OAuth20Constants.ACCESS_TOKEN).toString();
            assertNotNull(JWTParser.parse(issued));
            assertEquals(refreshToken.getId(), extractAccessTokenFrom(issued));
        }

        @Test
        void verifyRefreshTokenAsSubjectToken() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret",
                Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE, OAuth20GrantTypes.REFRESH_TOKEN));
            registeredService.setGenerateRefreshToken(true);
            registeredService.setRenewRefreshToken(true);
            registeredService.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy().setAllowRefreshTokenSubject(true));
            servicesManager.save(registeredService);
            val ticketGrantingTicket = new MockTicketGrantingTicket("casuser");
            val subjectToken = addRefreshToken(RegisteredServiceTestUtils.getPrincipal("casuser"), registeredService);
            subjectToken.setAuthorizationDetails(List.of(new LinkedHashMap<String, Object>(Map.of("type", "payment_initiation"))));
            ticketRegistry.updateTicket(subjectToken);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
            mockRequest.setParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
            val exchangeContext = buildAccessTokenRequestContext(registeredService, subjectToken.getAuthentication(),
                    OAuth20GrantTypes.TOKEN_EXCHANGE, RegisteredServiceTestUtils.getService(SERVICE_URL), ticketGrantingTicket, mockRequest)
                .withSubjectTokenType(OAuth20TokenExchangeTypes.REFRESH_TOKEN)
                .withGenerateRefreshToken(false);
            val exchanged = (OAuth20AccessToken) oauthTokenGenerator.generate(exchangeContext).getAccessToken().orElseThrow();
            assertEquals(OAuth20GrantTypes.TOKEN_EXCHANGE, exchanged.getGrantType());
            assertEquals(subjectToken.getAuthentication().getPrincipal().getId(), exchanged.getAuthentication().getPrincipal().getId());
            assertTrue(exchanged.getAuthorizationDetails().isEmpty());
            assertNotNull(ticketRegistry.getTicket(subjectToken.getId()));
            val subjectRecordId = OAuth20Utils.getExchangedTokensTicketId(subjectToken.getId());
            assertEquals(List.of(exchanged.getId()), ticketRegistry.getTicket(subjectRecordId, TransientSessionTicket.class)
                .getProperty(OAuth20Utils.EXCHANGED_TOKENS, List.class));

            val refreshContext = AccessTokenRequestContext.builder()
                .clientId(registeredService.getClientId())
                .authentication(subjectToken.getAuthentication())
                .service(RegisteredServiceTestUtils.getService(SERVICE_URL))
                .scopes(subjectToken.getScopes())
                .token(subjectToken)
                .grantType(OAuth20GrantTypes.REFRESH_TOKEN)
                .generateRefreshToken(true)
                .expireOldRefreshToken(true)
                .registeredService(registeredService)
                .ticketGrantingTicket(ticketGrantingTicket)
                .build();
            val refreshed = oauthTokenGenerator.generate(refreshContext);
            val accessToken = (OAuth20AccessToken) refreshed.getAccessToken().orElseThrow();
            assertTrue(accessToken.getAudience().isEmpty());
            val replacement = refreshed.getRefreshToken().orElseThrow();
            assertEquals(List.of(exchanged.getId()), ticketRegistry.getTicket(OAuth20Utils.getExchangedTokensTicketId(replacement.getId()),
                TransientSessionTicket.class).getProperty(OAuth20Utils.EXCHANGED_TOKENS, List.class));

            assertTrue(OAuth20Utils.revokeToken(ticketRegistry, replacement.getId()) > 0);
            assertNull(ticketRegistry.getTicket(exchanged.getId()));
            assertNull(ticketRegistry.getTicket(accessToken.getId()));
        }

        @Test
        void verifyExchangeTokens() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret",
                Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
            servicesManager.save(registeredService);

            val accessToken = getAccessToken(registeredService.getServiceId(), registeredService.getClientId());
            when(accessToken.getResources()).thenReturn(Set.of("https://api.example.org/"));
            ticketRegistry.addTicket(accessToken);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            mockRequest.setParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
            mockRequest.setParameter(OAuth20Constants.AUDIENCE, "https://backend.example.org/");
            mockRequest.setParameter(OAuth20Constants.SUBJECT_TOKEN, accessToken.getId());

            val mv = generateAccessTokenResponseAndGetModelAndView(registeredService,
                RegisteredServiceTestUtils.getAuthentication("casuser"),
                OAuth20GrantTypes.TOKEN_EXCHANGE, mockRequest);
            assertNotNull(mv);
            val id = mv.getModel().get(OAuth20Constants.ACCESS_TOKEN).toString();
            val at = ticketRegistry.getTicket(id, OAuth20AccessToken.class);
            assertNotNull(at);
            val attributes = at.getAuthentication().getPrincipal().getAttributes();
            assertTrue(attributes.containsKey("givenName"));
            assertTrue(attributes.containsKey("uid"));
            assertTrue(attributes.containsKey("username"));
            assertTrue(mv.getModel().containsKey(OAuth20Constants.EXPIRES_IN));
            assertTrue(mv.getModel().containsKey(OAuth20Constants.TOKEN_TYPE));
            assertTrue(mv.getModel().containsKey(OAuth20Constants.ISSUED_TOKEN_TYPE));
            assertTrue(at.getResources().isEmpty());
            assertEquals(Set.of("https://backend.example.org/"), at.getAudience());
        }

        @Test
        void verifyRequestedClaims() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret", new LinkedHashSet<>());
            servicesManager.save(registeredService);
            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            val claims = "\"userinfo\": {\"given_name\": {\"essential\": true}}";
            mockRequest.addParameter(OAuth20Constants.CLAIMS, claims);
            val mv = generateAccessTokenResponseAndGetModelAndView(registeredService,
                RegisteredServiceTestUtils.getAuthentication("casuser"),
                OAuth20GrantTypes.AUTHORIZATION_CODE, mockRequest);
            assertNotNull(mv);
            val id = mv.getModel().get(OAuth20Constants.ACCESS_TOKEN).toString();
            val at = ticketRegistry.getTicket(id, OAuth20AccessToken.class);
            assertTrue(at.getAuthentication().getAttributes().containsKey("given_name"));
        }

        @Test
        void verifyAccessTokenNeverAdded() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret", new LinkedHashSet<>());
            registeredService.setAccessTokenExpirationPolicy(new DefaultRegisteredServiceOAuthAccessTokenExpirationPolicy()
                .setMaxTimeToLive("PT0S").setTimeToKill("PT0S"));
            servicesManager.save(registeredService);
            val mv = generateAccessTokenResponseAndGetModelAndView(registeredService);
            assertFalse(mv.getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));
            assertFalse(mv.getModel().containsKey(OAuth20Constants.TOKEN_TYPE));
        }

        @Test
        void verifyAccessTokenAsJwt() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret", new LinkedHashSet<>());
            registeredService.setJwtAccessToken(true);
            servicesManager.save(registeredService);

            val mv = generateAccessTokenResponseAndGetModelAndView(registeredService);
            assertTrue(mv.getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));

            val at = mv.getModel().get(OAuth20Constants.ACCESS_TOKEN).toString();
            val decoded = oauthAccessTokenJwtCipherExecutor.decode(at).toString();
            assertNotNull(decoded);

            val jwt = JwtClaims.parse(decoded);
            assertNotNull(jwt);

            val ticketId = jwt.getJwtId();
            assertNotNull(ticketId);
            assertNotNull(ticketRegistry.getTicket(ticketId, OAuth20AccessToken.class));
        }

        @Test
        void verifySlowDown() throws Throwable {
            val token = defaultDeviceTokenFactory.createDeviceCode(RegisteredServiceTestUtils.getService("https://device.oauth.org"), List.of());
            ticketRegistry.addTicket(token);
            val userCode = defaultDeviceUserCodeFactory.createDeviceUserCode(token.getService());
            token.setUserCode(userCode.getId());
            ticketRegistry.addTicket(userCode);
            val tokenRequestContext = AccessTokenRequestContext.builder()
                .responseType(OAuth20ResponseTypes.DEVICE_CODE)
                .deviceCode(token.getId())
                .authentication(RegisteredServiceTestUtils.getAuthentication())
                .registeredService(getRegisteredService(token.getService().getId(), "secret"))
                .build();
            assertThrows(ThrottledOAuth20DeviceUserCodeApprovalException.class, () -> oauthTokenGenerator.generate(tokenRequestContext));
        }

        @Test
        void verifyDeviceCodeBelongsToPollingClient() throws Throwable {
            val token = defaultDeviceTokenFactory.createDeviceCode(
                RegisteredServiceTestUtils.getService("https://device.oauth.org"), List.of(), "device-client");
            ticketRegistry.addTicket(token);
            val tokenRequestContext = AccessTokenRequestContext.builder()
                .responseType(OAuth20ResponseTypes.DEVICE_CODE)
                .deviceCode(token.getId())
                .authentication(RegisteredServiceTestUtils.getAuthentication())
                .registeredService(getRegisteredService("other-client", "secret"))
                .build();
            assertThrows(InvalidOAuth20DeviceTokenException.class, () -> oauthTokenGenerator.generate(tokenRequestContext));
        }

        /**
         * A device code is created with its last-used time set to its creation time, so the very
         * first poll for it arrives inside the configured refresh interval and is turned away as
         * too soon. Only once that interval has passed does the generator get as far as reporting
         * that the user code is still unapproved, which is what this test is about. Polling for
         * that is sound rather than a disguised pause: a request rejected as too soon leaves the
         * device code untouched, so retrying does not push the interval out ahead of itself.
         *
         * @throws Throwable in case of failure
         */
        @Test
        void verifyUnapproved() throws Throwable {
            val clientId = "device-client";
            val token = defaultDeviceTokenFactory.createDeviceCode(
                RegisteredServiceTestUtils.getService("https://device.oauth.org"), List.of(), clientId);
            ticketRegistry.addTicket(token);
            val userCode = defaultDeviceUserCodeFactory.createDeviceUserCode(token.getService());
            token.setUserCode(userCode.getId());
            ticketRegistry.addTicket(userCode);

            val tokenRequestContext = AccessTokenRequestContext.builder()
                .responseType(OAuth20ResponseTypes.DEVICE_CODE)
                .deviceCode(token.getId())
                .authentication(RegisteredServiceTestUtils.getAuthentication())
                .registeredService(getRegisteredService(clientId, "secret"))
                .build();
            await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThrows(UnapprovedOAuth20DeviceUserCodeException.class, () -> oauthTokenGenerator.generate(tokenRequestContext)));
        }

        @Test
        void verifyExpiredUserCode() throws Throwable {
            val token = defaultDeviceTokenFactory.createDeviceCode(
                RegisteredServiceTestUtils.getService("https://device.oauth.org"), List.of());
            ticketRegistry.addTicket(token);
            val userCode = defaultDeviceUserCodeFactory.createDeviceUserCode(token.getService());
            token.setUserCode(userCode.getId());
            ticketRegistry.addTicket(userCode);

            val holder = AccessTokenRequestContext.builder()
                .responseType(OAuth20ResponseTypes.DEVICE_CODE)
                .deviceCode(token.getId())
                .authentication(RegisteredServiceTestUtils.getAuthentication())
                .registeredService(getRegisteredService(token.getService().getId(), "secret"))
                .build();
            userCode.markTicketExpired();
            assertThrows(OAuth20ExpiredTokenException.class, () -> oauthTokenGenerator.generate(holder));
        }

        @Test
        void verifyDeviceCodeExpired() throws Throwable {
            val token = defaultDeviceTokenFactory.createDeviceCode(
                RegisteredServiceTestUtils.getService("https://device.oauth.org"), List.of());
            ticketRegistry.addTicket(token);
            val userCode = defaultDeviceUserCodeFactory.createDeviceUserCode(token.getService());
            token.setUserCode(userCode.getId());
            ticketRegistry.addTicket(userCode);
            val holder = AccessTokenRequestContext.builder()
                .responseType(OAuth20ResponseTypes.DEVICE_CODE)
                .deviceCode(token.getId())
                .authentication(RegisteredServiceTestUtils.getAuthentication())
                .registeredService(getRegisteredService(token.getService().getId(), "secret"))
                .build();
            token.markTicketExpired();
            assertThrows(OAuth20ExpiredTokenException.class, () -> oauthTokenGenerator.generate(holder));
            assertNull(ticketRegistry.getTicket(token.getId(), _ -> true));
            assertThrows(InvalidOAuth20DeviceTokenException.class, () -> oauthTokenGenerator.generate(holder));
        }

        @Test
        void verifyTicketGrantingTicketUpdated() throws Throwable {
            val registeredService = getRegisteredService(SERVICE_URL, UUID.randomUUID().toString(), "secret");
            servicesManager.save(registeredService);
            val authentication = RegisteredServiceTestUtils.getAuthentication(UUID.randomUUID().toString());
            val service = RegisteredServiceTestUtils.getService(SERVICE_URL);
            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            val ticketGrantingTicket = new TicketGrantingTicketImpl(UUID.randomUUID().toString(), authentication,
                new TimeoutExpirationPolicy(5));
            val lastUsedTime = ticketGrantingTicket.getLastTimeUsed();
            val tokenRequestContext = buildAccessTokenRequestContext(registeredService, authentication,
                OAuth20GrantTypes.AUTHORIZATION_CODE, service, ticketGrantingTicket, mockRequest);

            val result = oauthTokenGenerator.generate(tokenRequestContext);
            val accessToken = result.getAccessToken().map(OAuth20AccessToken.class::cast).orElseThrow();
            assertNotNull(accessToken.getTicketGrantingTicket());
            assertTrue(accessToken.getTicketGrantingTicket().getLastTimeUsed().isAfter(lastUsedTime));
        }

        @Test
        void verifyTicketGrantingTicketUpdatedOncePerCodeExchange() throws Throwable {
            val registeredService = getRegisteredService(SERVICE_URL, UUID.randomUUID().toString(), "secret");
            servicesManager.save(registeredService);
            val authentication = RegisteredServiceTestUtils.getAuthentication(UUID.randomUUID().toString());
            val ticketGrantingTicket = new TicketGrantingTicketImpl(UUID.randomUUID().toString(), authentication,
                new TimeoutExpirationPolicy(5));
            ticketRegistry.addTicket(ticketGrantingTicket);
            val tokenRequestContext = AccessTokenRequestContext.builder()
                .clientId(registeredService.getClientId())
                .service(RegisteredServiceTestUtils.getService(SERVICE_URL))
                .authentication(authentication)
                .registeredService(registeredService)
                .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
                .responseType(OAuth20ResponseTypes.CODE)
                .ticketGrantingTicket(ticketGrantingTicket)
                .token(addCode(authentication.getPrincipal(), registeredService))
                .generateRefreshToken(true)
                .build();

            val result = oauthTokenGenerator.generate(tokenRequestContext);
            assertTrue(result.getAccessToken().isPresent());
            assertTrue(result.getRefreshToken().isPresent());
            assertEquals(1, ticketGrantingTicket.getCountOfUses());
        }

        @Test
        void verifyCodeRedeemedOnce() throws Throwable {
            val registeredService = getRegisteredService(SERVICE_URL, UUID.randomUUID().toString(), "secret");
            servicesManager.save(registeredService);
            val authentication = RegisteredServiceTestUtils.getAuthentication(UUID.randomUUID().toString());
            val ticketGrantingTicket = new TicketGrantingTicketImpl(UUID.randomUUID().toString(), authentication,
                new TimeoutExpirationPolicy(5));
            ticketRegistry.addTicket(ticketGrantingTicket);
            val code = addCode(authentication.getPrincipal(), registeredService);
            val tokenRequestContext = AccessTokenRequestContext.builder()
                .clientId(registeredService.getClientId())
                .service(RegisteredServiceTestUtils.getService(SERVICE_URL))
                .authentication(authentication)
                .registeredService(registeredService)
                .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
                .responseType(OAuth20ResponseTypes.CODE)
                .ticketGrantingTicket(ticketGrantingTicket)
                .token(code)
                .build();

            assertTrue(oauthTokenGenerator.generate(tokenRequestContext).getAccessToken().isPresent());
            assertNull(ticketRegistry.getTicket(code.getId()));
            assertThrows(InvalidTicketException.class, () -> oauthTokenGenerator.generate(tokenRequestContext));
        }

        @Test
        void verifyDeviceCodeRedeemedOnceUnderConcurrency() throws Throwable {
            val clientId = UUID.randomUUID().toString();
            val service = RegisteredServiceTestUtils.getService("https://device.oauth.org");
            val deviceCode = defaultDeviceTokenFactory.createDeviceCode(service, List.of(), clientId);
            val userCode = defaultDeviceUserCodeFactory.createDeviceUserCode(deviceCode.getService());
            userCode.setUserCodeApproved(true);
            userCode.setAuthentication(RegisteredServiceTestUtils.getAuthentication());
            ticketRegistry.addTicket(userCode);
            deviceCode.setUserCode(userCode.getId());
            deviceCode.setResources(List.of("https://api.example.org/"));
            ticketRegistry.addTicket(deviceCode);

            val tokenRequestContext = AccessTokenRequestContext.builder()
                .responseType(OAuth20ResponseTypes.DEVICE_CODE)
                .deviceCode(deviceCode.getId())
                .service(service)
                .authentication(RegisteredServiceTestUtils.getAuthentication())
                .registeredService(getRegisteredService(clientId, "secret"))
                .build();

            val issued = new AtomicInteger();
            val issuedResult = new AtomicReference<OAuth20TokenGeneratedResult>();
            val rejected = new AtomicInteger();
            val requests = 8;
            val start = new CountDownLatch(1);
            try (val executor = Executors.newVirtualThreadPerTaskExecutor()) {
                val results = IntStream.range(0, requests).mapToObj(i -> executor.submit(Unchecked.callable(() -> {
                    start.await();
                    try {
                        issuedResult.set(oauthTokenGenerator.generate(tokenRequestContext));
                        issued.incrementAndGet();
                    } catch (final InvalidOAuth20DeviceTokenException e) {
                        rejected.incrementAndGet();
                    }
                    return null;
                }))).collect(Collectors.toCollection(() -> new ArrayList<Future<?>>()));
                start.countDown();
                for (final Future<?> result : results) {
                    result.get();
                }
            }
            assertEquals(1, issued.get());
            assertEquals(requests - 1, rejected.get());
            assertNull(ticketRegistry.getTicket(deviceCode.getId()));
            assertEquals(Set.of("https://api.example.org/"),
                ((OAuth20Token) issuedResult.get().getAccessToken().orElseThrow()).getResources());
        }

        @Test
        void verifyRotatedRefreshTokenRedeemedOnceUnderConcurrency() throws Throwable {
            val registeredService = getRegisteredService(SERVICE_URL, UUID.randomUUID().toString(), "secret");
            registeredService.setGenerateRefreshToken(true);
            registeredService.setRenewRefreshToken(true);
            servicesManager.save(registeredService);
            val refreshToken = addRefreshToken(createPrincipal(), registeredService);

            val tokenRequestContext = AccessTokenRequestContext.builder()
                .clientId(registeredService.getClientId())
                .service(refreshToken.getService())
                .authentication(refreshToken.getAuthentication())
                .registeredService(registeredService)
                .grantType(OAuth20GrantTypes.REFRESH_TOKEN)
                .generateRefreshToken(true)
                .expireOldRefreshToken(true)
                .token(refreshToken)
                .build();

            val issued = new CopyOnWriteArrayList<String>();
            val rejected = new AtomicInteger();
            val requests = 8;
            val start = new CountDownLatch(1);
            try (val executor = Executors.newVirtualThreadPerTaskExecutor()) {
                val results = IntStream.range(0, requests).mapToObj(i -> executor.submit(Unchecked.callable(() -> {
                    start.await();
                    try {
                        val result = oauthTokenGenerator.generate(tokenRequestContext);
                        issued.add(result.getRefreshToken().orElseThrow().getId());
                    } catch (final InvalidTicketException e) {
                        rejected.incrementAndGet();
                    }
                    return null;
                }))).collect(Collectors.toCollection(() -> new ArrayList<Future<?>>()));
                start.countDown();
                for (final Future<?> result : results) {
                    result.get();
                }
            }
            assertEquals(1, issued.size());
            assertEquals(requests - 1, rejected.get());
            assertNull(ticketRegistry.getTicket(refreshToken.getId()));
            assertNotNull(ticketRegistry.getTicket(issued.getFirst(), OAuth20RefreshToken.class));
        }

        @Test
        void verifyStatelessTicketGrantingTicketIsNotUpdated() throws Throwable {
            val registeredService = getRegisteredService(SERVICE_URL, UUID.randomUUID().toString(), "secret");
            servicesManager.save(registeredService);
            val authentication = RegisteredServiceTestUtils.getAuthentication(UUID.randomUUID().toString());
            val service = RegisteredServiceTestUtils.getService(SERVICE_URL);
            val mockRequest = new MockHttpServletRequest(HttpMethod.POST.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            val ticketGrantingTicket = new TicketGrantingTicketImpl(UUID.randomUUID().toString(), authentication,
                new TimeoutExpirationPolicy(5));
            ticketGrantingTicket.markTicketStateless();
            val lastUsedTime = ticketGrantingTicket.getLastTimeUsed();
            val tokenRequestContext = buildAccessTokenRequestContext(registeredService, authentication,
                OAuth20GrantTypes.CLIENT_CREDENTIALS, service, ticketGrantingTicket, mockRequest);

            val result = oauthTokenGenerator.generate(tokenRequestContext);
            assertTrue(result.getAccessToken().isPresent());
            assertEquals(lastUsedTime, ticketGrantingTicket.getLastTimeUsed());
            assertEquals(0, ticketGrantingTicket.getCountOfUses());
        }

        @Test
        void verifyTicketGrantingTicketExpired() throws Throwable {
            val registeredService = getRegisteredService(SERVICE_URL, UUID.randomUUID().toString(), "secret");
            servicesManager.save(registeredService);
            val authentication = RegisteredServiceTestUtils.getAuthentication(UUID.randomUUID().toString());
            val service = RegisteredServiceTestUtils.getService(SERVICE_URL);
            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);
            val ticketGrantingTicket = new TicketGrantingTicketImpl(UUID.randomUUID().toString(), authentication, AlwaysExpiresExpirationPolicy.INSTANCE);
            val tokenRequestContext = buildAccessTokenRequestContext(registeredService, authentication,
                OAuth20GrantTypes.AUTHORIZATION_CODE, service, ticketGrantingTicket, mockRequest).withGenerateRefreshToken(true);
            val result = oauthTokenGenerator.generate(tokenRequestContext);
            val accessToken = result.getAccessToken().map(OAuth20AccessToken.class::cast).orElseThrow();
            val refreshToken = result.getRefreshToken().map(OAuth20RefreshToken.class::cast).orElseThrow();
            assertNull(accessToken.getTicketGrantingTicket());
            assertNull(refreshToken.getTicketGrantingTicket());
        }

        @Test
        void verifyAccessTokenIsRefreshed() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret", new LinkedHashSet<>());
            registeredService.setJwtAccessToken(true);
            servicesManager.save(registeredService);
            val authentication = RegisteredServiceTestUtils.getAuthentication("casuser");

            var mv = generateAccessTokenResponseAndGetModelAndView(registeredService, authentication, OAuth20GrantTypes.AUTHORIZATION_CODE);
            assertTrue(mv.getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));
            val at = mv.getModel().get(OAuth20Constants.ACCESS_TOKEN).toString();
            val decoded = oauthAccessTokenJwtCipherExecutor.decode(at).toString();
            assertNotNull(decoded);
            val jwt = JwtClaims.parse(decoded);
            assertNotNull(jwt);
            assertNotNull(jwt.getIssuedAt());
            assertNotEquals(authentication.getAuthenticationDate().toInstant().toEpochMilli(), jwt.getIssuedAt().getValueInMillis());
            assertNotNull(jwt.getExpirationTime());
            await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
                val refreshed = generateAccessTokenResponseAndGetModelAndView(registeredService, authentication, OAuth20GrantTypes.REFRESH_TOKEN);
                assertTrue(refreshed.getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));
                val refreshedAt = refreshed.getModel().get(OAuth20Constants.ACCESS_TOKEN).toString();
                val refreshedDecoded = oauthAccessTokenJwtCipherExecutor.decode(refreshedAt).toString();
                assertNotNull(refreshedDecoded);
                val refreshedJwt = JwtClaims.parse(refreshedDecoded);
                assertNotNull(refreshedJwt);
                assertNotNull(refreshedJwt.getIssuedAt());
                assertNotEquals(authentication.getAuthenticationDate().toInstant().toEpochMilli(), refreshedJwt.getIssuedAt().getValueInMillis());
                assertNotNull(refreshedJwt.getExpirationTime());
                assertNotEquals(jwt.getExpirationTime().getValue(), refreshedJwt.getExpirationTime().getValue());
            });
        }

        @Test
        void verifyRefreshTokenIsRefreshedWithAllScopes() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret", new LinkedHashSet<>());
            registeredService.setGenerateRefreshToken(true);
            registeredService.setRenewRefreshToken(true);
            registeredService.setScopes(Set.of("openid", "email", "profile"));
            servicesManager.save(registeredService);
            val service = RegisteredServiceTestUtils.getService(SERVICE_URL);

            val authentication = RegisteredServiceTestUtils.getAuthentication("casuser");
            val refreshToken = OAuth20TestUtils.getRefreshToken(registeredService.getServiceId(), registeredService.getClientId());
            when(refreshToken.getScopes()).thenReturn(Set.of("email", "openid"));
            when(refreshToken.getResources()).thenReturn(Set.of("https://api.example.org/", "https://other.example.org/"));
            val authorizationDetails = List.of(new LinkedHashMap<String, Object>(Map.of("type", "openid_credential",
                "credential_configuration_id", "UniversityDegreeCredential")));
            doReturn(authorizationDetails).when(refreshToken).getAuthorizationDetails();
            ticketRegistry.addTicket(refreshToken);

            val context = AccessTokenRequestContext.builder()
                .authentication(authentication)
                .service(service)
                .scopes(Set.of("email"))
                .resources(Set.of("https://api.example.org/"))
                .token(refreshToken)
                .grantType(OAuth20GrantTypes.REFRESH_TOKEN)
                .generateRefreshToken(true)
                .registeredService(registeredService)
                .ticketGrantingTicket(refreshToken.getTicketGrantingTicket())
                .build();
            val response = oauthTokenGenerator.generate(context);
            assertTrue(response.getRefreshToken().isPresent());
            val ticket = response.getRefreshToken().get();
            assertInstanceOf(OAuth20RefreshToken.class, ticket);
            assertEquals(Set.of("openid", "email"), ((OAuth20Token) ticket).getScopes());
            assertTrue(response.getAccessToken().isPresent());
            val ticket2 = response.getAccessToken().get();
            assertInstanceOf(OAuth20AccessToken.class, ticket2);
            assertEquals(Set.of("email"), ((OAuth20Token) ticket2).getScopes());
            assertEquals(Set.of("https://api.example.org/", "https://other.example.org/"), ((OAuth20Token) ticket).getResources());
            assertEquals(Set.of("https://api.example.org/"), ((OAuth20Token) ticket2).getResources());
            assertEquals(authorizationDetails, ((OAuth20RefreshToken) ticket).getAuthorizationDetails());
            assertEquals(authorizationDetails, ((OAuth20AccessToken) ticket2).getAuthorizationDetails());
        }

        @Test
        void verifyCustomizedRefreshTokenWithNullAuthentication() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret", new LinkedHashSet<>());
            servicesManager.save(registeredService);
            val service = RegisteredServiceTestUtils.getService(SERVICE_URL);

            val mockRequest = new MockHttpServletRequest(HttpMethod.GET.name(), CONTEXT + OAuth20Constants.ACCESS_TOKEN_URL);

            val holder = AccessTokenRequestContext.builder()
                .clientId(registeredService.getClientId())
                .service(service)
                .authentication(null)
                .registeredService(registeredService)
                .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
                .responseType(OAuth20ResponseTypes.CODE)
                .ticketGrantingTicket(new MockTicketGrantingTicket("casuser"))
                .claims(oauthRequestParameterResolver.resolveRequestClaims(mockRequest))
                .build();

            val generatedToken = ((OAuth20DefaultTokenGenerator) oauthTokenGenerator).generateAccessTokenOAuthGrantTypes(holder);
            assertNotNull(generatedToken);
        }
    }

    @Nested
    @TestPropertySource(properties = {
        "cas.authn.oauth.access-token.crypto.alg=" + ContentEncryptionAlgorithmIdentifiers.AES_128_CBC_HMAC_SHA_256,
        "cas.authn.oauth.access-token.crypto.encryption.key=AZ5y4I9qzKPYUVNL2Td4RMbpg6Z-ldui8VEFg8hsj1M",
        "cas.authn.oauth.access-token.crypto.signing.key=cAPyoHMrOMWrwydOXzBA-ufZQM-TilnLjbRgMQWlUlwFmy07bOtAgCIdNBma3c5P4ae_JV6n1OpOAYqSh2NkmQ",
        "cas.authn.oauth.access-token.crypto.enabled=true",
        "cas.authn.oauth.access-token.max-time-to-live-in-seconds=0"
    })
    class NoAccessTokenTests extends AbstractOAuth20Tests {
        @Test
        void verifyOperation() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret", new LinkedHashSet<>());
            registeredService.setJwtAccessToken(true);
            servicesManager.save(registeredService);
            val authentication = RegisteredServiceTestUtils.getAuthentication("casuser");
            val mv = generateAccessTokenResponseAndGetModelAndView(registeredService, authentication, OAuth20GrantTypes.AUTHORIZATION_CODE);
            assertFalse(mv.getModel().containsKey(OAuth20Constants.ACCESS_TOKEN));
            assertTrue(mv.getModel().containsKey(OAuth20Constants.REFRESH_TOKEN));
        }
    }

    @Nested
    @TestPropertySource(properties = {
        "cas.authn.oauth.access-token.crypto.alg=" + ContentEncryptionAlgorithmIdentifiers.AES_128_CBC_HMAC_SHA_256,
        "cas.authn.oauth.access-token.crypto.encryption.key=AZ5y4I9qzKPYUVNL2Td4RMbpg6Z-ldui8VEFg8hsj1M",
        "cas.authn.oauth.access-token.crypto.signing.key=cAPyoHMrOMWrwydOXzBA-ufZQM-TilnLjbRgMQWlUlwFmy07bOtAgCIdNBma3c5P4ae_JV6n1OpOAYqSh2NkmQ",
        "cas.authn.oauth.access-token.crypto.enabled=true",
        "cas.authn.oauth.refresh-token.time-to-kill-in-seconds=0"
    })
    class NoRefreshTokenTests extends AbstractOAuth20Tests {
        @Test
        void verifyOperation() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret", new LinkedHashSet<>());
            registeredService.setJwtAccessToken(true);
            registeredService.setGenerateRefreshToken(true);
            servicesManager.save(registeredService);
            val authentication = RegisteredServiceTestUtils.getAuthentication("casuser");
            val mv = generateAccessTokenResponseAndGetModelAndView(registeredService, authentication, OAuth20GrantTypes.AUTHORIZATION_CODE);
            assertFalse(mv.getModel().containsKey(OAuth20Constants.REFRESH_TOKEN));
        }
    }

    @Nested
    @Import(ExchangedTokenCustomizerTestConfiguration.class)
    class ExchangedTokenCustomizerTests extends BaseTokenExchangeTests {
        @Test
        void verifyCustomizersRunForExchangedTokens() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret",
                Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
            servicesManager.save(registeredService);
            val subjectToken = getAccessToken(registeredService.getServiceId(), registeredService.getClientId());
            val exchangedToken = exchangeAccessToken(registeredService, subjectToken, new MockTicketGrantingTicket("casuser"));
            assertEquals(List.of(OAuth20GrantTypes.TOKEN_EXCHANGE.getType()), exchangedToken.getCredentialConfigurationIds());
        }
    }

    @Nested
    @TestPropertySource(properties = "cas.ticket.track-descendant-tickets=true")
    class TrackedSessionTests extends BaseTokenExchangeTests {
        @Test
        void verifyIdTokenExchangeIsNotCountedAgainstTheSession() throws Throwable {
            val registeredService = getRegisteredService(UUID.randomUUID().toString(), "secret",
                Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
            registeredService.setAccessTokenExpirationPolicy(
                new DefaultRegisteredServiceOAuthAccessTokenExpirationPolicy("PT60S", "PT60S", 1));
            servicesManager.save(registeredService);
            val ticketGrantingTicket = new MockTicketGrantingTicket("casuser");

            val issued = exchangeAccessToken(registeredService,
                getAccessToken(registeredService.getServiceId(), registeredService.getClientId()), ticketGrantingTicket);
            assertNotNull(ticketRegistry.getTicket(issued.getId()));
            assertEquals(1, ticketGrantingTicket.getDescendantTickets().size());

            val forIdToken = exchangeAccessToken(registeredService,
                getAccessToken(registeredService.getServiceId(), registeredService.getClientId()), ticketGrantingTicket,
                OAuth20TokenExchangeTypes.ID_TOKEN);
            assertEquals(OAuth20ResponseTypes.ID_TOKEN, forIdToken.getResponseType());
            assertSame(ticketGrantingTicket, forIdToken.getTicketGrantingTicket());
            assertNull(ticketRegistry.getTicket(forIdToken.getId()));
            assertEquals(1, ticketGrantingTicket.getDescendantTickets().size());
        }
    }

    @Nested
    @TestPropertySource(properties = "cas.authn.oauth.code.remove-related-access-tokens=true")
    class CodeReplayTests extends AbstractOAuth20Tests {
        @Test
        void verifyTokensRevokedWhenCodePresentedAgain() throws Throwable {
            val registeredService = getRegisteredService(SERVICE_URL, UUID.randomUUID().toString(), "secret");
            servicesManager.save(registeredService);
            val authentication = RegisteredServiceTestUtils.getAuthentication(UUID.randomUUID().toString());
            val ticketGrantingTicket = new TicketGrantingTicketImpl(UUID.randomUUID().toString(), authentication,
                new TimeoutExpirationPolicy(60));
            ticketRegistry.addTicket(ticketGrantingTicket);
            val code = addCode(authentication.getPrincipal(), registeredService);
            val tokenRequestContext = AccessTokenRequestContext.builder()
                .clientId(registeredService.getClientId())
                .service(RegisteredServiceTestUtils.getService(SERVICE_URL))
                .authentication(authentication)
                .registeredService(registeredService)
                .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
                .responseType(OAuth20ResponseTypes.CODE)
                .ticketGrantingTicket(ticketGrantingTicket)
                .generateRefreshToken(true)
                .token(code)
                .build();

            val result = oauthTokenGenerator.generate(tokenRequestContext);
            val accessToken = result.getAccessToken().orElseThrow();
            val refreshToken = result.getRefreshToken().orElseThrow();
            val recordId = OAuth20Utils.getRedeemedCodeTicketId(code.getId());
            assertNotNull(ticketRegistry.getTicket(accessToken.getId()));
            assertNotNull(ticketRegistry.getTicket(refreshToken.getId()));
            assertNotNull(ticketRegistry.getTicket(recordId));
            assertNull(ticketRegistry.getTicket(recordId, TransientSessionTicket.class).getService());

            assertThrows(InvalidTicketException.class, () -> oauthTokenGenerator.generate(tokenRequestContext));
            assertNull(ticketRegistry.getTicket(accessToken.getId()));
            assertNull(ticketRegistry.getTicket(refreshToken.getId()));
            assertNull(ticketRegistry.getTicket(recordId));
        }
    }
}
