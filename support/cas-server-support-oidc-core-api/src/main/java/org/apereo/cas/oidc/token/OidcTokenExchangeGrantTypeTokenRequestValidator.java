package org.apereo.cas.oidc.token;

import module java.base;
import org.apereo.cas.oidc.OidcConfigurationContext;
import org.apereo.cas.services.OidcRegisteredService;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.profile.OAuth20UserProfile;
import org.apereo.cas.support.oauth.services.OAuthRegisteredService;
import org.apereo.cas.support.oauth.util.OAuth20Utils;
import org.apereo.cas.support.oauth.validator.token.OAuth20InteractionRequiredException;
import org.apereo.cas.support.oauth.validator.token.OAuth20TokenExchangeGrantTypeTokenRequestValidator;
import org.apereo.cas.support.oauth.validator.token.OAuth20TokenExchangeResolution;
import org.apereo.cas.support.oauth.web.OAuth20RequestParameterResolver;
import org.apereo.cas.util.function.FunctionUtils;
import lombok.val;
import org.jose4j.jwt.JwtClaims;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * This is {@link OidcTokenExchangeGrantTypeTokenRequestValidator}.
 *
 * @author Misagh Moayyed
 * @since 7.3.0
 */
public class OidcTokenExchangeGrantTypeTokenRequestValidator extends OAuth20TokenExchangeGrantTypeTokenRequestValidator<OidcConfigurationContext> {
    public OidcTokenExchangeGrantTypeTokenRequestValidator(
        final ObjectProvider<OidcConfigurationContext> configurationContext) {
        super(configurationContext);
    }

    /**
     * Ensure the device secret is the actor token. An ID token is accepted as the subject token only for native SSO,
     * along with the device secret it is bound to (OpenID Connect Native SSO for Mobile Apps 1.0, sections 4.1 and 4.3).
     * An ID token alone is no credential: any client that holds one could otherwise obtain tokens for its subject.
     *
     * @param requestParameterResolver the request parameter resolver
     * @param request                  the request
     * @throws Throwable the throwable
     */
    static void ensureDeviceSecretActorToken(final OAuth20RequestParameterResolver requestParameterResolver,
                                             final HttpServletRequest request)
            throws Throwable {
        val actorToken = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.ACTOR_TOKEN);
        val actorTokenType = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.ACTOR_TOKEN_TYPE)
            .map(OAuth20TokenExchangeTypes::from)
            .filter(OAuth20TokenExchangeTypes.DEVICE_SECRET::equals);
        FunctionUtils.throwIf(actorToken.isEmpty() || actorTokenType.isEmpty(),
            () -> new IllegalArgumentException("An ID token subject token requires the device secret as the actor token"));
    }

    @Override
    protected boolean validateInternal(final HttpServletRequest request, final HttpServletResponse response,
                                       final String grantType, final OAuth20UserProfile uProfile)
            throws Throwable {
        val requestParameterResolver = getConfigurationContext().getObject().getRequestParameterResolver();
        val subjectTokenType = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.SUBJECT_TOKEN_TYPE)
            .map(OAuth20TokenExchangeTypes::from);
        val nativeSso = subjectTokenType.filter(OAuth20TokenExchangeTypes.ID_TOKEN::equals).isPresent();
        if (nativeSso) {
            ensureDeviceSecretActorToken(requestParameterResolver, request);
        }
        val valid = super.validateInternal(request, response, grantType, uProfile);
        if (valid && nativeSso) {
            ensureConsentIsNotRequired(request, uProfile);
        }
        return valid;
    }

    /**
     * Ensure native SSO needs no consent of the end-user (OpenID Connect Native SSO for Mobile Apps 1.0, section 4.3). CAS
     * keeps no record of consent: an application that does not bypass the approval prompt asks for consent at every
     * sign-in, so it cannot receive tokens without the end-user, and is told to send the end-user through the
     * authorization endpoint with {@code interaction_required}.
     *
     * @param request     the request
     * @param userProfile the authenticated client profile
     * @throws Throwable the throwable
     */
    protected void ensureConsentIsNotRequired(final HttpServletRequest request, final OAuth20UserProfile userProfile) throws Throwable {
        val configurationContext = getConfigurationContext().getObject();
        val clientId = Objects.requireNonNullElseGet(OAuth20Utils.getClientIdFromAuthenticatedProfile(userProfile), userProfile::getId);
        val registeredService = Objects.requireNonNull(OAuth20TokenExchangeResolution.of(request)
            .registeredService(configurationContext.getServicesManager(), clientId));
        val bypassed = registeredService.isBypassApprovalPrompt()
            || configurationContext.getCasProperties().getAuthn().getOauth().getCore().isBypassApprovalPrompt();
        if (!bypassed) {
            throw new OAuth20InteractionRequiredException("Client %s asks for consent, which native SSO cannot obtain".formatted(clientId));
        }
    }

    /**
     * Whether the audience names a registered application or this OpenID provider, by its issuer, as native SSO
     * token exchange requests do (OpenID Connect Native SSO for Mobile Apps 1.0, section 4.1).
     *
     * @param audience the requested audience
     * @return true/false
     */
    @Override
    protected boolean isRegisteredAudience(final String audience) {
        return audience.equals(getConfigurationContext().getObject().getIssuerService().determineIssuer(Optional.empty()))
            || super.isRegisteredAudience(audience);
    }

    /**
     * Whether the token type can be issued to the client. An OpenID Connect application may also request an ID token.
     *
     * @param tokenType         the requested token type
     * @param registeredService the requesting registered service
     * @return true/false
     */
    @Override
    protected boolean isIssuableTokenType(final OAuth20TokenExchangeTypes tokenType, final OAuthRegisteredService registeredService) {
        return tokenType == OAuth20TokenExchangeTypes.ID_TOKEN
            ? registeredService instanceof OidcRegisteredService
            : super.isIssuableTokenType(tokenType, registeredService);
    }

    /**
     * Resolve the client an ID token actor was issued to, from its claims verified with the keys of that client. The
     * device secret of native SSO names no client of its own: it is bound to the subject ID token.
     *
     * @param request        the request
     * @param actorTokenType the actor token type
     * @param actorToken     the actor token
     * @param userProfile    the authenticated client profile
     * @return the client the actor token was issued to, if this validator resolves the type
     * @throws Throwable the throwable
     */
    @Override
    protected Optional<String> extractActorClientId(final HttpServletRequest request, final OAuth20TokenExchangeTypes actorTokenType,
                                                    final String actorToken, final OAuth20UserProfile userProfile)
            throws Throwable {
        if (actorTokenType == OAuth20TokenExchangeTypes.ID_TOKEN) {
            val claims = verifyIdToken(getConfigurationContext().getObject(), request, actorToken);
            return Optional.of(claims.getStringClaimValue(OAuth20Constants.CLIENT_ID));
        }
        return super.extractActorClientId(request, actorTokenType, actorToken, userProfile);
    }

    /**
     * Verify an ID token with the keys of the client it was issued to, once per request: the claims are kept for the rest
     * of the request (see {@link OAuth20TokenExchangeResolution}), so the validator and the extractor verify it only once.
     *
     * @param configurationContext the configuration context
     * @param request              the request
     * @param idToken              the ID token
     * @return the verified claims
     * @throws Throwable the throwable
     */
    static JwtClaims verifyIdToken(final OidcConfigurationContext configurationContext, final HttpServletRequest request,
                                   final String idToken)
            throws Throwable {
        val resolution = OAuth20TokenExchangeResolution.of(request);
        return Objects.requireNonNull(resolution.resolve(OAuth20TokenExchangeResolution.ID_TOKEN_CLAIMS, idToken, () -> {
            val registeredService = resolution.registeredService(configurationContext.getServicesManager(),
                OAuth20Utils.extractClientIdFromToken(idToken));
            return configurationContext.getIdTokenSigningAndEncryptionService().decode(idToken, Optional.ofNullable(registeredService));
        }));
    }

    /**
     * Locate the registered service that owns the subject token. For native SSO, the ID token belongs to the client it was
     * issued to, and is verified with the keys of that client before it is accepted.
     *
     * @param request          the request
     * @param subjectTokenType the subject token type
     * @param subjectToken     the subject token
     * @param userProfile      the authenticated client profile
     * @return the registered service
     * @throws Throwable the throwable
     */
    @Override
    protected @Nullable OAuthRegisteredService extractRegisteredService(final HttpServletRequest request,
                                                                        final String subjectTokenType,
                                                                        final String subjectToken,
                                                                        final OAuth20UserProfile userProfile)
            throws Throwable {
        val configurationContext = getConfigurationContext().getObject();

        if (configurationContext.getDiscoverySettings().isNativeSsoSupported()
            && OAuth20TokenExchangeTypes.from(subjectTokenType) == OAuth20TokenExchangeTypes.ID_TOKEN) {
            verifyIdToken(configurationContext, request, subjectToken);
            return OAuth20TokenExchangeResolution.of(request).registeredService(configurationContext.getServicesManager(),
                OAuth20Utils.extractClientIdFromToken(subjectToken));
        }
        return super.extractRegisteredService(request, subjectTokenType, subjectToken, userProfile);
    }
}
