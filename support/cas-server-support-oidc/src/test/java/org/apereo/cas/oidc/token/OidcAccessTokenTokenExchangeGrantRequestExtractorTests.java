package org.apereo.cas.oidc.token;

import module java.base;
import org.apereo.cas.authentication.Authentication;
import org.apereo.cas.oidc.AbstractOidcTests;
import org.apereo.cas.oidc.OidcConstants;
import org.apereo.cas.services.OidcRegisteredService;
import org.apereo.cas.services.RegisteredServiceTestUtils;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.profile.DefaultOAuth20UserProfile;
import org.apereo.cas.support.oauth.profile.OAuth20UserProfile;
import org.apereo.cas.support.oauth.services.DefaultRegisteredServiceOAuthTokenExchangePolicy;
import org.apereo.cas.support.oauth.validator.token.OAuth20InvalidRequestException;
import org.apereo.cas.support.oauth.validator.token.OAuth20TokenExchangeResolution;
import org.apereo.cas.support.oauth.web.response.accesstoken.ext.AccessTokenGrantRequestExtractor;
import org.apereo.cas.support.oauth.web.response.accesstoken.ext.AccessTokenRequestContext;
import org.apereo.cas.ticket.InvalidTicketException;
import org.apereo.cas.ticket.idtoken.IdTokenGenerationContext;
import org.apereo.cas.ticket.idtoken.OidcIdToken;
import org.apereo.cas.util.CollectionUtils;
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
 * This is {@link OidcAccessTokenTokenExchangeGrantRequestExtractorTests}.
 *
 * @author Misagh Moayyed
 * @since 7.3.0
 */
@Tag("OIDC")
class OidcAccessTokenTokenExchangeGrantRequestExtractorTests extends AbstractOidcTests {
    private static final String CLIENT_PROFILE_ATTRIBUTE = "clientProfileAttribute";

    @Autowired
    @Qualifier("accessTokenTokenExchangeGrantRequestExtractor")
    private AccessTokenGrantRequestExtractor extractor;

    @Test
    void verifyExtractionWithJwtType() throws Throwable {
        val registeredService = getOidcRegisteredService(UUID.randomUUID().toString()).setEncryptIdToken(true);
        registeredService.setSupportedGrantTypes(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE.getType()));
        servicesManager.save(registeredService);

        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();

        val userProfile = new DefaultOAuth20UserProfile(registeredService.getClientId());
        userProfile.addAttribute(OAuth20Constants.CLIENT_ID, registeredService.getClientId());
        userProfile.addAttributes((Map) RegisteredServiceTestUtils.getTestAttributes());
        userProfile.addAttribute(CLIENT_PROFILE_ATTRIBUTE, registeredService.getClientId());
        storeProfileIntoSession(request, userProfile);

        val accessToken = getAccessToken(registeredService.getClientId());
        when(accessToken.getScopes()).thenReturn(
            Set.of(OidcConstants.StandardScopes.DEVICE_SSO.getScope(),
                OidcConstants.StandardScopes.PROFILE.getScope(),
                OidcConstants.StandardScopes.OPENID.getScope()));
        ticketRegistry.addTicket(accessToken.getTicketGrantingTicket());
        ticketRegistry.addTicket(accessToken);

        val idTokenContext = IdTokenGenerationContext.builder()
            .accessToken(accessToken)
            .userProfile(userProfile)
            .responseType(OAuth20ResponseTypes.CODE)
            .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
            .registeredService(registeredService)
            .build();
        val idToken = oidcIdTokenGenerator.generate(idTokenContext);

        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, idToken.token());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ID_TOKEN.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        request.addParameter(OAuth20Constants.AUDIENCE, registeredService.getClientId());
        assertThrows(IllegalArgumentException.class, () -> extractor.extract(request, response));

        request.addParameter(OAuth20Constants.ACTOR_TOKEN, idToken.deviceSecret());
        request.addParameter(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.DEVICE_SECRET.getType());
        val tokenContext = extractor.extract(request, response);
        assertNotNull(tokenContext);
        assertEquals(accessToken.getTicketGrantingTicket().getId(), tokenContext.getTicketGrantingTicket().getId());
        verifyIdTokenUser(tokenContext.getAuthentication(), idToken);
        verifyClientProfile(tokenContext, registeredService);
        assertNull(tokenContext.getActorToken());
        assertEquals(Set.of(registeredService.getClientId()), tokenContext.getTokenExchangeTargets());
        assertFalse(tokenContext.isGenerateRefreshToken());

        registeredService.setGenerateRefreshToken(true);
        servicesManager.save(registeredService);
        request.setParameter(OAuth20Constants.AUDIENCE, oidcIssuerService.determineIssuer(Optional.empty()));
        val nativeSsoContext = extractor.extract(request, response);
        assertTrue(nativeSsoContext.getTokenExchangeTargets().isEmpty());
        assertTrue(nativeSsoContext.isGenerateRefreshToken());

        request.setParameter(OAuth20Constants.ACTOR_TOKEN, idToken.deviceSecret().toLowerCase(Locale.ROOT));
        assertThrows(IllegalArgumentException.class, () -> extractor.extract(request, response));

        request.setParameter(OAuth20Constants.ACTOR_TOKEN, idToken.deviceSecret());
        registeredService.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setAllowedActorTokenTypes(Set.of(OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType())));
        servicesManager.save(registeredService);
        assertThrows(OAuth20InvalidRequestException.class, () -> extractor.extract(request, response));

        registeredService.setTokenExchangePolicy(null);
        servicesManager.save(registeredService);
        val sessionReference = idToken.claims().getStringClaimValue(OidcConstants.CLAIM_SESSION_REF);
        OAuth20TokenExchangeResolution.of(request).resolve(OAuth20TokenExchangeResolution.SESSION, sessionReference,
            accessToken::getTicketGrantingTicket);
        ticketRegistry.deleteTicket(accessToken.getTicketGrantingTicket().getId());
        assertEquals(accessToken.getTicketGrantingTicket().getId(), extractor.extract(request, response).getTicketGrantingTicket().getId());
        assertThrows(InvalidTicketException.class, () -> extractor.extract(request, response));
    }

    @Test
    void verifyActorTokenAsIdToken() throws Throwable {
        val registeredService = getOidcRegisteredService(UUID.randomUUID().toString()).setEncryptIdToken(true);
        registeredService.setSupportedGrantTypes(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE.getType()));
        servicesManager.save(registeredService);

        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();

        val userProfile = new DefaultOAuth20UserProfile(registeredService.getClientId());
        userProfile.addAttribute(OAuth20Constants.CLIENT_ID, registeredService.getClientId());
        userProfile.addAttributes((Map) RegisteredServiceTestUtils.getTestAttributes());
        userProfile.addAttribute(CLIENT_PROFILE_ATTRIBUTE, registeredService.getClientId());
        storeProfileIntoSession(request, userProfile);

        val accessToken = getAccessToken(registeredService.getClientId());
        when(accessToken.getScopes()).thenReturn(
            Set.of(OidcConstants.StandardScopes.DEVICE_SSO.getScope(),
                OidcConstants.StandardScopes.PROFILE.getScope(),
                OidcConstants.StandardScopes.OPENID.getScope()));
        ticketRegistry.addTicket(accessToken.getTicketGrantingTicket());
        ticketRegistry.addTicket(accessToken);

        val idTokenContext = IdTokenGenerationContext.builder()
            .accessToken(accessToken)
            .userProfile(userProfile)
            .responseType(OAuth20ResponseTypes.CODE)
            .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
            .registeredService(registeredService)
            .build();
        val idToken = oidcIdTokenGenerator.generate(idTokenContext);

        request.addParameter(OAuth20Constants.SUBJECT_TOKEN, idToken.token());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ID_TOKEN.getType());

        request.addParameter(OAuth20Constants.ACTOR_TOKEN, idToken.token());
        request.addParameter(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.ID_TOKEN.getType());

        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        request.addParameter(OAuth20Constants.AUDIENCE, registeredService.getClientId());
        assertThrows(IllegalArgumentException.class, () -> extractor.extract(request, response));

        request.setParameter(OAuth20Constants.SUBJECT_TOKEN, accessToken.getId());
        request.setParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
        val tokenContext = extractor.extract(request, response);
        assertNotNull(tokenContext);
        assertNotNull(tokenContext.getActorToken());
        verifyIdTokenUser(tokenContext.getActorToken(), idToken);
        verifyClientProfile(tokenContext, registeredService);

        registeredService.setTokenExchangePolicy(new DefaultRegisteredServiceOAuthTokenExchangePolicy()
            .setRequiredActorTokenAttributes(Map.of(CLIENT_PROFILE_ATTRIBUTE, List.of(".+"))));
        servicesManager.save(registeredService);
        assertThrows(OAuth20InvalidRequestException.class, () -> extractor.extract(request, response));
    }

    private static void verifyIdTokenUser(final Authentication authentication, final OidcIdToken idToken) throws Throwable {
        assertEquals(idToken.claims().getSubject(), authentication.getPrincipal().getId());
        val attributes = authentication.getPrincipal().getAttributes();
        assertFalse(attributes.containsKey(CLIENT_PROFILE_ATTRIBUTE));
        assertFalse(attributes.containsKey(OAuth20Constants.CLIENT_ID));
        assertFalse(attributes.containsKey(OidcConstants.AUD));
        assertFalse(attributes.containsKey(OidcConstants.CLAIM_SESSION_ID));
        assertFalse(attributes.containsKey(OidcConstants.CLAIM_SESSION_REF));
        assertFalse(attributes.containsKey(OidcConstants.DS_HASH));
        assertEquals(Set.of(OAuth20UserProfile.COMMON_PROFILE_HANDLER_NAME), authentication.getSuccesses().keySet());
    }

    private static void verifyClientProfile(final AccessTokenRequestContext tokenContext, final OidcRegisteredService registeredService) {
        val profile = tokenContext.getUserProfile();
        assertEquals(registeredService.getClientId(), profile.getId());
        assertEquals(List.of(registeredService.getClientId()),
            CollectionUtils.toCollection(profile.getAttribute(OAuth20Constants.CLIENT_ID), ArrayList.class));
        assertTrue(profile.containsAttribute(CLIENT_PROFILE_ATTRIBUTE));
        assertFalse(profile.containsAttribute(OidcConstants.DS_HASH));
    }
}
