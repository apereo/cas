package org.apereo.cas.oidc.token;

import module java.base;
import org.apereo.cas.authentication.Authentication;
import org.apereo.cas.oidc.OidcConfigurationContext;
import org.apereo.cas.oidc.OidcConstants;
import org.apereo.cas.services.RegisteredServiceAccessStrategyUtils;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.profile.DefaultOAuth20UserProfile;
import org.apereo.cas.support.oauth.profile.OAuth20UserProfile;
import org.apereo.cas.support.oauth.util.OAuth20Utils;
import org.apereo.cas.support.oauth.validator.token.OAuth20InvalidRequestException;
import org.apereo.cas.support.oauth.validator.token.OAuth20TokenExchangeResolution;
import org.apereo.cas.support.oauth.web.response.accesstoken.ext.AccessTokenRequestContext;
import org.apereo.cas.support.oauth.web.response.accesstoken.ext.AccessTokenTokenExchangeGrantRequestExtractor;
import org.apereo.cas.ticket.TicketGrantingTicket;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessToken;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessTokenFactory;
import org.apereo.cas.util.EncodingUtils;
import org.apereo.cas.util.function.FunctionUtils;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.jose4j.jwt.JwtClaims;
import org.jose4j.jwt.MalformedClaimException;
import org.jose4j.jwt.ReservedClaimNames;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.util.Assert;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * This is {@link OidcAccessTokenTokenExchangeGrantRequestExtractor}.
 *
 * @author Misagh Moayyed
 * @since 7.3.0
 */
@Slf4j
public class OidcAccessTokenTokenExchangeGrantRequestExtractor extends AccessTokenTokenExchangeGrantRequestExtractor<OidcConfigurationContext> {
    private static final Set<String> ID_TOKEN_PROTOCOL_CLAIMS = Set.of(
        ReservedClaimNames.ISSUER, ReservedClaimNames.SUBJECT, ReservedClaimNames.AUDIENCE, ReservedClaimNames.EXPIRATION_TIME,
        ReservedClaimNames.NOT_BEFORE, ReservedClaimNames.ISSUED_AT, ReservedClaimNames.JWT_ID,
        OidcConstants.CLAIM_AUTH_TIME, OidcConstants.ACR, OidcConstants.AMR, OidcConstants.TXN,
        OidcConstants.CLAIM_AT_HASH, OidcConstants.CLAIM_RT_HASH, OidcConstants.CLAIM_AUTH_REQ_ID,
        OidcConstants.CLAIM_SESSION_ID, OidcConstants.CLAIM_SESSION_REF, OidcConstants.DS_HASH,
        OAuth20Constants.CLIENT_ID, OAuth20Constants.NONCE, OAuth20Constants.STATE, OAuth20Constants.CLAIM_ACT);

    public OidcAccessTokenTokenExchangeGrantRequestExtractor(final ObjectProvider<OidcConfigurationContext> configurationContext) {
        super(configurationContext);
    }

    /**
     * Extract the token exchange request from the subject token. An ID token is the subject only along with the device
     * secret it is bound to, and the exchanged token stays within the single sign-on session the ID token names.
     *
     * @param request  the request
     * @param response the response
     * @return the token exchange request
     * @throws Throwable the throwable
     */
    @Override
    protected TokenExchangeRequest extractSubjectTokenExchangeRequest(final HttpServletRequest request, final HttpServletResponse response) throws Throwable {
        val configurationContext = getConfigurationContext().getObject();
        val requestParameterResolver = configurationContext.getRequestParameterResolver();
        val subjectTokenType = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.SUBJECT_TOKEN_TYPE)
            .map(OAuth20TokenExchangeTypes::from)
            .orElseThrow();
        val subjectToken = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.SUBJECT_TOKEN)
            .orElseThrow(() -> new IllegalArgumentException("Subject token cannot be undefined"));

        if (subjectTokenType == OAuth20TokenExchangeTypes.ID_TOKEN) {
            OidcTokenExchangeGrantTypeTokenRequestValidator.ensureDeviceSecretActorToken(requestParameterResolver, request);
            val requestingClientId = getRequestingClientId(extractUserProfile(request, response).orElseThrow());

            val resolution = OAuth20TokenExchangeResolution.of(request);
            val registeredService = resolution.registeredService(configurationContext.getServicesManager(),
                OAuth20Utils.extractClientIdFromToken(subjectToken));
            val claimSet = OidcTokenExchangeGrantTypeTokenRequestValidator.verifyIdToken(configurationContext, request, subjectToken);
            val ticketGrantingTicket = locateTicketGrantingTicket(request, claimSet);
            val service = configurationContext.getWebApplicationServiceServiceFactory().createService(claimSet.getIssuer());
            service.getAttributes().put(OAuth20Constants.CLIENT_ID, List.of(requestingClientId));
            val authentication = configurationContext.getAuthenticationBuilder().build(buildIdTokenUserProfile(claimSet), registeredService, request, service);
            val accessTokenFactory = (OAuth20AccessTokenFactory) configurationContext.getTicketFactory().get(OAuth20AccessToken.class);
            val scopes = configurationContext.getRequestParameterResolver().resolveRequestedScopes(request);
            val accessToken = accessTokenFactory.create(service, authentication, scopes, requestingClientId,
                OAuth20ResponseTypes.NONE, OAuth20GrantTypes.TOKEN_EXCHANGE);
            val requestedRegisteredService = resolution.registeredService(configurationContext.getServicesManager(), requestingClientId);
            return new TokenExchangeRequest(accessToken, service, requestedRegisteredService, authentication, ticketGrantingTicket);

        }
        return super.extractSubjectTokenExchangeRequest(request, response);
    }

    /**
     * Extract the token exchange request. An audience that is the issuer of this OpenID provider, as native SSO requests
     * send it (OpenID Connect Native SSO for Mobile Apps 1.0, section 4.1), names the purview of the provider rather than a
     * target service, so it is not among the targets the exchanged token is issued for. Native SSO issues a refresh token
     * along with the access token when the application is given refresh tokens (section 4.4).
     *
     * @param request  the request
     * @param response the response
     * @return the access token request context
     * @throws Throwable the throwable
     */
    @Override
    protected AccessTokenRequestContext extractRequest(final HttpServletRequest request, final HttpServletResponse response) throws Throwable {
        val context = super.extractRequest(request, response);
        val issuer = getConfigurationContext().getObject().getIssuerService().determineIssuer(Optional.empty());
        val targets = new LinkedHashSet<>(context.getTokenExchangeTargets());
        val audienceContext = targets.remove(issuer) ? context.withTokenExchangeTargets(targets) : context;
        val nativeSso = context.getSubjectTokenType() == OAuth20TokenExchangeTypes.ID_TOKEN
            && (context.getRequestedTokenType() == OAuth20TokenExchangeTypes.ACCESS_TOKEN
            || context.getRequestedTokenType() == OAuth20TokenExchangeTypes.JWT);
        return nativeSso
            ? audienceContext.withGenerateRefreshToken(context.getRegisteredService().isGenerateRefreshToken())
            : audienceContext;
    }

    /**
     * Get the authentication of the actor token. The device secret of native SSO is no actor: it proves the subject ID
     * token it is bound to, so it is verified and the exchanged token names no actor.
     *
     * @param request          the request
     * @param response         the response
     * @param extractedRequest the token exchange request
     * @return the actor authentication, or null when there is no actor
     * @throws Throwable the throwable
     */
    @Override
    protected @Nullable Authentication getActorTokenAuthentication(final HttpServletRequest request, final HttpServletResponse response,
                                                                   final TokenExchangeRequest extractedRequest)
            throws Throwable {
        val configurationContext = getConfigurationContext().getObject();
        val actorToken = configurationContext.getRequestParameterResolver()
            .resolveRequestParameter(request, OAuth20Constants.ACTOR_TOKEN);
        val actorTokenType = configurationContext.getRequestParameterResolver()
            .resolveRequestParameter(request, OAuth20Constants.ACTOR_TOKEN_TYPE)
            .map(OAuth20TokenExchangeTypes::from);

        if (actorTokenType.isPresent() && actorTokenType.get() == OAuth20TokenExchangeTypes.DEVICE_SECRET) {
            verifyDeviceSecret(request, extractedRequest, actorToken.orElseThrow());
            return null;
        }
        return super.getActorTokenAuthentication(request, response, extractedRequest);
    }

    /**
     * Verify the device secret of native SSO (OpenID Connect Native SSO for Mobile Apps 1.0, section 4.3): the token
     * exchange policy of the requesting client must accept it as an actor token type, the subject ID token must carry its
     * hash, compared exactly and in constant time, and the single sign-on session the ID token names must still be valid.
     * A device secret that does not match, or a session that ended, is {@code invalid_grant}; a policy refusal is
     * {@code invalid_request}.
     *
     * @param request          the request
     * @param extractedRequest the token exchange request
     * @param deviceSecret     the device secret
     * @throws Throwable the throwable
     */
    protected void verifyDeviceSecret(final HttpServletRequest request, final TokenExchangeRequest extractedRequest,
                                      final String deviceSecret)
            throws Throwable {
        val configurationContext = getConfigurationContext().getObject();
        val tokenExchangePolicy = extractedRequest.registeredService() != null ? extractedRequest.registeredService().getTokenExchangePolicy() : null;
        if (tokenExchangePolicy != null && !tokenExchangePolicy.isActorTokenTypeAllowed(OAuth20TokenExchangeTypes.DEVICE_SECRET.getType())) {
            throw new OAuth20InvalidRequestException("Device secret is not allowed by the token exchange policy of client %s"
                .formatted(extractedRequest.registeredService().getClientId()));
        }
        val subjectTokenType = configurationContext.getRequestParameterResolver()
            .resolveRequestParameter(request, OAuth20Constants.SUBJECT_TOKEN_TYPE)
            .map(OAuth20TokenExchangeTypes::from);
        FunctionUtils.throwIf(subjectTokenType.isEmpty() || subjectTokenType.get() != OAuth20TokenExchangeTypes.ID_TOKEN,
            () -> new IllegalArgumentException("Subject token type is missing or not an ID token when actor token is %s"
                .formatted(OAuth20TokenExchangeTypes.DEVICE_SECRET)));
        val subjectToken = configurationContext.getRequestParameterResolver()
            .resolveRequestParameter(request, OAuth20Constants.SUBJECT_TOKEN)
            .orElseThrow(() -> new IllegalArgumentException("Subject token type cannot be undefined when actor token is provided"));
        val claims = OidcTokenExchangeGrantTypeTokenRequestValidator.verifyIdToken(configurationContext, request, subjectToken);
        Assert.isTrue(claims.hasClaim(OidcConstants.DS_HASH), "Subject token must contain the claim %s".formatted(OidcConstants.DS_HASH));
        Assert.isTrue(claims.hasClaim(OidcConstants.CLAIM_SESSION_ID), "Subject token must contain the claim %s".formatted(OidcConstants.CLAIM_SESSION_ID));

        val deviceSecretHash = configurationContext.getDeviceSecretGenerator().hash(deviceSecret);
        Assert.isTrue(MessageDigest.isEqual(deviceSecretHash.getBytes(StandardCharsets.UTF_8),
                claims.getStringClaimValue(OidcConstants.DS_HASH).getBytes(StandardCharsets.UTF_8)),
            "Device secret hash does not match the subject token claim %s".formatted(OidcConstants.DS_HASH));
        locateTicketGrantingTicket(request, claims);
    }

    /**
     * Locate the single sign-on session an ID token issued for native SSO names in its session reference claim. The
     * session must still be valid (OpenID Connect Native SSO for Mobile Apps 1.0, section 4.3). The session is read from
     * the ticket registry once per request (see {@link OAuth20TokenExchangeResolution}).
     *
     * @param request the request
     * @param claims  the ID token claims
     * @return the ticket-granting ticket
     * @throws Throwable the throwable
     */
    protected TicketGrantingTicket locateTicketGrantingTicket(final HttpServletRequest request, final JwtClaims claims) throws Throwable {
        Assert.isTrue(claims.hasClaim(OidcConstants.CLAIM_SESSION_REF), "Subject token must contain the claim %s".formatted(OidcConstants.CLAIM_SESSION_REF));
        val sessionReference = claims.getStringClaimValue(OidcConstants.CLAIM_SESSION_REF);
        return Objects.requireNonNull(OAuth20TokenExchangeResolution.of(request).resolve(OAuth20TokenExchangeResolution.SESSION, sessionReference, () -> {
            val configurationContext = getConfigurationContext().getObject();
            val base64DecodedSessionId = EncodingUtils.decodeUrlSafeBase64(sessionReference);
            val ticketGrantingTicketId = new String((byte[]) configurationContext.getTicketRegistry().getCipherExecutor().decode(base64DecodedSessionId), StandardCharsets.UTF_8);
            val ticketGrantingTicket = configurationContext.getTicketRegistry().getTicket(ticketGrantingTicketId, TicketGrantingTicket.class);
            Assert.notNull(ticketGrantingTicket, "Ticket granting ticket cannot be null");
            return ticketGrantingTicket;
        }));
    }

    /**
     * Build the profile of the user an ID token names, with the claims of the ID token that describe the user. It is a
     * profile of its own: the authenticated profile of the request is the client, and stays the client.
     *
     * @param claims the ID token claims
     * @return the user profile
     * @throws MalformedClaimException the malformed claim exception
     */
    protected OAuth20UserProfile buildIdTokenUserProfile(final JwtClaims claims) throws MalformedClaimException {
        val profile = new DefaultOAuth20UserProfile(claims.getSubject(), OAuth20UserProfile.COMMON_PROFILE_HANDLER_NAME);
        profile.addAttributes(claims.getClaimsMap(ID_TOKEN_PROTOCOL_CLAIMS));
        return profile;
    }

    @Override
    protected Authentication buildActorTokenAuthentication(final HttpServletRequest request, final HttpServletResponse response,
                                                           final OAuth20TokenExchangeTypes actorTokenType,
                                                           final String actorToken)
            throws Throwable {
        val configurationContext = getConfigurationContext().getObject();
        if (actorTokenType == OAuth20TokenExchangeTypes.ID_TOKEN) {
            val clientIdInIdToken = OAuth20Utils.extractClientIdFromToken(actorToken);
            val registeredService = OAuth20TokenExchangeResolution.of(request)
                .registeredService(configurationContext.getServicesManager(), clientIdInIdToken);
            RegisteredServiceAccessStrategyUtils.ensureServiceAccessIsAllowed(registeredService);
            val claimSet = OidcTokenExchangeGrantTypeTokenRequestValidator.verifyIdToken(configurationContext, request, actorToken);
            val service = Objects.requireNonNull(configurationContext.getWebApplicationServiceServiceFactory().createService(claimSet.getIssuer()));
            service.getAttributes().put(OAuth20Constants.CLIENT_ID, List.of(clientIdInIdToken));
            return configurationContext.getAuthenticationBuilder().build(buildIdTokenUserProfile(claimSet),
                Objects.requireNonNull(registeredService), request, service);
        }
        return super.buildActorTokenAuthentication(request, response, actorTokenType, actorToken);
    }
}
