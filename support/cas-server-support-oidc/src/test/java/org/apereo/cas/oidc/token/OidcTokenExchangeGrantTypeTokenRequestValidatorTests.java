package org.apereo.cas.oidc.token;

import module java.base;
import org.apereo.cas.oidc.AbstractOidcTests;
import org.apereo.cas.oidc.OidcConstants;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.profile.DefaultOAuth20UserProfile;
import org.apereo.cas.support.oauth.validator.token.OAuth20InteractionRequiredException;
import org.apereo.cas.support.oauth.validator.token.OAuth20InvalidTargetException;
import org.apereo.cas.support.oauth.validator.token.OAuth20TokenRequestValidator;
import org.apereo.cas.ticket.idtoken.IdTokenGenerationContext;
import lombok.val;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * This is {@link OidcTokenExchangeGrantTypeTokenRequestValidatorTests}.
 *
 * @author Misagh Moayyed
 * @since 7.3.0
 */
@Tag("OIDC")
class OidcTokenExchangeGrantTypeTokenRequestValidatorTests extends AbstractOidcTests {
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
        val profile = new DefaultOAuth20UserProfile("casuser");
        storeProfileIntoSession(request, profile);
    }

    @Test
    void verifyIdTokenIsIssuedOnlyToOidcApplications() throws Throwable {
        val oidcService = getOidcRegisteredService(UUID.randomUUID().toString());
        oidcService.setSupportedGrantTypes(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE.getType()));
        val oauthService = getOAuthRegisteredService(UUID.randomUUID().toString(), "https://oauth.example.org/.*");
        oauthService.setSupportedGrantTypes(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE.getType()));
        for (val service : List.of(oidcService, oauthService)) {
            servicesManager.save(service);
            val subjectToken = getAccessToken(service.getClientId());
            ticketRegistry.addTicket(subjectToken);

            val profile = new DefaultOAuth20UserProfile(service.getClientId());
            profile.addAttribute(OAuth20Constants.CLIENT_ID, service.getClientId());
            storeProfileIntoSession(request, profile);
            request.setParameter(OAuth20Constants.CLIENT_ID, service.getClientId());
            request.setParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
            request.setParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
            request.setParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
            request.setParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.ACCESS_TOKEN.getType());
            assertTrue(validator.validate(request, response));
        }

        request.setParameter(OAuth20Constants.REQUESTED_TOKEN_TYPE, OAuth20TokenExchangeTypes.ID_TOKEN.getType());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        val subjectToken = getAccessToken(oidcService.getClientId());
        ticketRegistry.addTicket(subjectToken);
        val profile = new DefaultOAuth20UserProfile(oidcService.getClientId());
        profile.addAttribute(OAuth20Constants.CLIENT_ID, oidcService.getClientId());
        storeProfileIntoSession(request, profile);
        request.setParameter(OAuth20Constants.CLIENT_ID, oidcService.getClientId());
        request.setParameter(OAuth20Constants.SUBJECT_TOKEN, subjectToken.getId());
        assertTrue(validator.validate(request, response));
    }

    @Test
    void verifySubjectTokenAsIdToken() throws Throwable {
        val registeredService = getOidcRegisteredService(UUID.randomUUID().toString()).setEncryptIdToken(false);
        registeredService.setSupportedGrantTypes(Set.of(OAuth20GrantTypes.TOKEN_EXCHANGE.getType()));
        servicesManager.save(registeredService);

        val profile = new DefaultOAuth20UserProfile(registeredService.getClientId());
        profile.addAttribute(OAuth20Constants.CLIENT_ID, registeredService.getClientId());
        storeProfileIntoSession(request, profile);

        request.addParameter(OAuth20Constants.AUDIENCE, UUID.randomUUID().toString());
        request.addParameter(OAuth20Constants.CLIENT_ID, registeredService.getClientId());
        request.addParameter(OAuth20Constants.SUBJECT_TOKEN_TYPE, OAuth20TokenExchangeTypes.ID_TOKEN.getType());
        request.addParameter(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());

        val accessToken = getAccessToken(registeredService.getClientId());
        when(accessToken.getScopes()).thenReturn(
            Set.of(OidcConstants.StandardScopes.DEVICE_SSO.getScope(),
                OidcConstants.StandardScopes.PROFILE.getScope(),
                OidcConstants.StandardScopes.OPENID.getScope()));

        val idTokenContext = IdTokenGenerationContext.builder()
            .accessToken(accessToken)
            .userProfile(profile)
            .responseType(OAuth20ResponseTypes.CODE)
            .grantType(OAuth20GrantTypes.AUTHORIZATION_CODE)
            .registeredService(registeredService)
            .build();
        val idToken = oidcIdTokenGenerator.generate(idTokenContext);
        request.setParameter(OAuth20Constants.SUBJECT_TOKEN, idToken.token());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        request.setParameter(OAuth20Constants.ACTOR_TOKEN, idToken.token());
        request.setParameter(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.ID_TOKEN.getType());
        assertThrows(IllegalArgumentException.class, () -> validator.validate(request, response));

        request.setParameter(OAuth20Constants.ACTOR_TOKEN, idToken.deviceSecret());
        request.setParameter(OAuth20Constants.ACTOR_TOKEN_TYPE, OAuth20TokenExchangeTypes.DEVICE_SECRET.getType());
        assertThrows(OAuth20InvalidTargetException.class, () -> validator.validate(request, response));

        request.setParameter(OAuth20Constants.AUDIENCE, oidcIssuerService.determineIssuer(Optional.empty()));
        assertThrows(OAuth20InteractionRequiredException.class, () -> validator.validate(request, response));

        registeredService.setBypassApprovalPrompt(true);
        servicesManager.save(registeredService);
        assertTrue(validator.validate(request, response));
    }
}
