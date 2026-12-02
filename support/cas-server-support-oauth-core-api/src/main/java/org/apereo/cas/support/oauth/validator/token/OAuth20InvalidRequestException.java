package org.apereo.cas.support.oauth.validator.token;

import module java.base;

/**
 * Thrown when a token request is invalid, or names a token the server does not accept for it, after the request has
 * been validated, reported to the client as {@code invalid_request}. A token exchange whose actor token is invalid or
 * unacceptable based on policy is such a request (RFC 8693, section 2.2.2).
 *
 * @author Misagh Moayyed
 * @since 8.1.0
 */
public class OAuth20InvalidRequestException extends IllegalArgumentException {
    @Serial
    private static final long serialVersionUID = 3071642984522193410L;

    public OAuth20InvalidRequestException(final String message) {
        super(message);
    }

    public OAuth20InvalidRequestException(final String message, final Throwable cause) {
        super(message, cause);
    }
}
