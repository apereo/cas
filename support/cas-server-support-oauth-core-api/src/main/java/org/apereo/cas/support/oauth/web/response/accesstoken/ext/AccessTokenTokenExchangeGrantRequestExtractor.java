package org.apereo.cas.support.oauth.web.response.accesstoken.ext;

import module java.base;
import org.apereo.cas.authentication.Authentication;
import org.apereo.cas.authentication.DefaultAuthenticationBuilder;
import org.apereo.cas.authentication.principal.Service;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.profile.OAuth20UserProfile;
import org.apereo.cas.support.oauth.services.OAuthRegisteredService;
import org.apereo.cas.support.oauth.util.OAuth20Utils;
import org.apereo.cas.support.oauth.validator.token.OAuth20InvalidRequestException;
import org.apereo.cas.support.oauth.validator.token.OAuth20TokenExchangeResolution;
import org.apereo.cas.support.oauth.web.endpoints.OAuth20ConfigurationContext;
import org.apereo.cas.ticket.OAuth20Token;
import org.apereo.cas.ticket.Ticket;
import org.apereo.cas.util.function.FunctionUtils;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * This is {@link AccessTokenTokenExchangeGrantRequestExtractor}.
 *
 * @author Misagh Moayyed
 * @since 7.1.0
 */
@Slf4j
public class AccessTokenTokenExchangeGrantRequestExtractor<T extends OAuth20ConfigurationContext> extends BaseAccessTokenGrantRequestExtractor<T> {
    public AccessTokenTokenExchangeGrantRequestExtractor(final ObjectProvider<T> configurationContext) {
        super(configurationContext);
    }

    @Override
    public boolean supports(final HttpServletRequest request) {
        val grantType = getConfigurationContext().getObject().getRequestParameterResolver()
            .resolveRequestParameter(request, OAuth20Constants.GRANT_TYPE).orElse(StringUtils.EMPTY);
        return OAuth20Utils.isGrantType(grantType, getGrantType());
    }

    @Override
    public OAuth20GrantTypes getGrantType() {
        return OAuth20GrantTypes.TOKEN_EXCHANGE;
    }

    @Override
    public OAuth20ResponseTypes getResponseType() {
        return OAuth20ResponseTypes.NONE;
    }

    /**
     * Extract the token exchange request, reusing what the validator resolved for it; the resolution ends with the
     * extraction (see {@link OAuth20TokenExchangeResolution}).
     *
     * @param request  the request
     * @param response the response
     * @return the access token request context
     * @throws Throwable the throwable
     */
    @Override
    protected AccessTokenRequestContext extractRequest(final HttpServletRequest request, final HttpServletResponse response) throws Throwable {
        try {
            return extractTokenExchangeRequest(request, response);
        } finally {
            OAuth20TokenExchangeResolution.end(request);
        }
    }

    private AccessTokenRequestContext extractTokenExchangeRequest(final HttpServletRequest request, final HttpServletResponse response)
            throws Throwable {
        val configurationContext = getConfigurationContext().getObject();

        val requestParameterResolver = configurationContext.getRequestParameterResolver();
        val requestedScopes = requestParameterResolver.resolveRequestScopes(request);
        val userProfile = extractUserProfile(request, response)
            .orElseThrow(() -> new IllegalArgumentException("Authenticated client profile cannot be determined"));
        val requestingClientId = getRequestingClientId(userProfile);
        val requestingRegisteredService = OAuth20TokenExchangeResolution.of(request)
            .registeredService(configurationContext.getServicesManager(), requestingClientId);

        val requestedTokenType = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.REQUESTED_TOKEN_TYPE)
            .orElseGet(OAuth20TokenExchangeTypes.ACCESS_TOKEN::getType);
        val subjectTokenType = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.SUBJECT_TOKEN_TYPE)
            .map(OAuth20TokenExchangeTypes::from)
            .orElseThrow(() -> new IllegalArgumentException("Subject token type cannot be undefined"));
        val resources = requestParameterResolver.resolveRequestedResources(request);
        val targets = new LinkedHashSet<>(requestParameterResolver.resolveRequestedAudience(request));
        targets.addAll(resources);

        val extractedRequest = extractSubjectTokenExchangeRequest(request, response);
        val scopes = extractedRequest.token() instanceof final OAuth20Token token
            ? extractRequestedScopesByToken(requestedScopes, token, request)
            : requestedScopes;
        val subjectClientId = Optional.ofNullable(extractedRequest.registeredService()).map(OAuthRegisteredService::getClientId);
        val exchangeService = requestingRegisteredService == null || subjectClientId.filter(requestingClientId::equals).isPresent()
            ? extractedRequest.service()
            : configurationContext.getAuthenticationBuilder().buildService(requestingRegisteredService, request, false);
        val requesterBoundRequest = new TokenExchangeRequest(extractedRequest.token(), exchangeService,
            requestingRegisteredService, extractedRequest.authentication(), extractedRequest.ticketGrantingTicket());
        val resourceService = resources.stream()
            .findFirst()
            .map(res -> {
                val service = configurationContext.getWebApplicationServiceServiceFactory().createService(res);
                service.getAttributes().put(OAuth20Constants.CLIENT_ID, List.of(requestingClientId));
                return service;
            })
            .orElse(null);

        return AccessTokenRequestContext
            .builder()
            .scopes(scopes)
            .grantType(getGrantType())
            .subjectTokenType(subjectTokenType)
            .requestedTokenType(OAuth20TokenExchangeTypes.from(requestedTokenType))
            .subjectToken(extractedRequest.token())
            .tokenExchangeResource(resourceService)
            .tokenExchangeTargets(targets)
            .resources(resources)
            .service(exchangeService)
            .registeredService(requestingRegisteredService)
            .authentication(extractedRequest.authentication())
            .ticketGrantingTicket(extractedRequest.ticketGrantingTicket())
            .actorToken(getActorTokenAuthentication(request, response, requesterBoundRequest))
            .build();
    }

    /**
     * Extract the token exchange request from the subject token. An access token, as its identifier or as the JWT CAS
     * issued for it, is the subject; see {@link OAuth20Utils#resolveAccessToken}. So is a refresh token, which the
     * validator accepts only from the client it was issued to; see {@link OAuth20Utils#resolveRefreshToken}. The
     * exchanged token stays within the single sign-on session of the subject token, so that it ends with that session. It
     * is issued for the service of the subject token when the requesting client exchanges its own token, and otherwise
     * for a service of the requesting client, as the tokens of other grants are, rather than for the service of another
     * client.
     *
     * @param request  the request
     * @param response the response
     * @return the token exchange request
     * @throws Throwable the throwable
     */
    protected TokenExchangeRequest extractSubjectTokenExchangeRequest(final HttpServletRequest request, final HttpServletResponse response) throws Throwable {
        val configurationContext = getConfigurationContext().getObject();
        val requestParameterResolver = configurationContext.getRequestParameterResolver();
        val subjectTokenType = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.SUBJECT_TOKEN_TYPE)
            .map(OAuth20TokenExchangeTypes::from)
            .orElseThrow();

        val subjectToken = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.SUBJECT_TOKEN)
            .orElseThrow(() -> new IllegalArgumentException("Subject token cannot be undefined"));
        val resolution = OAuth20TokenExchangeResolution.of(request);
        return switch (subjectTokenType) {
            case ACCESS_TOKEN, JWT -> {
                val token = resolution.accessToken(configurationContext.getTicketRegistry(),
                    configurationContext.getAccessTokenJwtBuilder(), subjectToken);
                val registeredService = resolution.registeredService(configurationContext.getServicesManager(), token.getClientId());
                yield new TokenExchangeRequest(token, token.getService(), registeredService,
                    token.getAuthentication(), token.getTicketGrantingTicket());
            }
            case REFRESH_TOKEN -> {
                val token = resolution.refreshToken(configurationContext.getTicketRegistry(),
                    configurationContext.getAccessTokenJwtBuilder(), subjectToken);
                val registeredService = resolution.registeredService(configurationContext.getServicesManager(), token.getClientId());
                yield new TokenExchangeRequest(token, token.getService(), registeredService,
                    token.getAuthentication(), token.getTicketGrantingTicket());
            }
            default -> throw new IllegalArgumentException("Subject token type %s is not supported".formatted(subjectTokenType));
        };
    }

    /**
     * Get the authentication of the actor token, if one is presented. An actor token that is invalid, or that the token
     * exchange policy does not accept, refuses the exchange with {@code invalid_request} (RFC 8693, section 2.2.2):
     * issuing the token without the actor would turn the requested delegation into impersonation of the subject.
     *
     * @param request          the request
     * @param response         the response
     * @param extractedRequest the token exchange request
     * @return the actor authentication, or null when no actor token is presented
     * @throws Throwable the throwable
     */
    protected @Nullable Authentication getActorTokenAuthentication(final HttpServletRequest request, final HttpServletResponse response,
                                                                   final TokenExchangeRequest extractedRequest)
            throws Throwable {
        val configurationContext = getConfigurationContext().getObject();
        val actorToken = configurationContext.getRequestParameterResolver().resolveRequestParameter(request, OAuth20Constants.ACTOR_TOKEN);
        val actorTokenType = configurationContext.getRequestParameterResolver().resolveRequestParameter(request, OAuth20Constants.ACTOR_TOKEN_TYPE)
            .map(OAuth20TokenExchangeTypes::from);
        FunctionUtils.throwIf(actorToken.isPresent() && actorTokenType.isEmpty(),
            () -> new IllegalArgumentException("Actor token type cannot be undefined when actor token is provided"));
        if (actorToken.isPresent()) {
            val actorAuthentication = resolveActorTokenAuthentication(request, response, extractedRequest);
            val tokenExchangePolicy = extractedRequest.registeredService() != null ? extractedRequest.registeredService().getTokenExchangePolicy() : null;
            if (tokenExchangePolicy == null || tokenExchangePolicy.canSubjectTokenActAs(extractedRequest.authentication(),
                actorAuthentication, actorTokenType.map(OAuth20TokenExchangeTypes::getType).orElse(null))) {
                return actorAuthentication;
            }
            throw new OAuth20InvalidRequestException("Actor token is not allowed by the token exchange policy of client %s"
                .formatted(extractedRequest.registeredService().getClientId()));
        }
        return null;
    }

    private Authentication resolveActorTokenAuthentication(final HttpServletRequest request, final HttpServletResponse response,
                                                           final TokenExchangeRequest extractedRequest)
            throws Throwable {
        try {
            return extractActorTokenAuthentication(request, response, extractedRequest);
        } catch (final OAuth20InvalidRequestException e) {
            throw e;
        } catch (final Exception e) {
            throw new OAuth20InvalidRequestException("Actor token is invalid: %s".formatted(e.getMessage()), e);
        }
    }

    protected Authentication extractActorTokenAuthentication(final HttpServletRequest request, final HttpServletResponse response,
                                                             final TokenExchangeRequest extractedRequest)
            throws Throwable {
        val configurationContext = getConfigurationContext().getObject();
        val actorToken = configurationContext.getRequestParameterResolver()
            .resolveRequestParameter(request, OAuth20Constants.ACTOR_TOKEN).orElseThrow();
        val actorTokenType = configurationContext.getRequestParameterResolver()
            .resolveRequestParameter(request, OAuth20Constants.ACTOR_TOKEN_TYPE)
            .map(OAuth20TokenExchangeTypes::from)
            .orElseThrow();
        return buildActorTokenAuthentication(request, response, actorTokenType, actorToken);
    }

    /**
     * Build the actor authentication. An access token, as its identifier or as the JWT CAS issued for it, acts with the
     * authentication it was issued for, along with the client it was issued to, which the actor claim names; see
     * {@link OAuth20Utils#resolveAccessToken}.
     *
     * @param request        the request
     * @param response       the response
     * @param actorTokenType the actor token type
     * @param actorToken     the actor token
     * @return the authentication
     * @throws Throwable the throwable
     */
    protected Authentication buildActorTokenAuthentication(final HttpServletRequest request, final HttpServletResponse response,
                                                           final OAuth20TokenExchangeTypes actorTokenType,
                                                           final String actorToken)
            throws Throwable {
        val configurationContext = getConfigurationContext().getObject();
        return switch (actorTokenType) {
            case ACCESS_TOKEN, JWT -> {
                val accessToken = OAuth20TokenExchangeResolution.of(request)
                    .accessToken(configurationContext.getTicketRegistry(), configurationContext.getAccessTokenJwtBuilder(), actorToken);
                yield DefaultAuthenticationBuilder.newInstance(Objects.requireNonNull(accessToken.getAuthentication()))
                    .addAttribute(OAuth20Constants.CLIENT_ID, accessToken.getClientId())
                    .build();
            }
            default -> throw new IllegalArgumentException("Actor token type %s is not supported".formatted(actorTokenType));
        };
    }

    protected String getRequestingClientId(final OAuth20UserProfile userProfile) {
        return Objects.requireNonNull(StringUtils.defaultIfBlank(
            OAuth20Utils.getClientIdFromAuthenticatedProfile(userProfile), userProfile.getId()));
    }

    public record TokenExchangeRequest(Serializable token, Service service,
        OAuthRegisteredService registeredService, Authentication authentication,
        @Nullable Ticket ticketGrantingTicket) {
    }
}
