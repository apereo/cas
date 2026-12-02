package org.apereo.cas.support.oauth.web.response.accesstoken.ext;

import module java.base;
import org.apereo.cas.AbstractOAuth20Tests;
import org.apereo.cas.services.RegisteredServiceTestUtils;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.profile.DefaultOAuth20UserProfile;
import org.apereo.cas.support.oauth.validator.token.OAuth20InvalidRequestException;
import org.apereo.cas.support.oauth.validator.token.OAuth20TokenExchangeResolution;
import org.apereo.cas.support.oauth.web.response.accesstoken.response.OAuth20JwtAccessTokenEncoder;
import org.apereo.cas.ticket.InvalidTicketException;
import org.apereo.cas.ticket.OAuth20Token;
import org.apereo.cas.ticket.OAuth20UnauthorizedScopeRequestException;
import org.apereo.cas.token.JwtBuilder;
import org.apereo.cas.util.RandomUtils;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.PlainJWT;
import com.nimbusds.jwt.SignedJWT;
import lombok.val;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * This is {@link AccessTokenTokenExchangeGrantRequestExtractorTests}.
 *
 * @author Misagh Moayyed
 * @since 7.1.0
 */
@Tag("OAuth")
class AccessTokenTokenExchangeGrantRequestExtractorTests extends AbstractOAuth20Tests {
    @Autowired
    @Qualifier("accessTokenTokenExchangeGrantRequestExtractor")
    private AccessTokenGrantRequestExtractor extractor;

    @Test
    void verifyExtractionWithJwtType() throws Throwable {
        val registeredService = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
        val request = new MockHttpServletRequest();

        val payload = JwtBuilder.JwtRequest
            .builder()
            .registeredService(Optional.of(registeredService))
            .serviceAudience(Set.of(UUID.randomUUID().toString()))
            .issuer(registeredService.getClientId())
            .jwtId(UUID.randomUUID().toString())
            .subject(UUID.randomUUID().toString())
            .issueDate(new Date())
            .build();

        val jwtString = accessTokenJwtBuilder.build(payload);

        val subjectToken = getAccessToken(registeredService.getServiceId(), registeredService.getClientId());
        when(subjectToken.getScopes()).thenReturn(Set.of("read"));
        ticketRegistry.addTicket(subjectToken);

        val actorToken = getAccessToken(RegisteredServiceTestUtils.getAuthentication("adminuser"),
            registeredService.getServiceId(), registeredService.getClientId());
        ticketRegistry.addTicket(actorToken);

        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());

        request.addParameter(OAuth20Constants.ACTOR_TOKEN, jwtString);
        request.addParameter(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType());

        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        request.addParameter(OAuth20Constants.AUDIENCE, registeredService.getClientId());

        val response = new MockHttpServletResponse();

        val userProfile = new DefaultOAuth20UserProfile(registeredService.getClientId());
        userProfile.addAttribute(OAuth20Constants.CLIENT_ID, registeredService.getClientId());
        userProfile.addAttributes((Map) RegisteredServiceTestUtils.getTestAttributes());
        storeProfileIntoSession(request, userProfile);
        assertThrows(OAuth20InvalidRequestException.class, () -> extractor.extract(request, response));

        request.setParameter(OAuth20Constants.ACTOR_TOKEN, OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext,
            registeredService, actorToken, actorToken.getService(), true).encode(actorToken.getId()));
        val tokenContext = extractor.extract(request, response);
        assertNotNull(tokenContext);
        assertEquals("adminuser", tokenContext.getActorToken().getPrincipal().getId());
        assertSame(subjectToken.getTicketGrantingTicket(), tokenContext.getTicketGrantingTicket());
    }

    @Test
    void verifyExtractionWithAccessTokenType() throws Throwable {
        val service = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
        val request = new MockHttpServletRequest();

        val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
        when(subjectToken.getScopes()).thenReturn(Set.of("read"));
        ticketRegistry.addTicket(subjectToken);

        val actorToken = getAccessToken(randomServiceUrl(), UUID.randomUUID().toString());
        ticketRegistry.addTicket(actorToken);

        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());

        request.addParameter(OAuth20Constants.ACTOR_TOKEN, actorToken.getId());
        request.addParameter(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());

        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        request.addParameter(OAuth20Constants.AUDIENCE, service.getClientId());

        val response = new MockHttpServletResponse();
        val userProfile = new DefaultOAuth20UserProfile(service.getClientId());
        userProfile.addAttribute(OAuth20Constants.CLIENT_ID, service.getClientId());
        storeProfileIntoSession(request, userProfile);
        assertEquals(OAuth20ResponseTypes.NONE, extractor.getResponseType());
        assertTrue(extractor.supports(request));
        val tokenContext = extractor.extract(request, response);
        assertNotNull(tokenContext);
        assertNotNull(tokenContext.getSubjectToken());
        assertEquals(Set.of(service.getClientId()), tokenContext.getTokenExchangeTargets());
        assertNull(tokenContext.getTokenExchangeResource());
        assertEquals(OAuth20TokenExchangeTypes.ACCESS_TOKEN, tokenContext.getSubjectTokenType());
        assertEquals(OAuth20TokenExchangeTypes.ACCESS_TOKEN, tokenContext.getRequestedTokenType());
        assertNotNull(tokenContext.getActorToken());
        assertSame(subjectToken.getTicketGrantingTicket(), tokenContext.getTicketGrantingTicket());
        assertSame(subjectToken.getService(), tokenContext.getService());

        request.addParameter(OAuth20Constants.AUDIENCE, "urn:example:backend");
        request.addParameter(OAuth20Constants.RESOURCE, "https://api.example.org/one");
        request.addParameter(OAuth20Constants.RESOURCE, "https://api.example.org/two");
        val targetsContext = extractor.extract(request, response);
        assertEquals(List.of(service.getClientId(), "urn:example:backend", "https://api.example.org/one", "https://api.example.org/two"),
            List.copyOf(targetsContext.getTokenExchangeTargets()));
        assertEquals("https://api.example.org/one", targetsContext.getTokenExchangeResource().getId());

        OAuth20TokenExchangeResolution.of(request).accessToken(ticketRegistry, accessTokenJwtBuilder, subjectToken.getId());
        ticketRegistry.deleteTicket(subjectToken.getId());
        assertNotNull(extractor.extract(request, response).getSubjectToken());
        assertThrows(InvalidTicketException.class, () -> extractor.extract(request, response));
    }

    @Test
    void verifyExchangeOfAnotherClientTokenIsIssuedForTheRequester() throws Throwable {
        val subjectService = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
        val requester = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
        val subjectToken = getAccessToken(subjectService.getServiceId(), subjectService.getClientId());
        ticketRegistry.addTicket(subjectToken);

        val request = new MockHttpServletRequest();
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        val userProfile = new DefaultOAuth20UserProfile(requester.getClientId());
        userProfile.addAttribute(OAuth20Constants.CLIENT_ID, requester.getClientId());
        storeProfileIntoSession(request, userProfile);

        val tokenContext = extractor.extract(request, new MockHttpServletResponse());
        assertEquals(requester.getClientId(), tokenContext.getRegisteredService().getClientId());
        assertEquals(List.of(requester.getClientId()), tokenContext.getService().getAttributes().get(OAuth20Constants.CLIENT_ID));
        assertNotEquals(subjectToken.getService().getId(), tokenContext.getService().getId());
    }

    @Test
    void verifyRefreshTokenAsSubjectToken() throws Throwable {
        val service = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
        val refreshToken = addRefreshToken(RegisteredServiceTestUtils.getPrincipal("casuser"), service);

        val request = new MockHttpServletRequest();
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, refreshToken.getId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.REFRESH_TOKEN.getType());
        request.addParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.REFRESH_TOKEN.getType());
        request.addParameter(OAuth20Constants.RESOURCE, "https://api.example.org/");
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        val userProfile = new DefaultOAuth20UserProfile(service.getClientId());
        userProfile.addAttribute(OAuth20Constants.CLIENT_ID, service.getClientId());
        storeProfileIntoSession(request, userProfile);

        val tokenContext = extractor.extract(request, new MockHttpServletResponse());
        assertEquals(refreshToken.getId(), ((OAuth20Token) tokenContext.getSubjectToken()).getId());
        assertEquals(OAuth20TokenExchangeTypes.REFRESH_TOKEN, tokenContext.getSubjectTokenType());
        assertEquals(OAuth20TokenExchangeTypes.REFRESH_TOKEN, tokenContext.getRequestedTokenType());
        assertEquals(Set.of("https://api.example.org/"), tokenContext.getResources());
        assertEquals(refreshToken.getTicketGrantingTicket().getId(), tokenContext.getTicketGrantingTicket().getId());

        ticketRegistry.deleteTicket(refreshToken.getId());
        assertThrows(InvalidTicketException.class, () -> extractor.extract(request, new MockHttpServletResponse()));
    }

    @Test
    void verifyJwtSignedByAnotherKey() throws Throwable {
        val service = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
        val claims = new JWTClaimsSet.Builder()
            .subject(UUID.randomUUID().toString())
            .issuer(service.getClientId())
            .build();
        val jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(RandomUtils.randomAlphanumeric(256).getBytes(StandardCharsets.UTF_8)));
        val userProfile = new DefaultOAuth20UserProfile(service.getClientId());
        userProfile.addAttribute(OAuth20Constants.CLIENT_ID, service.getClientId());

        val subjectRequest = new MockHttpServletRequest();
        subjectRequest.addParameter(OAuth20Constants.SUBJECT_TOKEN, jwt.serialize());
        subjectRequest.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType());
        subjectRequest.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        storeProfileIntoSession(subjectRequest, userProfile);
        assertThrows(IllegalArgumentException.class, () -> extractor.extract(subjectRequest, new MockHttpServletResponse()));

        val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
        when(subjectToken.getScopes()).thenReturn(Set.of("read"));
        ticketRegistry.addTicket(subjectToken);
        val actorRequest = new MockHttpServletRequest();
        actorRequest.addParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
        actorRequest.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        actorRequest.addParameter(OAuth20Constants.ACTOR_TOKEN, jwt.serialize());
        actorRequest.addParameter(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.JWT.getType());
        actorRequest.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        storeProfileIntoSession(actorRequest, userProfile);
        assertThrows(IllegalArgumentException.class, () -> extractor.extract(actorRequest, new MockHttpServletResponse()));

        val unsigned = new PlainJWT(claims).serialize();
        subjectRequest.setParameter(OAuth20Constants.SUBJECT_TOKEN, unsigned);
        assertThrows(IllegalArgumentException.class, () -> extractor.extract(subjectRequest, new MockHttpServletResponse()));
        actorRequest.setParameter(OAuth20Constants.ACTOR_TOKEN, unsigned);
        assertThrows(IllegalArgumentException.class, () -> extractor.extract(actorRequest, new MockHttpServletResponse()));
    }

    @Test
    void verifyRequestedScopesCannotExceedSubjectToken() throws Throwable {
        val service = addRegisteredService(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE));
        service.setScopes(Set.of("read", "write"));
        servicesManager.save(service);

        val subjectToken = getAccessToken(service.getServiceId(), service.getClientId());
        when(subjectToken.getScopes()).thenReturn(Set.of("read"));
        ticketRegistry.addTicket(subjectToken);

        val request = new MockHttpServletRequest();
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        request.addParameter(OAuth20Constants.SCOPE, "write");
        val response = new MockHttpServletResponse();

        val userProfile = new DefaultOAuth20UserProfile(service.getClientId());
        userProfile.addAttribute(OAuth20Constants.CLIENT_ID, service.getClientId());
        storeProfileIntoSession(request, userProfile);

        assertThrows(OAuth20UnauthorizedScopeRequestException.class, () -> extractor.extract(request, response));
    }
}
