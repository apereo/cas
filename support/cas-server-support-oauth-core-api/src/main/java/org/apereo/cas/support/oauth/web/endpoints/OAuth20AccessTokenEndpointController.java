package org.apereo.cas.support.oauth.web.endpoints;

import module java.base;
import org.apereo.cas.audit.AuditableContext;
import org.apereo.cas.audit.AuditableExecution;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.events.OAuth20AccessTokenRequestEvent;
import org.apereo.cas.support.oauth.util.OAuth20Utils;
import org.apereo.cas.support.oauth.validator.CertificateBoundAccessTokenRequiredException;
import org.apereo.cas.support.oauth.validator.token.OAuth20AuthorizationPendingException;
import org.apereo.cas.support.oauth.validator.token.OAuth20ExpiredTokenException;
import org.apereo.cas.support.oauth.validator.token.OAuth20InteractionRequiredException;
import org.apereo.cas.support.oauth.validator.token.OAuth20InvalidRequestException;
import org.apereo.cas.support.oauth.validator.token.OAuth20InvalidTargetException;
import org.apereo.cas.support.oauth.validator.token.device.InvalidOAuth20DeviceTokenException;
import org.apereo.cas.support.oauth.validator.token.device.ThrottledOAuth20DeviceUserCodeApprovalException;
import org.apereo.cas.support.oauth.validator.token.device.UnapprovedOAuth20DeviceUserCodeException;
import org.apereo.cas.support.oauth.web.response.accesstoken.OAuth20TokenGeneratedResult;
import org.apereo.cas.support.oauth.web.response.accesstoken.ext.AccessTokenRequestContext;
import org.apereo.cas.ticket.AuthenticationAwareTicket;
import org.apereo.cas.ticket.OAuth20Token;
import org.apereo.cas.ticket.OAuth20UnauthorizedScopeRequestException;
import org.apereo.cas.util.LoggingUtils;
import org.apereo.cas.util.http.HttpRequestUtils;
import org.apereo.cas.util.spring.beans.BeanSupplier;
import com.nimbusds.oauth2.sdk.dpop.verifiers.InvalidDPoPNonceException;
import com.nimbusds.oauth2.sdk.dpop.verifiers.InvalidDPoPProofException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.apache.commons.lang3.StringUtils;
import org.apereo.inspektr.common.web.ClientInfoHolder;
import org.jooq.lambda.Unchecked;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * This controller returns an access token according to the given
 * OAuth code and client credentials (authorization code grant type)
 * or according to the refresh token and client credentials
 * (refresh token grant type) or according to the user identity
 * (resource owner password grant type).
 *
 * @author Jerome Leleu
 * @since 3.5.0
 */
@Slf4j
@Tag(name = "OAuth")
public class OAuth20AccessTokenEndpointController<T extends OAuth20ConfigurationContext> extends BaseOAuth20Controller<T> {
    private static final Map<String, AccessTokenExceptionResponses> ACCESS_TOKEN_RESPONSE_EXCEPTIONS = Map.of(
        InvalidOAuth20DeviceTokenException.class.getName(),
        new AccessTokenExceptionResponses(OAuth20Constants.INVALID_GRANT,
            "Device code is invalid, already redeemed or was issued to another client"),

        UnapprovedOAuth20DeviceUserCodeException.class.getName(),
        new AccessTokenExceptionResponses(OAuth20Constants.AUTHORIZATION_PENDING,
            "User code is not yet approved for the device token request"),

        OAuth20AuthorizationPendingException.class.getName(),
        new AccessTokenExceptionResponses(OAuth20Constants.AUTHORIZATION_PENDING,
            "The authorization request is still pending approval by the end-user"),

        OAuth20ExpiredTokenException.class.getName(),
        new AccessTokenExceptionResponses(OAuth20Constants.EXPIRED_TOKEN,
            "The device code or authentication request has expired"),

        ThrottledOAuth20DeviceUserCodeApprovalException.class.getName(),
        new AccessTokenExceptionResponses(OAuth20Constants.SLOW_DOWN,
            "Device user code approval is too quick and is throttled. Requests must slow down"),

        OAuth20UnauthorizedScopeRequestException.class.getName(),
        new AccessTokenExceptionResponses(OAuth20Constants.INVALID_SCOPE,
            "Invalid or unauthorized scope"),

        OAuth20InvalidTargetException.class.getName(),
        new AccessTokenExceptionResponses(OAuth20Constants.INVALID_TARGET,
            "Requested resource is invalid or not authorized for this client"),

        OAuth20InvalidRequestException.class.getName(),
        new AccessTokenExceptionResponses(OAuth20Constants.INVALID_REQUEST,
            "The request is invalid or names a token that is not accepted for it")
    );

    private final AuditableExecution accessTokenGrantAuditableRequestExtractor;

    public OAuth20AccessTokenEndpointController(final T oauthConfigurationContext,
                                                final AuditableExecution accessTokenGrantAuditableRequestExtractor) {
        super(oauthConfigurationContext);
        this.accessTokenGrantAuditableRequestExtractor = accessTokenGrantAuditableRequestExtractor;
    }

    private static ModelAndView handleAccessTokenException(final Throwable exception, final HttpServletResponse response) {
        val data = ACCESS_TOKEN_RESPONSE_EXCEPTIONS.getOrDefault(exception.getClass().getName(),
            new AccessTokenExceptionResponses(OAuth20Constants.INVALID_GRANT, "Invalid or unauthorized grant"));
        LoggingUtils.error(LOGGER, String.format("%s: %s", data.message(), exception.getMessage()), exception);
        return OAuth20Utils.writeError(response, data.code(), data.message());
    }

    /**
     * Handle request internal model and view.
     *
     * @param request  the request
     * @param response the response
     * @return the model and view
     * @throws Exception the exception
     */
    @PostMapping(path = {
        OAuth20Constants.BASE_OAUTH20_URL + '/' + OAuth20Constants.ACCESS_TOKEN_URL,
        OAuth20Constants.BASE_OAUTH20_URL + '/' + OAuth20Constants.TOKEN_URL},
        produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Handle OAuth access token request")
    public ModelAndView handleRequest(final HttpServletRequest request, final HttpServletResponse response) throws Exception {
        try {
            if (!verifyAccessTokenRequest(request, response)) {
                LOGGER.warn("Access token validation failed for request [{}]", HttpRequestUtils.getFullRequestUrl(request));
                return OAuth20Utils.writeError(response, OAuth20Constants.INVALID_GRANT);
            }
        } catch (final OAuth20InvalidTargetException e) {
            LOGGER.warn(e.getMessage());
            return OAuth20Utils.writeError(response, OAuth20Constants.INVALID_TARGET, e.getMessage());
        } catch (final OAuth20InteractionRequiredException e) {
            LOGGER.info(e.getMessage());
            return OAuth20Utils.writeError(response, OAuth20Constants.INTERACTION_REQUIRED, e.getMessage());
        } catch (final InvalidDPoPNonceException e) {
            LOGGER.info("DPoP proof of the access token request carries no valid nonce; a fresh nonce is provided");
            return OAuth20Utils.writeError(response, OAuth20Constants.USE_DPOP_NONCE, e.getMessage());
        } catch (final InvalidDPoPProofException e) {
            LoggingUtils.error(LOGGER, e);
            return OAuth20Utils.writeError(response, OAuth20Constants.INVALID_DPOP_PROOF);
        } catch (final CertificateBoundAccessTokenRequiredException e) {
            LOGGER.warn(e.getMessage());
            return OAuth20Utils.writeError(response, OAuth20Constants.INVALID_REQUEST, e.getMessage());
        } catch (final Throwable e) {
            LoggingUtils.error(LOGGER, e);
            return OAuth20Utils.writeError(response, OAuth20Constants.INVALID_REQUEST);
        }

        try {
            val tokenRequestContext = examineAndExtractAccessTokenGrantRequest(request, response);
            logProtocolRequest(tokenRequestContext);
            LOGGER.debug("Creating access token for [{}]", tokenRequestContext);
            val generatedTokenResult = getConfigurationContext().getAccessTokenGenerator().generate(tokenRequestContext);
            LOGGER.debug("Access token generated result is: [{}]", generatedTokenResult);
            return generateAccessTokenResponse(tokenRequestContext, generatedTokenResult);
        } catch (final Throwable e) {
            return handleAccessTokenException(e, response);
        }
    }

    private void logProtocolRequest(final AccessTokenRequestContext tokenRequestContext) {
        var authn = tokenRequestContext.getAuthentication();
        if (authn == null && tokenRequestContext.getTicketGrantingTicket() instanceof final AuthenticationAwareTicket aat) {
            authn = aat.getAuthentication();
        }
        Objects.requireNonNull(authn, "No authentication is available to handle this request");
        val protocolContext = Map.of(
            "Token", Optional.ofNullable(tokenRequestContext.getToken()).map(OAuth20Token::getId).orElse("none"),
            "Device Code", StringUtils.defaultString(tokenRequestContext.getDeviceCode()),
            "Scopes", String.join(",", tokenRequestContext.getScopes()),
            "Registered Service", tokenRequestContext.getRegisteredService().getName(),
            "Service", tokenRequestContext.getService().getId(),
            "Principal", authn.getPrincipal().getId(),
            "Grant Type", tokenRequestContext.getGrantType().getType(),
            "Response Type", tokenRequestContext.getResponseType().getType());
        LoggingUtils.protocolMessage("OAuth/OpenID Connect Token Request", protocolContext);
        configurationContext.getApplicationContext().publishEvent(
            new OAuth20AccessTokenRequestEvent(this, ClientInfoHolder.getClientInfo(), protocolContext));
    }

    /**
     * Handle request internal model and view.
     *
     * @param request  the request
     * @param response the response
     * @return the model and view
     * @throws Exception the exception
     */
    @GetMapping(path = {OAuth20Constants.BASE_OAUTH20_URL + '/' + OAuth20Constants.ACCESS_TOKEN_URL,
        OAuth20Constants.BASE_OAUTH20_URL + '/' + OAuth20Constants.TOKEN_URL})
    @Operation(summary = "Handle OAuth access token request")
    public ModelAndView handleGetRequest(final HttpServletRequest request, final HttpServletResponse response) throws Exception {
        return handleRequest(request, response);
    }

    protected ModelAndView generateAccessTokenResponse(
        final AccessTokenRequestContext tokenRequestContext,
        final OAuth20TokenGeneratedResult result) {
        return new OAuth20AccessTokenResponseEncoder(getConfigurationContext()).encode(tokenRequestContext, result);
    }

    @SuppressWarnings("UnusedVariable")
    private record AccessTokenExceptionResponses(String code, String message) {
    }

    private AccessTokenRequestContext examineAndExtractAccessTokenGrantRequest(
        final HttpServletRequest request,
        final HttpServletResponse response)
            throws Throwable {
        val audit = AuditableContext
            .builder()
            .httpRequest(request)
            .httpResponse(response)
            .build();
        val accessResult = accessTokenGrantAuditableRequestExtractor.execute(audit);
        val execResult = accessResult.getExecutionResult();
        return (AccessTokenRequestContext) execResult.orElseThrow(
            () -> new UnsupportedOperationException("Access token request is not supported"));
    }

    protected boolean verifyAccessTokenRequest(final HttpServletRequest request, final HttpServletResponse response) throws Throwable {
        val validators = getConfigurationContext().getAccessTokenGrantRequestValidators().getObject();
        return validators
            .stream()
            .filter(BeanSupplier::isNotProxy)
            .filter(Unchecked.predicate(ext -> ext.supports(request, response)))
            .findFirst()
            .orElseThrow(() -> {
                val message = """
                    Access token request is not supported. The authentication request is malformed or
                    the request cannot be processed by any of the configured access token request validators.
                    Review the request and ensure it matches one of the supported grant/response types and parameters.
                    """.stripIndent().strip().trim();
                return new UnsupportedOperationException(StringUtils.normalizeSpace(message));
            })
            .validate(request, response);
    }
}
