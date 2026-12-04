package org.apereo.cas.support.oauth.web.endpoints;

import module java.base;
import org.apereo.cas.audit.AuditableContext;
import org.apereo.cas.authentication.Authentication;
import org.apereo.cas.authentication.CoreAuthenticationUtils;
import org.apereo.cas.authentication.DefaultAuthenticationBuilder;
import org.apereo.cas.authentication.PreventedException;
import org.apereo.cas.authentication.principal.Principal;
import org.apereo.cas.authentication.principal.Service;
import org.apereo.cas.services.RegisteredServiceAccessStrategyUtils;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.events.OAuth20AuthorizationRequestEvent;
import org.apereo.cas.support.oauth.events.OAuth20AuthorizationResponseEvent;
import org.apereo.cas.support.oauth.profile.OAuth20UserProfile;
import org.apereo.cas.support.oauth.services.OAuthRegisteredService;
import org.apereo.cas.support.oauth.util.OAuth20Utils;
import org.apereo.cas.support.oauth.web.response.OAuth20AuthorizationRequest;
import org.apereo.cas.support.oauth.web.response.accesstoken.ext.AccessTokenRequestContext;
import org.apereo.cas.support.oauth.web.response.callback.OAuth20AuthorizationResponseBuilder;
import org.apereo.cas.ticket.TicketGrantingTicket;
import org.apereo.cas.util.CollectionUtils;
import org.apereo.cas.util.JsonUtils;
import org.apereo.cas.util.LoggingUtils;
import org.apereo.cas.util.http.HttpRequestUtils;
import org.apereo.cas.util.spring.beans.BeanSupplier;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.apache.commons.lang3.StringUtils;
import org.apereo.inspektr.common.web.ClientInfoHolder;
import org.jooq.lambda.Unchecked;
import org.jspecify.annotations.Nullable;
import org.springframework.core.OrderComparator;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.servlet.ModelAndView;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * This controller is in charge of responding to the authorize call in OAuth v2 protocol.
 * When the request is valid, this endpoint is protected by a CAS authentication.
 * It returns an OAuth code or directly an access token.
 *
 * @author Jerome Leleu
 * @since 3.5.0
 */
@Slf4j
@Tag(name = "OAuth")
public class OAuth20AuthorizeEndpointController<T extends OAuth20ConfigurationContext> extends BaseOAuth20Controller<T> {
    public OAuth20AuthorizeEndpointController(final T oAuthConfigurationContext) {
        super(oAuthConfigurationContext);
    }

    private static Optional<OAuth20AuthorizationRequest.OAuth20AuthorizationRequestBuilder> toAuthorizationRequest(
        final OAuthRegisteredService registeredService,
        final HttpServletRequest request, final HttpServletResponse response, final Service service,
        final Authentication authentication,
        final OAuth20AuthorizationResponseBuilder builder) {
        return builder.toAuthorizationRequest(request, response, authentication, service, registeredService);
    }

    /**
     * Handle request via GET.
     *
     * @param request  the request
     * @param response the response
     * @return the model and view
     * @throws Throwable the throwable
     */
    @GetMapping(path = OAuth20Constants.BASE_OAUTH20_URL + '/' + OAuth20Constants.AUTHORIZE_URL)
    @Operation(summary = "Handle OAuth authorization request")
    public @Nullable ModelAndView handleRequest(final HttpServletRequest request,
                                                final HttpServletResponse response)
            throws Throwable {
        val requestParameterResolver = getConfigurationContext().getRequestParameterResolver();

        val prompts = requestParameterResolver.resolveSupportedPromptValues(request);
        val requestedPrompt = requestParameterResolver.resolveRequestedPromptValues(request);
        if (!requestedPrompt.isEmpty() && !requestedPrompt.equals(prompts)) {
            return OAuth20Utils.writeError(response, OAuth20Constants.INVALID_REQUEST, "Unsupported prompt parameter value");
        }
        ensureSessionReplicationIsAutoconfiguredIfNeedBe(request);

        if (request.getAttribute(OAuth20Constants.ERROR) != null) {
            val mv = getConfigurationContext().getOauthInvalidAuthorizationResponseBuilder().build(request);
            if (!mv.isEmpty() && mv.hasView()) {
                return mv;
            }
        }

        val clientId = requestParameterResolver
            .resolveRequestParameter(request, OAuth20Constants.CLIENT_ID)
            .map(String::valueOf)
            .orElse(StringUtils.EMPTY);
        val registeredService = getRegisteredServiceByClientId(clientId);
        val clientService = getConfigurationContext().getWebApplicationServiceServiceFactory().createService(clientId);
        RegisteredServiceAccessStrategyUtils.ensureServiceAccessIsAllowed(clientService, registeredService);
        if (LoggingUtils.isProtocolMessageLoggerEnabled()) {
            val redirectUri = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.REDIRECT_URI).orElse(StringUtils.EMPTY);
            val responseType = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.RESPONSE_TYPE).orElse(StringUtils.EMPTY);
            val scopes = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.SCOPE).orElse(StringUtils.EMPTY);
            val state = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.STATE).orElse(StringUtils.EMPTY);
            val protocolContext = Map.of("Registered Service", registeredService.getName(), "Client ID", clientId, "State", state,
                "Redirect URI", redirectUri, "Response Type", responseType, "Scopes", scopes);
            LoggingUtils.protocolMessage("OAuth/OpenID Connect Authorization Request", protocolContext);
            configurationContext.getApplicationContext().publishEvent(
                new OAuth20AuthorizationRequestEvent(this, ClientInfoHolder.getClientInfo(), protocolContext));
        }

        if (isRequestAuthenticated(request, response, registeredService)) {
            val mv = getConfigurationContext().getConsentApprovalViewResolver().resolve(request, response, registeredService);
            if (mv != null && !mv.isEmpty() && mv.hasView()) {
                LOGGER.debug("Redirecting to consent-approval view with model [{}]", mv.getModel());
                return mv;
            }
        }

        return redirectToCallbackRedirectUrl(registeredService, request, response);
    }

    /**
     * Handle request post.
     *
     * @param request  the request
     * @param response the response
     * @return the model and view
     * @throws Throwable the throwable
     */
    @PostMapping(path = OAuth20Constants.BASE_OAUTH20_URL + '/' + OAuth20Constants.AUTHORIZE_URL)
    @Operation(summary = "Handle OAuth authorization request")
    public ModelAndView handleRequestPost(final HttpServletRequest request, final HttpServletResponse response) throws Throwable {
        return handleRequest(request, response);
    }

    /**
     * Build the principal whose attributes the access strategy of the service evaluates. As when CAS grants service
     * tickets, the attributes of the principal are merged with those of the CAS authentication: the authentication of
     * the single sign-on session the profile was validated from, or the authentication attributes of the profile when
     * that session is not found (stateless authentication). Strategies that look at authentication attributes such as
     * {@code clientIpAddress} see them here as they do for CAS services. The attributes that the OAuth authentication
     * records from request parameters, such as {@code state} or {@code nonce}, are left out, since the caller controls them.
     *
     * @param profile        the authenticated profile
     * @param authentication the OAuth authentication built from the profile
     * @return the principal
     * @throws Throwable the throwable
     */
    protected Principal buildAccessStrategyPrincipal(final OAuth20UserProfile profile,
                                                     final Authentication authentication)
            throws Throwable {
        val authenticationAttributes = Optional.ofNullable(profile.getAttribute(TicketGrantingTicket.class.getName()))
            .map(ticketId -> getConfigurationContext().getTicketRegistry().getTicket(ticketId.toString()))
            .filter(TicketGrantingTicket.class::isInstance)
            .map(TicketGrantingTicket.class::cast)
            .map(TicketGrantingTicket::getRoot)
            .map(TicketGrantingTicket::getAuthentication)
            .map(Authentication::getAttributes)
            .orElseGet(() -> CollectionUtils.toMultiValuedMap(profile.getAuthenticationAttributes()));
        val principal = authentication.getPrincipal();
        val attributes = CoreAuthenticationUtils.mergeAttributes(principal.getAttributes(), authenticationAttributes);
        return getConfigurationContext().getPrincipalFactory().createPrincipal(principal.getId(), attributes);
    }

    protected @Nullable ModelAndView redirectToCallbackRedirectUrl(final OAuthRegisteredService registeredService,
                                                                   final HttpServletRequest request,
                                                                   final HttpServletResponse response)
            throws Throwable {
        val profile = verifyAndReturnAuthenticatedProfile(request, response);
        val service = getConfigurationContext().getAuthenticationBuilder()
            .buildService(registeredService, request, false);
        LOGGER.trace("Created service [{}] based on registered service [{}]", service, registeredService);

        val authentication = bindProofOfPossessionKey(request, getConfigurationContext().getAuthenticationBuilder()
            .build(profile, registeredService, request, service));
        LOGGER.trace("Created OAuth authentication [{}] for service [{}]", authentication, service);

        try {
            val audit = AuditableContext.builder()
                .service(service)
                .registeredService(registeredService)
                .principal(buildAccessStrategyPrincipal(profile, authentication))
                .build();
            val accessResult = getConfigurationContext().getRegisteredServiceAccessStrategyEnforcer().execute(audit);
            accessResult.throwExceptionIfNeeded();

            val modelAndView = buildAuthorizationForRequest(registeredService, request, response, service, authentication);
            return Optional.ofNullable(modelAndView)
                .filter(ModelAndView::hasView)
                .orElseGet(() -> {
                    LOGGER.trace("No explicit view was defined as part of the authorization response");
                    return null;
                });
        } catch (final Throwable e) {
            LoggingUtils.error(LOGGER, e);
            return OAuth20Utils.produceUnauthorizedErrorView(HttpStatus.FORBIDDEN);
        }
    }

    /**
     * Bind the authorization request to a DPoP key (RFC 9449, section 10): the {@code dpop_jkt} thumbprint, or the key of a
     * verified DPoP proof that came with a pushed authorization request, is kept as an authentication attribute and travels
     * with the authorization code, whose token request must then carry a DPoP proof made with that key.
     *
     * @param request        the request
     * @param authentication the authentication of the authorization request
     * @return the authentication, with the thumbprint when one was given
     */
    protected Authentication bindProofOfPossessionKey(final HttpServletRequest request, final Authentication authentication) {
        val requestParameterResolver = getConfigurationContext().getRequestParameterResolver();
        final Optional<String> thumbprint = Optional.ofNullable(request.getAttribute(OAuth20Constants.DPOP_JKT)).map(Object::toString)
            .or(() -> requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.DPOP_JKT).map(String::valueOf));
        return thumbprint
            .filter(StringUtils::isNotBlank)
            .map(value -> DefaultAuthenticationBuilder.newInstance(authentication)
                .addAttribute(OAuth20Constants.DPOP_JKT, value)
                .build())
            .orElse(authentication);
    }

    private OAuth20UserProfile verifyAndReturnAuthenticatedProfile(final HttpServletRequest request, final HttpServletResponse response) {
        val casProperties = getConfigurationContext().getCasProperties();
        return OAuth20Utils.findAuthenticatedUserProfile(request, response, getConfigurationContext().getSessionStore())
            .orElseThrow(() -> new IllegalArgumentException(
                """
                CAS is unable to locate authentication profile for this request: %s. The authentication request is expected
                to have been verified with an authentication attempt, and yet there is no record of an authentication event.
                This issue is typically the result of CAS misconfiguration. Please examine your CAS setup and review your
                OpenID Connect configuration. Your OpenID Connect issuer is defined as %s, and your CAS server name is %s.
                """
                .strip()
                .formatted(
                    HttpRequestUtils.getFullRequestUrl(request),
                    casProperties.getAuthn().getOidc().getCore().getIssuer(),
                    casProperties.getServer().getPrefix())));
    }

    protected ModelAndView buildAuthorizationForRequest(
        final OAuthRegisteredService registeredService,
        final HttpServletRequest request, final HttpServletResponse response, final Service service,
        final Authentication authentication) {

        val registeredBuilders = getConfigurationContext().getOauthAuthorizationResponseBuilders().getObject();

        val authzRequest = registeredBuilders
            .stream()
            .filter(BeanSupplier::isNotProxy)
            .sorted(OrderComparator.INSTANCE)
            .map(builder -> toAuthorizationRequest(registeredService, request, response, service, authentication, builder))
            .filter(Objects::nonNull)
            .filter(Optional::isPresent)
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Unable to build authorization request"))
            .orElseThrow()
            .build();

        val requested = Optional.ofNullable(authzRequest.getAccessTokenRequest())
            .orElseGet(Unchecked.supplier(() -> prepareAccessTokenRequestContext(authzRequest,
                registeredService, request, response, service, authentication)));
        val payload = requested.withScopes(narrowRequestedScopes(registeredService, requested.getScopes()));

        val result = registeredBuilders
            .stream()
            .filter(BeanSupplier::isNotProxy)
            .sorted(OrderComparator.INSTANCE)
            .filter(builder -> builder.supports(authzRequest))
            .findFirst()
            .map(Unchecked.function(builder -> {
                if (authzRequest.isSingleSignOnSessionRequired() && payload.getTicketGrantingTicket() == null
                    && !OAuth20Utils.isStatelessAuthentication(payload.getUserProfile())) {
                    val message = String.format("Missing ticket-granting-ticket for client id [%s] and service [%s]",
                        authzRequest.getClientId(), registeredService.getName());
                    LOGGER.error(message);
                    return OAuth20Utils.produceErrorView(new PreventedException(message));
                }
                return builder.build(payload);
            }))
            .orElseGet(() -> OAuth20Utils.produceErrorView(new PreventedException("Could not build the callback response")));

        if (LoggingUtils.isProtocolMessageLoggerEnabled()) {
            val protocolContext = Map.<String, Object>of("Service", service.getId(), "Client ID", payload.getClientId(),
                "Response Mode", payload.getResponseMode(), "Response Type", payload.getResponseType(),
                "Redirect URI", payload.getRedirectUri());
            LoggingUtils.protocolMessage("OAuth/OpenID Connect Authorization Response",
                protocolContext,
                result.getModel().isEmpty() ? StringUtils.EMPTY : JsonUtils.render(result.getModel()));
            configurationContext.getApplicationContext().publishEvent(
                new OAuth20AuthorizationResponseEvent(this, ClientInfoHolder.getClientInfo(), protocolContext));
        }
        return result;
    }

    /**
     * The requested scopes that the authorization may grant to the application: all of them, except the client
     * registration and client configuration scopes the application is not registered with. OpenID Connect clients can
     * also be authorized here, and those scopes would let them register or manage clients.
     *
     * @param registeredService the registered service
     * @param scopes            the requested scopes
     * @return the scopes to grant
     */
    protected Set<String> narrowRequestedScopes(final OAuthRegisteredService registeredService, final Set<String> scopes) {
        return OAuth20Utils.withoutUnregisteredClientRegistrationScopes(registeredService, scopes);
    }

    protected AccessTokenRequestContext prepareAccessTokenRequestContext(
        final OAuth20AuthorizationRequest authzRequest,
        final OAuthRegisteredService registeredService,
        final HttpServletRequest request,
        final HttpServletResponse response,
        final Service service,
        final Authentication authentication)
            throws Exception {

        var payloadBuilder = AccessTokenRequestContext.builder();
        if (authzRequest.isSingleSignOnSessionRequired()) {
            val tgt = getConfigurationContext().fetchTicketGrantingTicketFrom(request, response);
            payloadBuilder = payloadBuilder.ticketGrantingTicket(tgt);
        }
        val requestParameterResolver = getConfigurationContext().getRequestParameterResolver();
        val redirectUri = requestParameterResolver
            .resolveRequestParameter(request, OAuth20Constants.REDIRECT_URI)
            .map(String::valueOf)
            .orElse(StringUtils.EMPTY);
        val grantType = Optional.ofNullable(request.getParameter(OAuth20Constants.GRANT_TYPE))
            .map(String::valueOf)
            .orElseGet(OAuth20GrantTypes.AUTHORIZATION_CODE::getType)
            .toUpperCase(Locale.ENGLISH);
        val scopes = requestParameterResolver.resolveRequestScopes(request);
        val resources = requestParameterResolver.resolveRequestedResources(request);
        val codeChallenge = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.CODE_CHALLENGE)
            .map(String::valueOf).orElse(StringUtils.EMPTY);

        val challengeMethodsSupported = getConfigurationContext().getCasProperties().getAuthn().getOidc().getDiscovery().getCodeChallengeMethodsSupported();
        val codeChallengeMethod = requestParameterResolver.resolveRequestParameter(request, OAuth20Constants.CODE_CHALLENGE_METHOD)
            .map(String::valueOf)
            .filter(challengeMethodsSupported::contains)
            .orElse(StringUtils.EMPTY)
            .toUpperCase(Locale.ENGLISH);

        val userProfile = OAuth20Utils.getAuthenticatedUserProfile(request, response, getConfigurationContext().getSessionStore());
        val claims = requestParameterResolver.resolveRequestClaims(request);
        val holder = payloadBuilder
            .service(service)
            .authentication(authentication)
            .registeredService(registeredService)
            .grantType(requestParameterResolver.resolveGrantType(request))
            .responseType(requestParameterResolver.resolveResponseType(request))
            .codeChallenge(codeChallenge)
            .codeChallengeMethod(codeChallengeMethod)
            .scopes(scopes)
            .resources(resources)
            .clientId(authzRequest.getClientId())
            .redirectUri(redirectUri)
            .userProfile(userProfile)
            .claims(claims)
            .responseMode(requestParameterResolver.resolveResponseModeType(request))
            .authorizationDetails(authzRequest.getAuthorizationDetails())
            .issuerState(authzRequest.getIssuerState())
            .build();
        request.getParameterMap()
            .keySet()
            .forEach(key -> Optional.ofNullable(request.getParameter(key)).ifPresent(value -> holder.getParameters().put(key, value)));
        LOGGER.debug("Building authorization response for grant type [{}] with scopes [{}] for client id [{}]",
            grantType, scopes, authzRequest.getClientId());
        return holder;
    }
    
}
