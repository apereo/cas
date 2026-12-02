package org.apereo.cas.support.oauth.validator.token;

import module java.base;
import org.apereo.cas.services.ServicesManager;
import org.apereo.cas.support.oauth.services.OAuthRegisteredService;
import org.apereo.cas.support.oauth.util.OAuth20Utils;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessToken;
import org.apereo.cas.ticket.refreshtoken.OAuth20RefreshToken;
import org.apereo.cas.ticket.registry.TicketRegistry;
import org.apereo.cas.token.JwtBuilder;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.val;
import org.jooq.lambda.fi.util.function.CheckedSupplier;
import org.jspecify.annotations.Nullable;
import jakarta.servlet.http.HttpServletRequest;

/**
 * What a token exchange request has resolved, kept from validation until the request is extracted: the validator resolves
 * the subject and actor tokens, the applications and, for native SSO, the ID token and its single sign-on session, and
 * the extractor reuses them instead of reading the ticket registry and verifying tokens again. Values are kept under what
 * the request presented, the token or the client id itself, so a value is only reused for the very same input. Nothing is
 * kept for an input that resolves to nothing.
 *
 * @author Misagh Moayyed
 * @since 8.1.0
 */
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class OAuth20TokenExchangeResolution {
    /**
     * Access tokens, by the identifier or JWT the request presented.
     */
    public static final String ACCESS_TOKEN = "accessToken";

    /**
     * Refresh tokens, by the identifier or JWT the request presented.
     */
    public static final String REFRESH_TOKEN = "refreshToken";

    /**
     * Registered services, by client id.
     */
    public static final String REGISTERED_SERVICE = "registeredService";

    /**
     * Verified ID token claims, by the ID token the request presented.
     */
    public static final String ID_TOKEN_CLAIMS = "idTokenClaims";

    /**
     * Single sign-on sessions, by the session reference of an ID token.
     */
    public static final String SESSION = "session";

    private static final String REQUEST_ATTRIBUTE = OAuth20TokenExchangeResolution.class.getName();

    private final Map<String, Object> resolved = new HashMap<>();

    /**
     * Start a new resolution for the request, dropping whatever an earlier token exchange on it resolved. The validator
     * starts it; the extractor ends it once the request is extracted.
     *
     * @param request the request
     * @return the resolution
     */
    public static OAuth20TokenExchangeResolution begin(final HttpServletRequest request) {
        val resolution = new OAuth20TokenExchangeResolution();
        request.setAttribute(REQUEST_ATTRIBUTE, resolution);
        return resolution;
    }

    /**
     * End the resolution of the request.
     *
     * @param request the request
     */
    public static void end(final HttpServletRequest request) {
        request.removeAttribute(REQUEST_ATTRIBUTE);
    }

    /**
     * The resolution of the request, created on first use.
     *
     * @param request the request
     * @return the resolution
     */
    public static OAuth20TokenExchangeResolution of(final HttpServletRequest request) {
        if (request.getAttribute(REQUEST_ATTRIBUTE) instanceof final OAuth20TokenExchangeResolution resolution) {
            return resolution;
        }
        return begin(request);
    }

    /**
     * Resolve an access token once per request; see {@link OAuth20Utils#resolveAccessToken}.
     *
     * @param ticketRegistry        the ticket registry
     * @param accessTokenJwtBuilder the access token JWT builder
     * @param token                 the identifier or JWT the request presented
     * @return the access token
     * @throws Throwable the throwable
     */
    public OAuth20AccessToken accessToken(final TicketRegistry ticketRegistry, final JwtBuilder accessTokenJwtBuilder,
                                          final String token)
            throws Throwable {
        return Objects.requireNonNull(resolve(ACCESS_TOKEN, token,
            () -> OAuth20Utils.resolveAccessToken(ticketRegistry, accessTokenJwtBuilder, token)));
    }

    /**
     * Resolve a refresh token once per request; see {@link OAuth20Utils#resolveRefreshToken}.
     *
     * @param ticketRegistry        the ticket registry
     * @param accessTokenJwtBuilder the access token JWT builder
     * @param token                 the identifier or JWT the request presented
     * @return the refresh token
     * @throws Throwable the throwable
     */
    public OAuth20RefreshToken refreshToken(final TicketRegistry ticketRegistry, final JwtBuilder accessTokenJwtBuilder,
                                            final String token)
            throws Throwable {
        return Objects.requireNonNull(resolve(REFRESH_TOKEN, token,
            () -> OAuth20Utils.resolveRefreshToken(ticketRegistry, accessTokenJwtBuilder, token)));
    }

    /**
     * Find a registered service by client id once per request.
     *
     * @param servicesManager the services manager
     * @param clientId        the client id
     * @return the registered service, or null
     * @throws Throwable the throwable
     */
    public @Nullable OAuthRegisteredService registeredService(final ServicesManager servicesManager, final String clientId)
            throws Throwable {
        return resolve(REGISTERED_SERVICE, clientId,
            () -> OAuth20Utils.getRegisteredOAuthServiceByClientId(servicesManager, clientId));
    }

    /**
     * Resolve a value once per request.
     *
     * @param <T>      the value type
     * @param kind     the kind of value
     * @param key      what the request presented
     * @param resolver resolves the value when it is not kept yet
     * @return the value, or null
     * @throws Throwable the throwable
     */
    @SuppressWarnings("unchecked")
    public <T> @Nullable T resolve(final String kind, final String key, final CheckedSupplier<@Nullable T> resolver) throws Throwable {
        val entry = kind + ':' + key;
        if (resolved.containsKey(entry)) {
            return (T) resolved.get(entry);
        }
        val value = resolver.get();
        if (value != null) {
            resolved.put(entry, value);
        }
        return value;
    }
}
