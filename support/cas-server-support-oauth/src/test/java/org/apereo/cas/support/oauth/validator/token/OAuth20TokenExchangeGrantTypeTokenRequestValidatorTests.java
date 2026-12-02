package org.apereo.cas.support.oauth.validator.token;

import module java.base;
import org.apereo.cas.AbstractOAuth20Tests;
import org.apereo.cas.services.DefaultRegisteredServiceProperty;
import org.apereo.cas.services.RegisteredServiceProperty.RegisteredServiceProperties;
import org.apereo.cas.services.RegisteredServiceTestUtils;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.profile.DefaultOAuth20UserProfile;
import org.apereo.cas.support.oauth.services.DefaultRegisteredServiceOAuthTokenExchangePolicy;
import org.apereo.cas.support.oauth.services.OAuthRegisteredService;
import org.apereo.cas.support.oauth.web.response.accesstoken.response.OAuth20JwtAccessTokenEncoder;
import org.apereo.cas.ticket.InvalidTicketException;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessToken;
import org.apereo.cas.util.EncodingUtils;
import org.apereo.cas.util.RandomUtils;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import lombok.val;
import org.apache.commons.lang3.tuple.Pair;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;

/**
 * This is {@link OAuth20TokenExchangeGrantTypeTokenRequestValidatorTests}.
 *
 * @author Misagh Moayyed
 * @since 7.1.0
 */
@Tag("OAuth")
class OAuth20TokenExchangeGrantTypeTokenRequestValidatorTests extends AbstractOAuth20Tests {
    @Autowired
    @Qualifier("oauthTokenExchangeGrantTypeTokenRequestValidator")
    private OAuth20TokenRequestValidator validator;


    private MockHttpServletRequest request;

    private MockHttpServletResponse response;

    @BeforeEach
    void setup() {
        request = new MockHttpServletRequest();
        request.addHeader(HttpHeaders.USER_AGENT, "Firefox");
        response = new MockHttpServletResponse();
        authenticateClient("casuser");
    }

    private void authenticateClient(final String clientId) {
        val profile = new DefaultOAuth20UserProfile(clientId);
        profile.addAttribute(OAuth20Constants.CLIENT_ID, clientId);
        storeProfileIntoSession(request, profile);
    }

    @Test
    void verifySupports() throws Throwable {
        val service = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE), UUID.randomUUID().toString(), UUID.randomUUID().toString());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, UUID.randomUUID().toString());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        request.addParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
        assertTrue(validator.supports(request, response));
        assertEquals(Ordered.LOWEST_PRECEDENCE, validator.getOrder());
    }

    @Test
    void verifyWithoutSubjectToken() {
        val service = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE), UUID.randomUUID().toString(), UUID.randomUUID().toString());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        request.addParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));
    }

    @Test
    void verifyJwtSignedByAnotherKey() throws Throwable {
        val service = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE), UUID.randomUUID().toString(), UUID.randomUUID().toString());
        val claims = new JWTClaimsSet.Builder()
            .subject(service.getClientId())
            .issuer(RegisteredServiceTestUtils.CONST_TEST_URL)
            .build();
        val jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(RandomUtils.randomAlphanumeric(256).getBytes(StandardCharsets.UTF_8)));
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, jwt.serialize());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        request.addParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        request.setParameter(OAuth20Constants.SUBJECT_TOKEN, new PlainJWT(claims).serialize());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        request.setParameter(OAuth20Constants.SUBJECT_TOKEN, configurationContext.getAccessTokenJwtBuilder().build(service, claims));
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));
    }

    @MethodSource("contextProvider")
    @ParameterizedTest
    void verifyServicePassingWithTicket(final OAuth20AccessToken subject, final OAuth20TokenExchangeTypes type,
                                        final OAuthRegisteredService registeredService,
                                        final boolean presentedAsJwt,
                                        final Boolean expectation)
            throws Throwable {
        servicesManager.save(registeredService);
        ticketRegistry.addTicket(subject);
        request.setParameter(OAuth20Constants.SUBJECT_TOKEN, presentedAsJwt
            ? OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, registeredService,
                subject, subject.getService(), true).encode(subject.getId())
            : subject.getId());
        request.addParameter(OAuth20Constants.AUDIENCE, registeredService.getClientId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, type.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        request.addParameter(OAuth20Constants.CLIENT_ID, registeredService.getClientId());
        authenticateClient(registeredService.getClientId());
        assertEquals(expectation, validator.validate(request, response));
    }

    @Test
    void verifyPolicyIsSelectedFromAuthenticatedRequester() throws Throwable {
        val subjectService = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE),
            UUID.randomUUID().toString(), UUID.randomUUID().toString());
        val requestingService = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE),
            UUID.randomUUID().toString(), UUID.randomUUID().toString());
        subjectService.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setAllowedTokenTypes(Set.of(OAuth20TokenExchangeTypes.JWT.getType())));
        requestingService.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setAllowedTokenTypes(Set.of(OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType()))
            .setAllowedSubjectClientIds(Set.of(subjectService.getClientId())));
        servicesManager.save(subjectService);
        servicesManager.save(requestingService);
        val subjectToken = getAccessToken(subjectService.getServiceId(), subjectService.getClientId());
        ticketRegistry.addTicket(subjectToken);

        authenticateClient(requestingService.getClientId());
        request.addParameter(OAuth20Constants.CLIENT_ID, requestingService.getClientId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        assertTrue(validator.validate(request, response));

        request.setParameter(OAuth20Constants.CLIENT_ID, subjectService.getClientId());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));
    }

    @Test
    void verifyPolicyRefusalsAndRequestedTokenTypes() throws Throwable {
        val service = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE),
            UUID.randomUUID().toString(), UUID.randomUUID().toString());
        service.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setAllowedResources(Set.of("https://api\\.example\\.org/.+"))
            .setAllowedTokenTypes(Set.of(OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())));
        servicesManager.save(service);
        val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
        ticketRegistry.addTicket(subjectToken);

        authenticateClient(service.getClientId());
        request.addParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        request.addParameter(OAuth20Constants.RESOURCE, "https://api.example.org/backend");
        assertTrue(validator.validate(request, response));

        request.setParameter(OAuth20Constants.RESOURCE, "https://other.example.org/backend");
        assertThrows(OAuth20InvalidTargetException.class, () -> validator.validate(request, response));

        request.setParameter(OAuth20Constants.RESOURCE, "https://api.example.org/backend");
        request.setParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        request.setParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, "urn:example:unknown");
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));
        request.setParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.DEVICE_SECRET.getType());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));
    }

    @Test
    void verifyTokensOfAnotherClientNeedPolicy() throws Throwable {
        val subjectService = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE),
            UUID.randomUUID().toString(), UUID.randomUUID().toString());
        val requestingService = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE),
            UUID.randomUUID().toString(), UUID.randomUUID().toString());
        val subjectToken = getAccessToken(subjectService.getServiceId(), subjectService.getClientId());
        ticketRegistry.addTicket(subjectToken);

        authenticateClient(requestingService.getClientId());
        request.addParameter(OAuth20Constants.CLIENT_ID, requestingService.getClientId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        requestingService.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setAllowedSubjectClientIds(Set.of("other-client")));
        servicesManager.save(requestingService);
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        requestingService.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setAllowedSubjectClientIds(Set.of(subjectService.getClientId())));
        servicesManager.save(requestingService);
        assertTrue(validator.validate(request, response));
    }

    @Test
    void verifyActorTokenRequiredByPolicy() throws Throwable {
        val service = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE),
            UUID.randomUUID().toString(), UUID.randomUUID().toString());
        service.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy().setRequireActorToken(true));
        servicesManager.save(service);
        val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
        ticketRegistry.addTicket(subjectToken);
        val actorToken = getAccessToken(service.getServiceId(), service.getClientId());
        ticketRegistry.addTicket(actorToken);

        authenticateClient(service.getClientId());
        request.addParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        request.addParameter(OAuth20Constants.ACTOR_TOKEN, UUID.randomUUID().toString());
        request.addParameter(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.DEVICE_SECRET.getType());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        request.setParameter(OAuth20Constants.ACTOR_TOKEN, actorToken.getId());
        request.setParameter(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        assertTrue(validator.validate(request, response));
    }

    @Test
    void verifyRefreshTokenSubjectNeedsPolicyAndOwnClient() throws Throwable {
        val service = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE),
            UUID.randomUUID().toString(), UUID.randomUUID().toString());
        val otherService = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE),
            UUID.randomUUID().toString(), UUID.randomUUID().toString());
        val refreshToken = addRefreshToken(RegisteredServiceTestUtils.getPrincipal(), service);
        val otherRefreshToken = addRefreshToken(RegisteredServiceTestUtils.getPrincipal(), otherService);

        authenticateClient(service.getClientId());
        request.addParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, refreshToken.getId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.REFRESH_TOKEN.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        service.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setAllowRefreshTokenSubject(true)
            .setAllowedSubjectClientIds(Set.of(otherService.getClientId())));
        servicesManager.save(service);
        assertTrue(validator.validate(request, response));

        request.setParameter(OAuth20Constants.SUBJECT_TOKEN, otherRefreshToken.getId());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        request.setParameter(OAuth20Constants.SUBJECT_TOKEN, UUID.randomUUID().toString());
        assertThrows(InvalidTicketException.class, () -> validator.validate(request, response));
    }

    @Test
    void verifyRefreshTokenIssuedOnlyToApplicationsGivenRefreshTokens() throws Throwable {
        val service = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE),
            UUID.randomUUID().toString(), UUID.randomUUID().toString());
        val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
        ticketRegistry.addTicket(subjectToken);

        authenticateClient(service.getClientId());
        request.addParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        request.addParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.REFRESH_TOKEN.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        service.setGenerateRefreshToken(true);
        servicesManager.save(service);
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        service.setSupportedGrantTypes(new HashSet<>(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE.getType(),
            OAuth20GrantTypes.REFRESH_TOKEN.getType())));
        servicesManager.save(service);
        assertTrue(validator.validate(request, response));
    }

    @Test
    void verifyActorTokensOfAnotherClientNeedPolicy() throws Throwable {
        val service = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE),
            UUID.randomUUID().toString(), UUID.randomUUID().toString());
        val actorService = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE),
            UUID.randomUUID().toString(), UUID.randomUUID().toString());
        val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
        ticketRegistry.addTicket(subjectToken);
        val actorToken = getAccessToken(actorService.getServiceId(), actorService.getClientId());
        ticketRegistry.addTicket(actorToken);
        val ownActorToken = getAccessToken(service.getServiceId(), service.getClientId());
        ticketRegistry.addTicket(ownActorToken);

        authenticateClient(service.getClientId());
        request.addParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        request.addParameter(OAuth20Constants.ACTOR_TOKEN, ownActorToken.getId());
        request.addParameter(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        assertTrue(validator.validate(request, response));
        val resolution = OAuth20TokenExchangeResolution.of(request);
        for (val resolved : List.of(Pair.of(OAuth20TokenExchangeResolution.ACCESS_TOKEN, subjectToken.getId()),
            Pair.of(OAuth20TokenExchangeResolution.ACCESS_TOKEN, ownActorToken.getId()),
            Pair.of(OAuth20TokenExchangeResolution.REGISTERED_SERVICE, service.getClientId()))) {
            assertNotNull(resolution.resolve(resolved.getKey(), resolved.getValue(), () -> {
                throw new IllegalStateException("Not resolved by the validator: " + resolved);
            }));
        }

        request.setParameter(OAuth20Constants.ACTOR_TOKEN, actorToken.getId());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        service.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setAllowedSubjectClientIds(Set.of(actorService.getClientId()))
            .setAllowedActorClientIds(Set.of("other-client")));
        servicesManager.save(service);
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        service.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setAllowedActorClientIds(Set.of(actorService.getClientId())));
        servicesManager.save(service);
        assertTrue(validator.validate(request, response));

        request.setParameter(OAuth20Constants.ACTOR_TOKEN, UUID.randomUUID().toString());
        assertThrows(InvalidTicketException.class, () -> validator.validate(request, response));
    }

    @Test
    void verifyAudienceMustBeRegisteredWithoutPolicy() throws Throwable {
        val service = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE),
            UUID.randomUUID().toString(), UUID.randomUUID().toString());
        val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
        ticketRegistry.addTicket(subjectToken);

        authenticateClient(service.getClientId());
        request.addParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        request.addParameter(OAuth20Constants.AUDIENCE, "https://unknown.example.org");
        assertThrows(OAuth20InvalidTargetException.class, () -> validator.validate(request, response));

        request.setParameter(OAuth20Constants.AUDIENCE, service.getClientId());
        assertTrue(validator.validate(request, response));

        service.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setAllowedAudience(Set.of("https://unknown\\.example\\.org")));
        servicesManager.save(service);
        request.setParameter(OAuth20Constants.AUDIENCE, "https://unknown.example.org");
        assertTrue(validator.validate(request, response));
    }

    @Test
    void verifyServiceAllowedResources() throws Throwable {
        val requestingService = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE),
            UUID.randomUUID().toString(), UUID.randomUUID().toString());
        requestingService.setAllowedResources(Set.of("https://api\\.example\\.org/.+"));
        servicesManager.save(requestingService);
        val subjectToken = getAccessToken(requestingService.getServiceId(), requestingService.getClientId());
        ticketRegistry.addTicket(subjectToken);

        authenticateClient(requestingService.getClientId());
        request.addParameter(OAuth20Constants.CLIENT_ID, requestingService.getClientId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        request.addParameter(OAuth20Constants.RESOURCE, "https://api.example.org/backend");
        assertTrue(validator.validate(request, response));

        request.setParameter(OAuth20Constants.RESOURCE, "https://other.example.org/backend");
        assertThrows(OAuth20InvalidTargetException.class, () -> validator.validate(request, response));

        request.setParameter(OAuth20Constants.RESOURCE, "https://cas.example.org/cas/mcp");
        assertTrue(validator.validate(request, response));
    }

    private static OAuthRegisteredService getRegisteredServiceWithJwtSigningKey(final OAuth20AccessToken accessToken) {
        val registeredService = getRegisteredService(accessToken.getService().getId(),
            accessToken.getClientId(), UUID.randomUUID().toString(), Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
        registeredService.getProperties().put(RegisteredServiceProperties.ACCESS_TOKEN_AS_JWT_SIGNING_KEY.getPropertyName(),
            new DefaultRegisteredServiceProperty(EncodingUtils.generateJsonWebKey(512)));
        return registeredService;
    }

    static Stream<Arguments> contextProvider() {
        val jwtAccessToken = getAccessToken(UUID.randomUUID().toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString());
        val jwtAsAccessToken = getAccessToken(UUID.randomUUID().toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString());

        val accessToken = getAccessToken(UUID.randomUUID().toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString());
        val accessTokenRegisteredService = getRegisteredService(accessToken.getService().getId(),
            accessToken.getClientId(), UUID.randomUUID().toString(), Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
        
        val accessTokenBadGrant = getAccessToken(UUID.randomUUID().toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString());
        val accessTokenBadGrantService = getRegisteredService(accessTokenBadGrant.getService().getId(),
            accessTokenBadGrant.getClientId(), UUID.randomUUID().toString(), Set.of());

        return Stream.of(
            Arguments.of(accessToken, OAuth20TokenExchangeTypes.ACCESS_TOKEN, accessTokenRegisteredService, false, true),
            Arguments.of(accessTokenBadGrant, OAuth20TokenExchangeTypes.ACCESS_TOKEN, accessTokenBadGrantService, false, false),
            Arguments.of(jwtAccessToken, OAuth20TokenExchangeTypes.JWT, getRegisteredServiceWithJwtSigningKey(jwtAccessToken), true, true),
            Arguments.of(jwtAsAccessToken, OAuth20TokenExchangeTypes.ACCESS_TOKEN, getRegisteredServiceWithJwtSigningKey(jwtAsAccessToken), true, true)
        );
    }
}
