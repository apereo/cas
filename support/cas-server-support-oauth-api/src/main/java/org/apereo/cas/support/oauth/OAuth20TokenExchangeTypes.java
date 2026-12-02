package org.apereo.cas.support.oauth;

import module java.base;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * The token type identifiers defined for OAuth token exchange.
 *
 * @author Misagh Moayyed
 * @since 7.1.0
 */
@Getter
@RequiredArgsConstructor
public enum OAuth20TokenExchangeTypes {
    /**
     * The token type identifier for an access token in OAuth token exchange.
     */
    ACCESS_TOKEN("urn:ietf:params:oauth:token-type:access_token"),
    /**
     * In native sso flows, allows the exchange of a device secret for an access token
     * based on the actor token.
     */
    DEVICE_SECRET("urn:openid:params:token-type:device-secret"),
    /**
     * The token type identifier for an ID token in OAuth token exchange.
     */
    ID_TOKEN("urn:ietf:params:oauth:token-type:id_token"),
    /**
     * The token type identifier for a JSON Web Token (JWT) in OAuth token exchange.
     * CAS accepts the JWTs it issued for its own access tokens, verified with the keys
     * of the application they were issued for, and issues access tokens as JWTs.
     */
    JWT("urn:ietf:params:oauth:token-type:jwt"),
    /**
     * The token type identifier for an OAuth refresh token issued by CAS (RFC 8693, section 3).
     * It is a subject token only for the client it was issued to, when its token exchange
     * policy allows it, and it is issued only to applications given refresh tokens.
     */
    REFRESH_TOKEN("urn:ietf:params:oauth:token-type:refresh_token");

    private final String type;

    /**
     * From token exchange type name to proper type.
     *
     * @param typeName the type name
     * @return  exchange type
     */
    public static OAuth20TokenExchangeTypes from(final String typeName) {
        return Arrays.stream(values()).filter(type -> type.getType().equalsIgnoreCase(typeName)).findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Unknown token type: " + typeName));
    }
}

