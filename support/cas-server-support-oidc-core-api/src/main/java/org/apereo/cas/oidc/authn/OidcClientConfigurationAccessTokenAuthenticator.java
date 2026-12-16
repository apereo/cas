package org.apereo.cas.oidc.authn;

import module java.base;
import org.apereo.cas.oidc.OidcConstants;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.authenticator.OAuth20AccessTokenAuthenticator;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessToken;
import org.apereo.cas.ticket.registry.TicketRegistry;
import org.apereo.cas.token.JwtBuilder;
import org.apereo.cas.util.LoggingUtils;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.Nullable;
import org.pac4j.core.context.CallContext;
import org.pac4j.core.credentials.TokenCredentials;
import org.pac4j.core.profile.CommonProfile;

/**
 * This is {@link OidcClientConfigurationAccessTokenAuthenticator}.
 *
 * @author Misagh Moayyed
 * @since 6.1.0
 */
@Slf4j
public class OidcClientConfigurationAccessTokenAuthenticator extends OAuth20AccessTokenAuthenticator {
    public OidcClientConfigurationAccessTokenAuthenticator(
        final TicketRegistry ticketRegistry,
        final JwtBuilder accessTokenJwtBuilder) {
        super(ticketRegistry, accessTokenJwtBuilder);
    }

    /**
     * Build the profile of a client configuration request. The access token must carry the client configuration
     * scope and must have been issued to the client that the request names in its {@code client_id} parameter
     * (RFC 7592, section 1.2): the registration access token of one client gives no access to the configuration
     * of another. The client of the profile is no evidence here, since it is copied from the token itself.
     *
     * @param tokenCredentials the token credentials
     * @param callContext      the call context
     * @param accessToken      the access token
     * @return the profile, or null when the token is refused
     */
    @Override
    protected @Nullable CommonProfile buildUserProfile(final TokenCredentials tokenCredentials,
                                                       final CallContext callContext,
                                                       final OAuth20AccessToken accessToken) {
        try {
            val profile = super.buildUserProfile(tokenCredentials, callContext, accessToken);
            LOGGER.trace("Examining access token [{}] for required scope [{}]", accessToken, OidcConstants.CLIENT_CONFIGURATION_SCOPE);
            val requestedClientId = callContext.webContext().getRequestParameter(OAuth20Constants.CLIENT_ID).orElse(StringUtils.EMPTY);
            if (StringUtils.isBlank(requestedClientId) || !Strings.CS.equals(accessToken.getClientId(), requestedClientId)) {
                LOGGER.warn("Access token of client [{}] is not accepted for the configuration of client [{}]",
                    accessToken.getClientId(), requestedClientId);
                return null;
            }
            if (accessToken.getScopes().contains(OidcConstants.CLIENT_CONFIGURATION_SCOPE)) {
                return profile;
            }
        } catch (final Exception e) {
            LoggingUtils.error(LOGGER, e);
        }
        return null;
    }
}
