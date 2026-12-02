package org.apereo.cas.support.oauth.validator.token;

import module java.base;
import org.apereo.cas.audit.AuditableContext;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.profile.OAuth20UserProfile;
import org.apereo.cas.support.oauth.services.OAuthRegisteredService;
import org.apereo.cas.support.oauth.services.RegisteredServiceOAuthResourceMatcher;
import org.apereo.cas.support.oauth.util.OAuth20Utils;
import org.apereo.cas.support.oauth.validator.CertificateBoundAccessTokenRequiredException;
import org.apereo.cas.support.oauth.web.endpoints.OAuth20ConfigurationContext;
import org.apereo.cas.ticket.OAuth20Token;
import org.apereo.cas.util.function.FunctionUtils;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * This is {@link OAuth20TokenExchangeGrantTypeTokenRequestValidator}.
 *
 * @author Misagh Moayyed
 * @since 7.1.0
 */
@Slf4j
public class OAuth20TokenExchangeGrantTypeTokenRequestValidator<T extends OAuth20ConfigurationContext> extends BaseOAuth20TokenRequestValidator<T> {
    public OAuth20TokenExchangeGrantTypeTokenRequestValidator(final ObjectProvider<T> configurationContext) {
        super(configurationContext);
    }

    @Override
    protected boolean validateInternal(final HttpServletRequest request, final HttpServletResponse response, final String grantType,
                                       final OAuth20UserProfile uProfile)
            throws Throwable {
        OAuth20TokenExchangeResolution.begin(request);
        val configurationContext = getConfigurationContext().getObject();
        val requestParameterResolver = configurationContext.getRequestParameterResolver();
        val subjectTokenType = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.SUBJECT_TOKEN_TYPE)
            .orElseThrow(() -> new IllegalArgumentException("Subject token type cannot be undefined"));
        val subjectToken = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.SUBJECT_TOKEN)
            .orElseThrow(() -> new IllegalArgumentException("Subject token cannot be undefined"));
        val requestedTokenType = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.REQUESTED_TOKEN_TYPE)
            .orElseGet(OAuth20TokenExchangeTypes.ACCESS_TOKEN::getType);
        val requestedType = OAuth20TokenExchangeTypes.from(requestedTokenType);

        val subjectRegisteredService = Objects.requireNonNull(extractRegisteredService(request, subjectTokenType, subjectToken, uProfile));

        val audit = AuditableContext.builder().registeredService(subjectRegisteredService).build();
        val accessResult = configurationContext.getRegisteredServiceAccessStrategyEnforcer().execute(audit);
        accessResult.throwExceptionIfNeeded();

        val authenticatedClientId = Objects.requireNonNullElseGet(
            OAuth20Utils.getClientIdFromAuthenticatedProfile(uProfile), uProfile::getId);
        val requestingClientId = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.CLIENT_ID)
            .orElse(authenticatedClientId);
        FunctionUtils.throwIf(!Objects.equals(authenticatedClientId, requestingClientId),
            () -> new IllegalArgumentException("Authenticated client %s cannot request a token exchange for client %s"
                .formatted(authenticatedClientId, requestingClientId)));

        val registeredService = OAuth20TokenExchangeResolution.of(request)
            .registeredService(configurationContext.getServicesManager(), authenticatedClientId);
        val requesterAudit = AuditableContext.builder().registeredService(registeredService).build();
        configurationContext.getRegisteredServiceAccessStrategyEnforcer().execute(requesterAudit).throwExceptionIfNeeded();

        if (!isGrantTypeSupportedBy(registeredService, getGrantType().getType(), true)) {
            LOGGER.warn("Requested grant type [{}] is not authorized by service definition [{}]",
                grantType, registeredService.getServiceId());
            return false;
        }
        FunctionUtils.throwIf(!isIssuableTokenType(requestedType, registeredService),
            () -> new IllegalArgumentException("Requested token type %s cannot be issued to client %s"
                .formatted(requestedTokenType, registeredService.getClientId())));
        val tokenExchangePolicy = registeredService.getTokenExchangePolicy();
        if (OAuth20TokenExchangeTypes.from(subjectTokenType) == OAuth20TokenExchangeTypes.REFRESH_TOKEN) {
            verifyRefreshTokenSubject(registeredService, subjectRegisteredService);
        }
        verifySubjectClient(registeredService, subjectRegisteredService);

        val actorToken = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.ACTOR_TOKEN);
        val actorTokenType = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.ACTOR_TOKEN_TYPE).map(OAuth20TokenExchangeTypes::from);
        FunctionUtils.throwIf(actorToken.isPresent() && actorTokenType.isEmpty(),
            () -> new IllegalArgumentException("Actor token type cannot be undefined when actor token is provided"));
        if (actorToken.isPresent()) {
            extractActorClientId(request, actorTokenType.orElseThrow(), actorToken.get(), uProfile)
                .ifPresent(actorClientId -> verifyActorClient(registeredService, actorClientId));
        }
        val actorPresented = actorToken.isPresent() && actorTokenType.filter(type -> type != OAuth20TokenExchangeTypes.DEVICE_SECRET).isPresent();
        FunctionUtils.throwIf(tokenExchangePolicy != null && tokenExchangePolicy.requiresActorToken() && !actorPresented,
            () -> new IllegalArgumentException("Token exchange policy of client %s only allows delegation, with an actor token"
                .formatted(registeredService.getClientId())));

        val resources = requestParameterResolver.resolveRequestedResources(request);
        val audience = requestParameterResolver.resolveRequestedAudience(request);
        FunctionUtils.throwIf(!resources.stream().allMatch(RegisteredServiceOAuthResourceMatcher::isValidResource),
            () -> new OAuth20InvalidTargetException("Requested resource %s is not an absolute URI without a fragment".formatted(resources)));
        if (!registeredService.getAllowedResources().isEmpty()
            && !RegisteredServiceOAuthResourceMatcher.areResourcesAllowed(requestParameterResolver.resolveAllowedResources(registeredService), resources)) {
            throw new OAuth20InvalidTargetException("Requested resource is not authorized for client %s".formatted(registeredService.getClientId()));
        }
        if ((tokenExchangePolicy == null || !tokenExchangePolicy.definesAllowedAudience())
            && !audience.stream().allMatch(this::isRegisteredAudience)) {
            throw new OAuth20InvalidTargetException("Requested audience %s names no registered application".formatted(audience));
        }
        if (tokenExchangePolicy != null && !tokenExchangePolicy.isTokenExchangeAllowed(registeredService, resources, audience, requestedTokenType)) {
            FunctionUtils.throwIf(!tokenExchangePolicy.isTargetAllowed(resources, audience),
                () -> new OAuth20InvalidTargetException("Requested resource or audience is not authorized for client %s"
                    .formatted(registeredService.getClientId())));
            throw new IllegalArgumentException("Token exchange policy of client %s does not allow the request".formatted(registeredService.getClientId()));
        }
        return true;
    }

    /**
     * Verify the requesting client may exchange the subject token. A client exchanges its own tokens; tokens issued to
     * another client only when its token exchange policy lists that client
     * (see {@link org.apereo.cas.support.oauth.services.RegisteredServiceOAuthTokenExchangePolicy#isSubjectClientAllowed(String)}).
     * Anyone holding a token issued to another client could otherwise turn it into a token of their own.
     *
     * @param registeredService        the requesting registered service
     * @param subjectRegisteredService the registered service the subject token was issued to
     */
    protected void verifySubjectClient(final OAuthRegisteredService registeredService, final OAuthRegisteredService subjectRegisteredService) {
        val subjectClientId = subjectRegisteredService.getClientId();
        val tokenExchangePolicy = registeredService.getTokenExchangePolicy();
        if (!Objects.equals(subjectClientId, registeredService.getClientId())
            && (tokenExchangePolicy == null || !tokenExchangePolicy.isSubjectClientAllowed(subjectClientId))) {
            throw new IllegalArgumentException("Client %s may not exchange tokens issued to client %s"
                .formatted(registeredService.getClientId(), subjectClientId));
        }
    }

    /**
     * Whether the token type can be issued to the client. A token exchange issues access tokens, as identifiers or as JWTs,
     * and refresh tokens to applications that are given refresh tokens and may use the refresh token grant; a device
     * secret is never issued by a token exchange.
     *
     * @param tokenType         the requested token type
     * @param registeredService the requesting registered service
     * @return true/false
     */
    protected boolean isIssuableTokenType(final OAuth20TokenExchangeTypes tokenType, final OAuthRegisteredService registeredService) {
        return switch (tokenType) {
            case ACCESS_TOKEN, JWT -> true;
            case REFRESH_TOKEN -> registeredService.isGenerateRefreshToken()
                && isGrantTypeSupportedBy(registeredService, OAuth20GrantTypes.REFRESH_TOKEN.getType());
            default -> false;
        };
    }

    /**
     * Verify the requesting client may exchange a refresh token. A refresh token is a subject token only for the client
     * it was issued to, and only when that client's token exchange policy allows it
     * (see {@link org.apereo.cas.support.oauth.services.RegisteredServiceOAuthTokenExchangePolicy#allowsRefreshTokenSubject()}).
     * Refresh tokens are kept by their client and presented to CAS only, so the subject clients a policy lists do not
     * extend to them.
     *
     * @param registeredService        the requesting registered service
     * @param subjectRegisteredService the registered service the refresh token was issued to
     */
    protected void verifyRefreshTokenSubject(final OAuthRegisteredService registeredService,
                                             final OAuthRegisteredService subjectRegisteredService) {
        val tokenExchangePolicy = registeredService.getTokenExchangePolicy();
        if (tokenExchangePolicy == null || !tokenExchangePolicy.allowsRefreshTokenSubject()) {
            throw new IllegalArgumentException("Token exchange policy of client %s does not allow refresh tokens as subject tokens"
                .formatted(registeredService.getClientId()));
        }
        if (!Objects.equals(registeredService.getClientId(), subjectRegisteredService.getClientId())) {
            throw new IllegalArgumentException("Client %s cannot exchange a refresh token issued to client %s"
                .formatted(registeredService.getClientId(), subjectRegisteredService.getClientId()));
        }
    }

    /**
     * Verify the requesting client may act with the actor token. A client acts with its own tokens; with tokens issued to
     * another client only when its token exchange policy lists that client
     * (see {@link org.apereo.cas.support.oauth.services.RegisteredServiceOAuthTokenExchangePolicy#isActorClientAllowed(String)}).
     * The exchanged token would otherwise name any party whose token the client holds as its actor.
     *
     * @param registeredService the requesting registered service
     * @param actorClientId     the client the actor token was issued to
     */
    protected void verifyActorClient(final OAuthRegisteredService registeredService, final String actorClientId) {
        val tokenExchangePolicy = registeredService.getTokenExchangePolicy();
        if (!Objects.equals(actorClientId, registeredService.getClientId())
            && (tokenExchangePolicy == null || !tokenExchangePolicy.isActorClientAllowed(actorClientId))) {
            throw new IllegalArgumentException("Client %s may not act with tokens issued to client %s"
                .formatted(registeredService.getClientId(), actorClientId));
        }
    }

    /**
     * Whether the audience names a registered application, by its client id. Without allowed audiences in the token
     * exchange policy, a token is only exchanged for such an audience.
     *
     * @param audience the requested audience
     * @return true/false
     */
    protected boolean isRegisteredAudience(final String audience) {
        return OAuth20Utils.getRegisteredOAuthServiceByClientId(getConfigurationContext().getObject().getServicesManager(), audience) != null;
    }

    /**
     * Verify the request proves possession of the key or certificate the subject or actor token is bound to. A DPoP-bound
     * or certificate-bound token is of use only along with its proof (RFC 9449, RFC 8705), at the token exchange as
     * anywhere else.
     *
     * @param token       the subject or actor token
     * @param userProfile the authenticated client profile
     * @throws Exception the exception
     */
    protected void verifyTokenBinding(final OAuth20Token token, final OAuth20UserProfile userProfile) throws Exception {
        verifyBoundProofOfPossessionKey(token, OAuth20Constants.DPOP_CONFIRMATION, userProfile);
        val boundCertificate = token.getAuthentication() == null
            ? Optional.<String>empty()
            : OAuth20Utils.getBoundCertificateThumbprint(token);
        if (boundCertificate.isPresent() && !Objects.equals(boundCertificate.get(),
            Objects.toString(userProfile.getAttribute(OAuth20Constants.X509_CERTIFICATE_DIGEST), null))) {
            throw new CertificateBoundAccessTokenRequiredException("The token is bound to a certificate the request does not present");
        }
    }

    /**
     * Resolve the client the actor token was issued to (RFC 8693, section 2.1: the actor token is validated like the
     * subject token). An access token, as its identifier or as the JWT CAS issued for it, is resolved as the subject
     * token is (see {@link OAuth20Utils#resolveAccessToken}), and the request must prove possession of what it is bound to.
     * Other actor token types are left to the extractor, which refuses those it does not support. What is resolved is kept
     * for the extractor (see {@link OAuth20TokenExchangeResolution}).
     *
     * @param request        the request
     * @param actorTokenType the actor token type
     * @param actorToken     the actor token
     * @param userProfile    the authenticated client profile
     * @return the client the actor token was issued to, if this validator resolves the type
     * @throws Throwable the throwable
     */
    protected Optional<String> extractActorClientId(final HttpServletRequest request, final OAuth20TokenExchangeTypes actorTokenType,
                                                    final String actorToken, final OAuth20UserProfile userProfile)
            throws Throwable {
        val configurationContext = getConfigurationContext().getObject();
        return switch (actorTokenType) {
            case ACCESS_TOKEN, JWT -> {
                val accessToken = OAuth20TokenExchangeResolution.of(request).accessToken(configurationContext.getTicketRegistry(),
                    configurationContext.getAccessTokenJwtBuilder(), actorToken);
                verifyTokenBinding(accessToken, userProfile);
                yield Optional.of(accessToken.getClientId());
            }
            default -> Optional.empty();
        };
    }

    /**
     * Locate the registered service that owns the subject token. An access token, as its identifier or as the JWT CAS
     * issued for it, belongs to the client it was issued to; a JWT is verified with the keys of that client, and one
     * that cannot be verified or names no access token is refused
     * (see {@link OAuth20Utils#resolveAccessToken}). A refresh token, which a client may exchange only when its policy
     * allows it, belongs to the client it was issued to (see {@link OAuth20Utils#resolveRefreshToken}). The request must
     * prove possession of what the token is bound to (see {@link #verifyTokenBinding(OAuth20Token, OAuth20UserProfile)}).
     * What is resolved is kept for the extractor (see {@link OAuth20TokenExchangeResolution}).
     *
     * @param request          the request
     * @param subjectTokenType the subject token type
     * @param subjectToken     the subject token
     * @param userProfile      the authenticated client profile
     * @return the registered service
     * @throws Throwable the throwable
     */
    protected @Nullable OAuthRegisteredService extractRegisteredService(final HttpServletRequest request,
                                                                        final String subjectTokenType,
                                                                        final String subjectToken,
                                                                        final OAuth20UserProfile userProfile)
            throws Throwable {
        val configurationContext = getConfigurationContext().getObject();
        val resolution = OAuth20TokenExchangeResolution.of(request);
        return switch (OAuth20TokenExchangeTypes.from(subjectTokenType)) {
            case ACCESS_TOKEN, JWT -> {
                val accessToken = resolution.accessToken(configurationContext.getTicketRegistry(),
                    configurationContext.getAccessTokenJwtBuilder(), subjectToken);
                verifyTokenBinding(accessToken, userProfile);
                yield resolution.registeredService(configurationContext.getServicesManager(), accessToken.getClientId());
            }
            case REFRESH_TOKEN -> {
                val refreshToken = resolution.refreshToken(configurationContext.getTicketRegistry(),
                    configurationContext.getAccessTokenJwtBuilder(), subjectToken);
                verifyTokenBinding(refreshToken, userProfile);
                yield resolution.registeredService(configurationContext.getServicesManager(), refreshToken.getClientId());
            }
            default -> throw new IllegalArgumentException("Subject token type %s is not supported".formatted(subjectTokenType));
        };
    }

    @Override
    protected OAuth20GrantTypes getGrantType() {
        return OAuth20GrantTypes.TOKEN_EXCHANGE;
    }
}
