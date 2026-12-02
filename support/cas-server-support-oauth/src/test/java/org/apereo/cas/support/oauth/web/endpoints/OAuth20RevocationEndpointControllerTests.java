package org.apereo.cas.support.oauth.web.endpoints;

import module java.base;
import org.apereo.cas.AbstractOAuth20Tests;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.util.OAuth20Utils;
import org.apereo.cas.support.oauth.web.response.accesstoken.response.OAuth20JwtAccessTokenEncoder;
import org.apereo.cas.ticket.TransientSessionTicketImpl;
import org.apereo.cas.ticket.expiration.NeverExpiresExpirationPolicy;
import lombok.val;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * This class tests the {@link OAuth20RevocationEndpointController} class.
 *
 * @author Julien Huon
 * @since 6.2.0
 */
@Tag("OAuthWeb")
class OAuth20RevocationEndpointControllerTests extends AbstractOAuth20Tests {

    private static final String PUBLIC_CLIENT_ID = "clientWithoutSecret";

    private static final String REVOCATION_ENDPOINT = CONTEXT + OAuth20Constants.REVOCATION_URL;

    private String recordExchangedToken(final String subjectTokenId, final String exchangedTokenId) throws Exception {
        val recordId = OAuth20Utils.getExchangedTokensTicketId(subjectTokenId);
        val properties = new HashMap<String, Serializable>();
        properties.put(OAuth20Utils.EXCHANGED_TOKENS, new ArrayList<>(List.of(exchangedTokenId)));
        ticketRegistry.addTicket(new TransientSessionTicketImpl(recordId, NeverExpiresExpirationPolicy.INSTANCE, null, properties));
        return recordId;
    }

    @Test
    void verifyNoGivenToken() throws Throwable {
        val registeredService = getRegisteredService(REDIRECT_URI, CLIENT_SECRET, Set.of());
        servicesManager.save(registeredService);

        mockMvc.perform(post(REVOCATION_ENDPOINT)
                .param(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                .param(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value(OAuth20Constants.INVALID_REQUEST));
    }

    @Test
    void verifyGivenInvalidClientId() throws Throwable {
        val registeredService = getRegisteredService(REDIRECT_URI, CLIENT_SECRET, Set.of());
        servicesManager.save(registeredService);

        mockMvc.perform(post(REVOCATION_ENDPOINT)
                .param(OAuth20Constants.CLIENT_ID, "InvalidClientId")
                .param(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET)
                .param(OAuth20Constants.TOKEN, "AT-1234"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void verifyGivenInvalidClientSecret() throws Throwable {
        val registeredService = getRegisteredService(REDIRECT_URI, CLIENT_SECRET, Set.of());
        servicesManager.save(registeredService);

        mockMvc.perform(post(REVOCATION_ENDPOINT)
                .param(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                .param(OAuth20Constants.CLIENT_SECRET, WRONG_CLIENT_SECRET)
                .param(OAuth20Constants.TOKEN, "AT-1234"))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void verifyGivenTokenNotInRegistry() throws Throwable {
        val registeredService = getRegisteredService(REDIRECT_URI, CLIENT_SECRET, Set.of());
        servicesManager.save(registeredService);
        servicesManager.save(getRegisteredService(REDIRECT_URI, PUBLIC_CLIENT_ID, StringUtils.EMPTY, Set.of()));

        mockMvc.perform(post(REVOCATION_ENDPOINT)
                .param(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
                .param(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET)
                .param(OAuth20Constants.TOKEN, "AT-1234"))
            .andExpect(status().isOk());

        mockMvc.perform(post(REVOCATION_ENDPOINT)
                .param(OAuth20Constants.CLIENT_ID, PUBLIC_CLIENT_ID)
                .param(OAuth20Constants.TOKEN, "AT-1234"))
            .andExpect(status().isOk());
    }

    @Test
    void verifyGivenUnsupportedToken() throws Throwable {
        val principal = createPrincipal();
        val service = getRegisteredService(REDIRECT_URI, CLIENT_SECRET, Set.of());
        servicesManager.save(service);

        val code = addCode(principal, service);

        mockMvc.perform(post(REVOCATION_ENDPOINT)
                .param(OAuth20Constants.CLIENT_ID, service.getClientId())
                .param(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET)
                .param(OAuth20Constants.TOKEN, code.getId()))
            .andExpect(status().isOk());
    }

    @Test
    void verifyGivenAccessTokenInRegistry() throws Throwable {
        val principal = createPrincipal();
        val service = getRegisteredService(REDIRECT_URI, CLIENT_SECRET, Set.of());
        val publicService = getRegisteredService(REDIRECT_URI, PUBLIC_CLIENT_ID, StringUtils.EMPTY, Set.of());
        servicesManager.save(service, publicService);

        val accessToken = addAccessToken(principal, service);
        assertNotNull(ticketRegistry.getTicket(accessToken.getId()));

        mockMvc.perform(post(REVOCATION_ENDPOINT)
                .param(OAuth20Constants.CLIENT_ID, service.getClientId())
                .param(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET)
                .param(OAuth20Constants.TOKEN, accessToken.getId()))
            .andExpect(status().isOk());
        assertNull(ticketRegistry.getTicket(accessToken.getId()));

        val accessToken2 = addAccessToken(principal, publicService);
        assertNotNull(ticketRegistry.getTicket(accessToken2.getId()));

        mockMvc.perform(post(REVOCATION_ENDPOINT)
                .param(OAuth20Constants.CLIENT_ID, PUBLIC_CLIENT_ID)
                .param(OAuth20Constants.TOKEN, accessToken2.getId()))
            .andExpect(status().isOk());
        assertNull(ticketRegistry.getTicket(accessToken2.getId()));

        val accessToken3 = addAccessToken(principal, service);
        assertNotNull(ticketRegistry.getTicket(accessToken3.getId()));

        mockMvc.perform(post(REVOCATION_ENDPOINT)
                .param(OAuth20Constants.CLIENT_ID, PUBLIC_CLIENT_ID)
                .param(OAuth20Constants.TOKEN, accessToken3.getId()))
            .andExpect(status().isOk());
        assertNotNull(ticketRegistry.getTicket(accessToken3.getId()));
    }

    @Test
    void verifyRevocationRevokesExchangedTokens() throws Throwable {
        val principal = createPrincipal();
        val service = getRegisteredService(REDIRECT_URI, CLIENT_SECRET, Set.of());
        servicesManager.save(service);

        val accessToken = addAccessToken(principal, service);
        val refreshToken = addRefreshToken(principal, service, accessToken);
        val exchanged = addAccessToken(principal, service);
        val exchangedAgain = addAccessToken(principal, service);
        val recordId = recordExchangedToken(accessToken.getId(), exchanged.getId());
        recordExchangedToken(exchanged.getId(), exchangedAgain.getId());

        mockMvc.perform(post(REVOCATION_ENDPOINT)
                .param(OAuth20Constants.CLIENT_ID, service.getClientId())
                .param(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET)
                .param(OAuth20Constants.TOKEN, refreshToken.getId()))
            .andExpect(status().isOk());
        assertNull(ticketRegistry.getTicket(refreshToken.getId()));
        assertNull(ticketRegistry.getTicket(accessToken.getId()));
        assertNull(ticketRegistry.getTicket(exchanged.getId()));
        assertNull(ticketRegistry.getTicket(exchangedAgain.getId()));
        assertNull(ticketRegistry.getTicket(recordId));
    }

    @Test
    void verifyGivenJwtAccessToken() throws Throwable {
        val principal = createPrincipal();
        val service = getRegisteredService(REDIRECT_URI, CLIENT_SECRET, Set.of());
        service.setJwtAccessToken(true);
        servicesManager.save(service);

        val accessToken = addAccessToken(principal, service);
        val jwt = OAuth20JwtAccessTokenEncoder.toEncodableCipher(configurationContext, service, accessToken).encode(accessToken.getId());
        assertNotEquals(accessToken.getId(), jwt);

        mockMvc.perform(post(REVOCATION_ENDPOINT)
                .param(OAuth20Constants.CLIENT_ID, service.getClientId())
                .param(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET)
                .param(OAuth20Constants.TOKEN, jwt))
            .andExpect(status().isOk());
        assertNull(ticketRegistry.getTicket(accessToken.getId()));
    }

    @Test
    void verifyGivenRefreshTokenInRegistry() throws Throwable {
        val principal = createPrincipal();
        val service = getRegisteredService(REDIRECT_URI, CLIENT_SECRET, Set.of());
        val publicService = getRegisteredService(REDIRECT_URI, PUBLIC_CLIENT_ID, StringUtils.EMPTY, Set.of());
        servicesManager.save(service, publicService);

        val accessToken = addAccessToken(principal, service);
        val refreshToken = addRefreshToken(principal, service, accessToken);
        assertNotNull(ticketRegistry.getTicket(accessToken.getId()));
        assertNotNull(ticketRegistry.getTicket(refreshToken.getId()));

        mockMvc.perform(post(REVOCATION_ENDPOINT)
                .param(OAuth20Constants.CLIENT_ID, service.getClientId())
                .param(OAuth20Constants.CLIENT_SECRET, CLIENT_SECRET)
                .param(OAuth20Constants.TOKEN, refreshToken.getId()))
            .andExpect(status().isOk());
        assertNull(ticketRegistry.getTicket(refreshToken.getId()));
        assertNull(ticketRegistry.getTicket(accessToken.getId()));

        val accessToken2 = addAccessToken(principal, publicService);
        val refreshToken2 = addRefreshToken(principal, publicService, accessToken2);
        assertNotNull(ticketRegistry.getTicket(accessToken2.getId()));

        mockMvc.perform(post(REVOCATION_ENDPOINT)
                .param(OAuth20Constants.CLIENT_ID, PUBLIC_CLIENT_ID)
                .param(OAuth20Constants.TOKEN, refreshToken2.getId()))
            .andExpect(status().isOk());
        assertNull(ticketRegistry.getTicket(refreshToken2.getId()));
        assertNull(ticketRegistry.getTicket(accessToken2.getId()));

        val refreshToken3 = addRefreshToken(principal, service);
        assertNotNull(ticketRegistry.getTicket(refreshToken3.getId()));

        mockMvc.perform(post(REVOCATION_ENDPOINT)
                .param(OAuth20Constants.CLIENT_ID, PUBLIC_CLIENT_ID)
                .param(OAuth20Constants.TOKEN, refreshToken3.getId()))
            .andExpect(status().isOk());
        assertNotNull(ticketRegistry.getTicket(refreshToken3.getId()));
    }
}
