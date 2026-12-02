package org.apereo.cas.support.oauth.validator.token;

import module java.base;

/**
 * Thrown when a token request can only be granted once the end-user interacts with the authorization server, as a native
 * SSO token exchange for scopes that need the end-user's consent (OpenID Connect Native SSO for Mobile Apps 1.0,
 * section 4.3), reported to the client as {@code interaction_required}.
 *
 * @author Misagh Moayyed
 * @since 8.1.0
 */
public class OAuth20InteractionRequiredException extends RuntimeException {
    @Serial
    private static final long serialVersionUID = 6093271854719052113L;

    public OAuth20InteractionRequiredException(final String message) {
        super(message);
    }
}
