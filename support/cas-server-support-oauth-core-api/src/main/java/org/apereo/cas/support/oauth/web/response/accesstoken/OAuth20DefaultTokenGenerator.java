package org.apereo.cas.support.oauth.web.response.accesstoken;

import module java.base;
import org.apereo.cas.authentication.Authentication;
import org.apereo.cas.authentication.AuthenticationBuilder;
import org.apereo.cas.authentication.AuthenticationHandler;
import org.apereo.cas.authentication.AuthenticationManager;
import org.apereo.cas.authentication.Credential;
import org.apereo.cas.authentication.DefaultAuthenticationBuilder;
import org.apereo.cas.authentication.credential.BasicIdentifiableCredential;
import org.apereo.cas.authentication.principal.NullPrincipal;
import org.apereo.cas.authentication.principal.PrincipalResolver;
import org.apereo.cas.authentication.principal.Service;
import org.apereo.cas.configuration.CasConfigurationProperties;
import org.apereo.cas.configuration.support.Beans;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.OAuth20TokenExchangeTypes;
import org.apereo.cas.support.oauth.profile.OAuth20ProfileScopeToAttributesFilter;
import org.apereo.cas.support.oauth.services.OAuthRegisteredService;
import org.apereo.cas.support.oauth.services.RegisteredServiceOAuthTokenExchangePolicy;
import org.apereo.cas.support.oauth.util.OAuth20Utils;
import org.apereo.cas.support.oauth.validator.token.OAuth20ExpiredTokenException;
import org.apereo.cas.support.oauth.validator.token.device.InvalidOAuth20DeviceTokenException;
import org.apereo.cas.support.oauth.validator.token.device.ThrottledOAuth20DeviceUserCodeApprovalException;
import org.apereo.cas.support.oauth.validator.token.device.UnapprovedOAuth20DeviceUserCodeException;
import org.apereo.cas.support.oauth.web.response.accesstoken.ext.AccessTokenRequestContext;
import org.apereo.cas.ticket.AuthenticationAwareTicket;
import org.apereo.cas.ticket.ExpirationPolicy;
import org.apereo.cas.ticket.InvalidTicketException;
import org.apereo.cas.ticket.OAuth20Token;
import org.apereo.cas.ticket.Ticket;
import org.apereo.cas.ticket.TicketFactory;
import org.apereo.cas.ticket.TransientSessionTicket;
import org.apereo.cas.ticket.TransientSessionTicketFactory;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessToken;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessTokenExpirationPolicy;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessTokenFactory;
import org.apereo.cas.ticket.device.OAuth20DeviceToken;
import org.apereo.cas.ticket.device.OAuth20DeviceTokenFactory;
import org.apereo.cas.ticket.device.OAuth20DeviceUserCode;
import org.apereo.cas.ticket.device.OAuth20DeviceUserCodeFactory;
import org.apereo.cas.ticket.expiration.FixedInstantExpirationPolicy;
import org.apereo.cas.ticket.refreshtoken.OAuth20RefreshToken;
import org.apereo.cas.ticket.refreshtoken.OAuth20RefreshTokenExpirationPolicy;
import org.apereo.cas.ticket.refreshtoken.OAuth20RefreshTokenFactory;
import org.apereo.cas.ticket.refreshtoken.OAuth20RefreshTokenStandaloneExpirationPolicy;
import org.apereo.cas.ticket.registry.TicketRegistry;
import org.apereo.cas.util.CollectionUtils;
import org.apereo.cas.util.LoggingUtils;
import org.apereo.cas.util.function.FunctionUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.apache.commons.lang3.StringUtils;
import org.jooq.lambda.Unchecked;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;

/**
 * This is {@link OAuth20DefaultTokenGenerator}.
 *
 * @author Misagh Moayyed
 * @since 5.2.0
 */
@Slf4j
@RequiredArgsConstructor
public class OAuth20DefaultTokenGenerator implements OAuth20TokenGenerator {
    protected final TicketFactory ticketFactory;

    protected final TicketRegistry ticketRegistry;

    protected final PrincipalResolver principalResolver;

    protected final OAuth20ProfileScopeToAttributesFilter profileScopeToAttributesFilter;

    protected final ConfigurableApplicationContext applicationContext;

    protected final CasConfigurationProperties casProperties;

    private static OAuth20TokenGeneratedResult generateAccessTokenResult(
        final AccessTokenRequestContext tokenRequestContext,
        final AccessAndRefreshTokens accessAndRefreshTokens) {
        return OAuth20TokenGeneratedResult
            .builder()
            .registeredService(tokenRequestContext.getRegisteredService())
            .accessToken(accessAndRefreshTokens.accessToken())
            .refreshToken(accessAndRefreshTokens.refreshToken())
            .grantType(tokenRequestContext.getGrantType())
            .responseType(tokenRequestContext.getResponseType())
            .token(tokenRequestContext.getToken())
            .build();
    }

    @Override
    public OAuth20TokenGeneratedResult generate(final AccessTokenRequestContext tokenRequestContext) throws Throwable {
        if (OAuth20ResponseTypes.DEVICE_CODE == tokenRequestContext.getResponseType()) {
            return generateAccessTokenOAuthDeviceCodeResponseType(tokenRequestContext);
        }
        val accessAndRefreshTokens = generateAccessTokenOAuthGrantTypes(tokenRequestContext);
        return generateAccessTokenResult(tokenRequestContext, accessAndRefreshTokens);
    }

    protected OAuth20TokenGeneratedResult generateAccessTokenOAuthDeviceCodeResponseType(
        final AccessTokenRequestContext tokenRequestContext)
            throws Throwable {
        val deviceCode = tokenRequestContext.getDeviceCode();

        if (StringUtils.isNotBlank(deviceCode)) {
            val deviceCodeTicket = getDeviceTokenFromTicketRegistry(deviceCode);
            val registeredService = Objects.requireNonNull(tokenRequestContext.getRegisteredService());
            val deviceClientId = StringUtils.defaultIfBlank(deviceCodeTicket.getClientId(), deviceCodeTicket.getService().getId());
            if (!Objects.equals(deviceClientId, registeredService.getClientId())) {
                LOGGER.warn("Device code [{}] does not belong to client [{}]", deviceCode, registeredService.getClientId());
                throw new InvalidOAuth20DeviceTokenException(deviceCode);
            }
            val deviceUserCode = getDeviceUserCodeFromRegistry(deviceCodeTicket);

            if (deviceUserCode.isUserCodeApproved()) {
                LOGGER.debug("Provided user code [{}] linked to device code [{}] is approved", deviceCodeTicket.getId(), deviceCode);
                if (ticketRegistry.deleteTicket(deviceCodeTicket) == 0) {
                    LOGGER.warn("Device code [{}] was already redeemed by another token request", deviceCode);
                    throw new InvalidOAuth20DeviceTokenException(deviceCode);
                }

                val deviceResult = AccessTokenRequestContext
                    .builder()
                    .service(tokenRequestContext.getService())
                    .authentication(deviceUserCode.getAuthentication())
                    .registeredService(tokenRequestContext.getRegisteredService())
                    .ticketGrantingTicket(tokenRequestContext.getTicketGrantingTicket())
                    .grantType(tokenRequestContext.getGrantType())
                    .scopes(deviceCodeTicket.getScopes())
                    .resources(deviceCodeTicket.getResources())
                    .responseType(tokenRequestContext.getResponseType())
                    .generateRefreshToken(tokenRequestContext.getRegisteredService() != null && tokenRequestContext.isGenerateRefreshToken())
                    .dpop(tokenRequestContext.getDpop())
                    .dpopConfirmation(tokenRequestContext.getDpopConfirmation())
                    .x509CertificateDigest(tokenRequestContext.getX509CertificateDigest())
                    .build();

                val ticketPair = generateAccessTokenOAuthGrantTypes(deviceResult);
                return generateAccessTokenResult(deviceResult, ticketPair);
            }

            if (deviceCodeTicket.getLastTimeUsed() != null) {
                val interval = Beans.newDuration(casProperties.getAuthn().getOauth().getDeviceToken().getRefreshInterval()).toSeconds();
                val shouldSlowDown = deviceCodeTicket.getLastTimeUsed().plusSeconds(interval)
                    .isAfter(ZonedDateTime.now(ZoneOffset.UTC));
                if (shouldSlowDown) {
                    LOGGER.error("Request for user code approval is greater than the configured refresh interval of [{}] second(s)", interval);
                    throw new ThrottledOAuth20DeviceUserCodeApprovalException(deviceCodeTicket.getId());
                }
            }
            deviceCodeTicket.update();
            ticketRegistry.updateTicket(deviceCodeTicket);
            LOGGER.error("Provided user code [{}] linked to device code [{}] is NOT approved yet", deviceCodeTicket.getId(), deviceCode);
            throw new UnapprovedOAuth20DeviceUserCodeException(deviceCodeTicket.getId());
        }

        val deviceTokens = createDeviceTokensInTicketRegistry(tokenRequestContext);
        return OAuth20TokenGeneratedResult
            .builder()
            .responseType(tokenRequestContext.getResponseType())
            .registeredService(tokenRequestContext.getRegisteredService())
            .deviceCode(deviceTokens.deviceCode().getId())
            .userCode(deviceTokens.userCode().getId())
            .build();
    }

    protected AuthenticationBuilder prepareAuthentication(final AccessTokenRequestContext tokenRequestContext) {
        val ticketGrantingTicket = tokenRequestContext.getTicketGrantingTicket();
        var existingAuthn = tokenRequestContext.getAuthentication();
        if (existingAuthn == null && ticketGrantingTicket instanceof final AuthenticationAwareTicket aat) {
            existingAuthn = aat.getAuthentication();
        }
        val authnBuilder = DefaultAuthenticationBuilder
            .newInstance(existingAuthn)
            .setAuthenticationDate(ZonedDateTime.now(ZoneOffset.UTC))
            .addAttribute(OAuth20Constants.GRANT_TYPE, tokenRequestContext.getGrantType().getType())
            .addAttribute(OAuth20Constants.SCOPE, tokenRequestContext.getScopes());

        val requestedClaims = tokenRequestContext.getClaims().getOrDefault(OAuth20Constants.CLAIMS_USERINFO, new HashMap<>());
        requestedClaims.forEach(authnBuilder::addAttribute);
        return bindProofOfPossession(authnBuilder, tokenRequestContext);
    }

    /**
     * Bind the token to the DPoP key or the client certificate the request proved possession of (RFC 9449, RFC 8705).
     *
     * @param authnBuilder        the authentication builder
     * @param tokenRequestContext the token request context
     * @return the authentication builder
     */
    protected AuthenticationBuilder bindProofOfPossession(final AuthenticationBuilder authnBuilder,
                                                          final AccessTokenRequestContext tokenRequestContext) {
        FunctionUtils.doIfNotNull(tokenRequestContext.getDpop(),
            _ -> authnBuilder.addAttribute(OAuth20Constants.DPOP, tokenRequestContext.getDpop()));
        FunctionUtils.doIfNotNull(tokenRequestContext.getDpopConfirmation(),
            _ -> authnBuilder.addAttribute(OAuth20Constants.DPOP_CONFIRMATION, tokenRequestContext.getDpopConfirmation()));
        FunctionUtils.doIfNotNull(tokenRequestContext.getX509CertificateDigest(),
            _ -> authnBuilder.addAttribute(OAuth20Constants.X509_CERTIFICATE_DIGEST, tokenRequestContext.getX509CertificateDigest()));
        return authnBuilder;
    }

    protected AccessAndRefreshTokens generateAccessTokenOAuthGrantTypes(final AccessTokenRequestContext tokenRequestContext)
            throws Throwable {
        LOGGER.debug("Creating access token for [{}]", tokenRequestContext.getService());

        if (tokenRequestContext.getGrantType() == OAuth20GrantTypes.TOKEN_EXCHANGE) {
            return generateAccessTokenForTokenExchange(tokenRequestContext);
        }

        consumeOAuthCode(tokenRequestContext);
        consumeRefreshToken(tokenRequestContext);
        val authentication = finalizeAuthentication(tokenRequestContext, prepareAuthentication(tokenRequestContext));
        LOGGER.debug("Creating access token for [{}]", tokenRequestContext);
        val accessToken = createAccessToken(tokenRequestContext, authentication);
        val addedAccessToken = addAccessToken(tokenRequestContext, accessToken);
        val refreshToken = FunctionUtils.doIf(tokenRequestContext.isGenerateRefreshToken(),
            Unchecked.supplier(() -> generateRefreshToken(tokenRequestContext, accessToken.getId())),
            () -> {
                LOGGER.debug("Service [{}] is not able/allowed to receive refresh tokens", tokenRequestContext.getService());
                return null;
            }).get();
        if (isAccessTokenStored(tokenRequestContext, accessToken) || isCodeTokenConsumed(tokenRequestContext) || refreshToken != null) {
            updateTicketGrantingTicket(tokenRequestContext.getTicketGrantingTicket());
        }
        recordTokensIssuedFromCode(tokenRequestContext, isAccessTokenStored(tokenRequestContext, accessToken) ? accessToken : null, refreshToken);
        return new AccessAndRefreshTokens(addedAccessToken, refreshToken);
    }

    /*
     * The code is removed once redeemed, so a record of the tokens issued from it is kept for a while; if the code is
     * presented again, those tokens are revoked (RFC 6749, section 4.1.2) without searching the registry for them. The
     * record names no service, so it is never counted among the tickets of the application, as the maximum number of
     * active access tokens counts them.
     */
    private void recordTokensIssuedFromCode(final AccessTokenRequestContext tokenRequestContext,
                                            @Nullable final Ticket accessToken,
                                            @Nullable final Ticket refreshToken)
            throws Throwable {
        if (!isCodeTokenConsumed(tokenRequestContext) || !casProperties.getAuthn().getOauth().getCode().isRemoveRelatedAccessTokens()) {
            return;
        }
        val tokens = new ArrayList<String>();
        if (accessToken != null) {
            tokens.add(accessToken.getId());
        }
        if (refreshToken != null) {
            tokens.add(refreshToken.getId());
        }
        if (!tokens.isEmpty()) {
            val recordId = OAuth20Utils.getRedeemedCodeTicketId(tokenRequestContext.getToken().getId());
            if (ticketRegistry.getTicket(recordId) instanceof final TransientSessionTicket existingRecord) {
                val recorded = new ArrayList<String>();
                Objects.requireNonNullElseGet(existingRecord.getProperty(OAuth20Utils.REDEEMED_CODE_TOKENS, List.class), List::of)
                    .forEach(token -> recorded.add(token.toString()));
                recorded.addAll(tokens);
                existingRecord.putProperty(OAuth20Utils.REDEEMED_CODE_TOKENS, recorded);
                ticketRegistry.updateTicket(existingRecord);
            } else {
                val factory = (TransientSessionTicketFactory) ticketFactory.get(TransientSessionTicket.class);
                val properties = new HashMap<String, Serializable>();
                properties.put(OAuth20Utils.REDEEMED_CODE_TOKENS, tokens);
                ticketRegistry.addTicket(factory.create(recordId, properties));
            }
        }
    }

    /*
     * Revoking a subject token revokes the tokens exchanged from it (OAuth20Utils.revokeToken). They are recorded under the
     * subject token, so that they are found without searching the registry, in a record that lasts as long as the
     * latest of them, which is no longer than the subject token. The record names no service, so it is never counted
     * among the tickets of an application, as the maximum number of active access tokens counts them. A subject that is
     * not an access token kept by CAS, as the ID token of native SSO, records nothing.
     */
    private void recordTokensExchangedFromSubject(final AccessTokenRequestContext tokenRequestContext,
                                                  final OAuth20AccessToken subjectToken,
                                                  @Nullable final Ticket accessToken,
                                                  @Nullable final Ticket refreshToken)
            throws Throwable {
        val subjectTokenType = tokenRequestContext.getSubjectTokenType();
        val exchangedTokens = Stream.of(accessToken, refreshToken).filter(Objects::nonNull).toList();
        if ((subjectTokenType != OAuth20TokenExchangeTypes.ACCESS_TOKEN && subjectTokenType != OAuth20TokenExchangeTypes.JWT)
            || exchangedTokens.isEmpty()) {
            return;
        }
        val recordId = OAuth20Utils.getExchangedTokensTicketId(subjectToken.getId());
        val recorded = new ArrayList<String>();
        val expirationTimes = new ArrayList<ZonedDateTime>();
        val existingRecord = ticketRegistry.getTicket(recordId) instanceof final TransientSessionTicket ticket ? ticket : null;
        if (existingRecord != null) {
            Objects.requireNonNullElseGet(existingRecord.getProperty(OAuth20Utils.EXCHANGED_TOKENS, List.class), List::of)
                .forEach(token -> recorded.add(token.toString()));
            FunctionUtils.doIfNotNull(existingRecord.getExpirationPolicy().toMaximumExpirationTime(existingRecord), expirationTimes::add);
        }
        exchangedTokens.forEach(token -> {
            recorded.add(token.getId());
            FunctionUtils.doIfNotNull(token.getExpirationPolicy().toMaximumExpirationTime(token), expirationTimes::add);
        });
        val expirationPolicy = expirationTimes
            .stream()
            .max(Comparator.naturalOrder())
            .map(time -> new FixedInstantExpirationPolicy(time.toInstant()))
            .orElse(null);
        if (existingRecord != null) {
            existingRecord.putProperty(OAuth20Utils.EXCHANGED_TOKENS, recorded);
            FunctionUtils.doIfNotNull(expirationPolicy, existingRecord::setExpirationPolicy);
            ticketRegistry.updateTicket(existingRecord);
        } else {
            val properties = new HashMap<String, Serializable>();
            properties.put(OAuth20Utils.EXCHANGED_TOKENS, recorded);
            FunctionUtils.doIfNotNull(expirationPolicy, policy -> properties.put(ExpirationPolicy.class.getName(), policy));
            val factory = (TransientSessionTicketFactory) ticketFactory.get(TransientSessionTicket.class);
            ticketRegistry.addTicket(factory.create(recordId, properties));
        }
        LOGGER.debug("Recorded the tokens [{}] as exchanged from [{}]", recorded, subjectToken.getId());
    }

    protected Authentication finalizeAuthentication(final AccessTokenRequestContext tokenRequestContext,
                                                    final AuthenticationBuilder authenticationBuilder) {
        return authenticationBuilder.build();
    }

    /**
     * Generate the tokens of a token exchange. An access token, as an identifier or as a JWT, is stored; a refresh token is
     * issued with it only when the request asks for one, as native SSO does for applications given refresh tokens, with
     * the scopes of the exchanged token and in the single sign-on session of the subject token, so that it ends with that
     * session. An ID token is built from an access token of the response type {@code id_token}, which is not issued, so it
     * is neither stored nor counted among the active tokens of the session.
     *
     * @param tokenRequestContext the token request context
     * @return the tokens
     * @throws Throwable the throwable
     */
    protected AccessAndRefreshTokens generateAccessTokenForTokenExchange(final AccessTokenRequestContext tokenRequestContext) throws Throwable {
        val targetService = Objects.requireNonNullElseGet(tokenRequestContext.getTokenExchangeResource(), tokenRequestContext::getService);
        return switch (tokenRequestContext.getRequestedTokenType()) {
            case ACCESS_TOKEN, JWT -> {
                val subjectToken = (OAuth20AccessToken) tokenRequestContext.getSubjectToken();
                val exchangedAccessToken = exchangeTokenForAccessToken(targetService, subjectToken,
                    tokenRequestContext, OAuth20ResponseTypes.NONE);
                val addedAccessToken = addAccessToken(tokenRequestContext, exchangedAccessToken);
                val refreshToken = tokenRequestContext.isGenerateRefreshToken()
                    ? generateRefreshToken(tokenRequestContext.withScopes(new LinkedHashSet<>(exchangedAccessToken.getScopes())), exchangedAccessToken.getId())
                    : null;
                if (isAccessTokenStored(tokenRequestContext, exchangedAccessToken) || refreshToken != null) {
                    updateTicketGrantingTicket(tokenRequestContext.getTicketGrantingTicket());
                }
                recordTokensExchangedFromSubject(tokenRequestContext, subjectToken,
                    isAccessTokenStored(tokenRequestContext, exchangedAccessToken) ? addedAccessToken : null, refreshToken);
                yield new AccessAndRefreshTokens(addedAccessToken, refreshToken);
            }
            default -> {
                val subjectToken = (OAuth20AccessToken) tokenRequestContext.getSubjectToken();
                val exchangedAccessToken = exchangeTokenForAccessToken(targetService, subjectToken,
                    tokenRequestContext, OAuth20ResponseTypes.ID_TOKEN);
                yield new AccessAndRefreshTokens(exchangedAccessToken, null);
            }
        };
    }

    private OAuth20AccessToken createAccessToken(final AccessTokenRequestContext tokenRequestContext,
                                                 final Authentication authentication)
            throws Throwable {
        val clientId = Optional.ofNullable(tokenRequestContext.getRegisteredService())
            .map(OAuthRegisteredService::getClientId).orElse(StringUtils.EMPTY);

        val accessTokenFactory = (OAuth20AccessTokenFactory) ticketFactory.get(OAuth20AccessToken.class);
        val ticketGrantingTicket = tokenRequestContext.getTicketGrantingTicket() == null || tokenRequestContext.getTicketGrantingTicket().isExpired()
            ? null : tokenRequestContext.getTicketGrantingTicket();
        LOGGER.debug("Creating access token for client id [{}] and authentication [{}]", clientId, authentication);
        val accessToken = accessTokenFactory.create(
            tokenRequestContext.getService(),
            authentication,
            ticketGrantingTicket,
            tokenRequestContext.getScopes(),
            tokenRequestContext.getResources(),
            tokenRequestContext.getToken(),
            clientId,
            tokenRequestContext.getClaims(),
            tokenRequestContext.getResponseType(),
            tokenRequestContext.getGrantType());
        customizeAccessToken(tokenRequestContext, accessToken);
        return accessToken;
    }

    /**
     * Customize an access token with the {@link OAuth20AccessTokenGeneratorCustomizer} beans, in their order.
     *
     * @param tokenRequestContext the token request context
     * @param accessToken         the access token
     */
    protected void customizeAccessToken(final AccessTokenRequestContext tokenRequestContext, final OAuth20AccessToken accessToken) {
        val customizers = new ArrayList<>(applicationContext.getBeansOfType(OAuth20AccessTokenGeneratorCustomizer.class).values());
        AnnotationAwareOrderComparator.sortIfNecessary(customizers);
        customizers.forEach(customizer -> customizer.customize(tokenRequestContext, accessToken));
    }

    /**
     * Keep how the user signed in on the authentication of an exchanged token: the time and methods of the authentication
     * and its multifactor context, from which the {@code auth_time}, {@code amr} and {@code acr} of tokens are built. They
     * are taken from the single sign-on session of the subject token when it has one, which is where the user signed in,
     * and otherwise from the authentication of the subject token. Nothing else is kept: the scopes, the proof of
     * possession, the actor and the requested claims of the subject token belong to the request it was issued for.
     *
     * @param exchangedAuthentication the authentication of the exchanged token
     * @param subjectToken            the subject token
     * @param tokenRequestContext     the token request context
     */
    protected void keepUserAuthentication(final AuthenticationBuilder exchangedAuthentication,
                                          final OAuth20AccessToken subjectToken,
                                          final AccessTokenRequestContext tokenRequestContext) {
        val ticketGrantingTicket = tokenRequestContext.getTicketGrantingTicket();
        val userAuthentication = ticketGrantingTicket instanceof final AuthenticationAwareTicket aat && !ticketGrantingTicket.isExpired()
            ? aat.getAuthentication()
            : subjectToken.getAuthentication();
        if (userAuthentication != null) {
            exchangedAuthentication.setAuthenticationDate(userAuthentication.getAuthenticationDate());
            val attributeNames = new LinkedHashSet<>(List.of(AuthenticationManager.AUTHENTICATION_METHOD_ATTRIBUTE,
                AuthenticationHandler.SUCCESSFUL_AUTHENTICATION_HANDLERS, Credential.CREDENTIAL_TYPE_ATTRIBUTE));
            attributeNames.addAll(org.springframework.util.StringUtils.commaDelimitedListToSet(
                casProperties.getAuthn().getMfa().getCore().getAuthenticationContextAttribute()));
            val attributes = userAuthentication.getAttributes();
            attributeNames
                .stream()
                .filter(attributes::containsKey)
                .forEach(name -> exchangedAuthentication.addAttribute(name, new ArrayList<>(attributes.get(name))));
        }
    }

    private OAuth20AccessToken exchangeTokenForAccessToken(final Service service,
                                                           final OAuth20AccessToken accessToken,
                                                           final AccessTokenRequestContext tokenRequestContext,
                                                           final OAuth20ResponseTypes responseType)
            throws Throwable {
        val scopes = new HashSet<>(tokenRequestContext.getScopes());
        scopes.retainAll(accessToken.getScopes());
        scopes.retainAll(tokenRequestContext.getRegisteredService().getScopes());

        val credential = new BasicIdentifiableCredential(accessToken.getAuthentication().getPrincipal().getId());
        var resolvedPrincipal = principalResolver.resolve(credential);
        if (resolvedPrincipal instanceof NullPrincipal) {
            resolvedPrincipal = accessToken.getAuthentication().getPrincipal();
        }
        val exchangedPrincipal = profileScopeToAttributesFilter.filter(service, resolvedPrincipal,
            tokenRequestContext.getRegisteredService(), scopes, accessToken);

        val exchangedAuthentication = DefaultAuthenticationBuilder.newInstance(exchangedPrincipal)
            .addAttribute(OAuth20Constants.GRANT_TYPE, OAuth20GrantTypes.TOKEN_EXCHANGE.getType());
        keepUserAuthentication(exchangedAuthentication, accessToken, tokenRequestContext);
        bindProofOfPossession(exchangedAuthentication, tokenRequestContext);
        determineActor(accessToken, tokenRequestContext)
            .ifPresent(actor -> exchangedAuthentication.addAttribute(OAuth20Constants.CLAIM_ACT, actor));
        val accessTokenFactory = (OAuth20AccessTokenFactory) ticketFactory.get(OAuth20AccessToken.class);
        val ticketGrantingTicket = tokenRequestContext.getTicketGrantingTicket() == null || tokenRequestContext.getTicketGrantingTicket().isExpired()
            ? null : tokenRequestContext.getTicketGrantingTicket();
        val exchangedToken = accessTokenFactory.create(
            service,
            exchangedAuthentication.build(),
            ticketGrantingTicket,
            scopes,
            accessToken,
            tokenRequestContext.getRegisteredService().getClientId(),
            accessToken.getClaims(),
            responseType,
            OAuth20GrantTypes.TOKEN_EXCHANGE);
        limitExpirationToSubjectToken(exchangedToken, accessToken);
        limitExpirationToTokenExchangePolicy(exchangedToken, tokenRequestContext);
        if (!tokenRequestContext.getTokenExchangeTargets().isEmpty()) {
            exchangedToken.setAudience(tokenRequestContext.getTokenExchangeTargets());
        }
        customizeAccessToken(tokenRequestContext, exchangedToken);
        return exchangedToken;
    }

    /**
     * Determine the actor of the exchanged token (RFC 8693, section 4.1). A new actor becomes the current actor, and the
     * actor of the subject token, if any, is kept nested under it as the prior actor; without a new actor, the actor of
     * the subject token is kept, so that a delegated token never turns into a plain token for its subject.
     *
     * @param subjectToken        the subject token
     * @param tokenRequestContext the token request context
     * @return the actor claim, if any
     */
    protected Optional<Object> determineActor(final OAuth20AccessToken subjectToken,
                                              final AccessTokenRequestContext tokenRequestContext) {
        val priorActor = Optional.ofNullable(subjectToken.getAuthentication())
            .map(authentication -> authentication.getAttributes().get(OAuth20Constants.CLAIM_ACT))
            .flatMap(CollectionUtils::firstElement);
        if (tokenRequestContext.getActorToken() == null) {
            return priorActor;
        }
        val actor = new LinkedHashMap<String, Object>();
        actor.put(OAuth20Constants.CLAIM_SUB, tokenRequestContext.getActorToken().getPrincipal().getId());
        priorActor.ifPresent(prior -> actor.put(OAuth20Constants.CLAIM_ACT, prior));
        return Optional.of(actor);
    }

    /**
     * Limit the lifetime of the exchanged token to that of the subject token. The exchange does not extend the validity
     * of the token it starts from (RFC 8693, section 2.1), so exchanging a token again and again never keeps it alive.
     * The exchanged token keeps the kind of its expiration policy and its idle timeout, which never exceeds the
     * shortened lifetime.
     *
     * @param exchangedToken the exchanged token
     * @param subjectToken   the subject token
     */
    protected void limitExpirationToSubjectToken(final OAuth20AccessToken exchangedToken, final OAuth20AccessToken subjectToken) {
        val subjectExpirationPolicy = subjectToken.getExpirationPolicy();
        val subjectExpiration = subjectExpirationPolicy == null ? null : subjectExpirationPolicy.toMaximumExpirationTime(subjectToken);
        FunctionUtils.doIfNotNull(subjectExpiration, expiration -> limitExpiration(exchangedToken, expiration));
    }

    /**
     * Limit the lifetime of a token issued by a token exchange to the maximum time to live of the token exchange policy
     * of the requesting client, if it defines one: exchanged access tokens, and the refresh token of native SSO. An ID
     * token issued by a token exchange follows the access token it is generated from. A value that names no positive
     * duration, such as {@code 0}, {@code never}, {@code -1} or {@code infinite}, sets no limit.
     *
     * @param token               the token issued by the token exchange
     * @param tokenRequestContext the token request context
     */
    protected void limitExpirationToTokenExchangePolicy(final OAuth20Token token, final AccessTokenRequestContext tokenRequestContext) {
        Optional.ofNullable(tokenRequestContext.getRegisteredService())
            .map(OAuthRegisteredService::getTokenExchangePolicy)
            .map(RegisteredServiceOAuthTokenExchangePolicy::getMaxTimeToLive)
            .filter(StringUtils::isNotBlank)
            .map(Beans::newDuration)
            .filter(maxTimeToLive -> maxTimeToLive.isPositive())
            .ifPresent(maxTimeToLive -> limitExpiration(token, token.getCreationTime().plus(maxTimeToLive)));
    }

    /*
     * Shorten the lifetime of an access or refresh token so that it expires no later than the given time. The token keeps
     * the kind of its expiration policy, and an access token its idle timeout, which never exceeds the shortened lifetime.
     */
    private static void limitExpiration(final OAuth20Token token, final ZonedDateTime expiration) {
        val timeToLive = Math.max(0L, Duration.between(token.getCreationTime(), expiration).toSeconds());
        if (token.getExpirationPolicy() instanceof final OAuth20AccessTokenExpirationPolicy policy && timeToLive < policy.getTimeToLive()) {
            val timeToIdle = Math.min(policy.getTimeToIdle(), timeToLive);
            token.setExpirationPolicy(policy instanceof OAuth20AccessTokenExpirationPolicy.OAuthAccessTokenSovereignExpirationPolicy
                ? new OAuth20AccessTokenExpirationPolicy.OAuthAccessTokenSovereignExpirationPolicy(timeToLive, timeToIdle)
                : new OAuth20AccessTokenExpirationPolicy(timeToLive, timeToIdle));
        } else if (token.getExpirationPolicy() instanceof final OAuth20RefreshTokenExpirationPolicy refreshPolicy
            && timeToLive < refreshPolicy.getTimeToLive()) {
            token.setExpirationPolicy(refreshPolicy instanceof OAuth20RefreshTokenStandaloneExpirationPolicy
                ? new OAuth20RefreshTokenStandaloneExpirationPolicy(timeToLive)
                : new OAuth20RefreshTokenExpirationPolicy(timeToLive));
        }
    }

    protected Ticket addAccessToken(final AccessTokenRequestContext tokenRequestContext,
                                    final OAuth20AccessToken accessToken)
            throws Exception {
        var finalAccessToken = (Ticket) accessToken;
        if (isAccessTokenStored(tokenRequestContext, accessToken)) {
            LOGGER.debug("Created access token [{}]", accessToken);
            finalAccessToken = addTicketToRegistry(accessToken);
            LOGGER.debug("Added access token [{}] to registry", finalAccessToken);
            updateRefreshToken(tokenRequestContext, finalAccessToken);
        }
        return finalAccessToken;
    }

    protected void updateRefreshToken(final AccessTokenRequestContext tokenRequestContext,
                                      final Ticket accessToken)
            throws Exception {
        val trackAccessTokens = casProperties.getAuthn().getOauth().getRefreshToken().isTrackAccessTokens();
        if (tokenRequestContext.isRefreshToken() && !tokenRequestContext.getToken().isStateless()
            && !tokenRequestContext.isExpireOldRefreshToken() && trackAccessTokens) {
            val refreshToken = (OAuth20RefreshToken) tokenRequestContext.getToken();
            LOGGER.trace("Tracking access token [{}] linked to refresh token [{}]", accessToken.getId(), refreshToken.getId());
            refreshToken.getAccessTokens().add(accessToken.getId());
            ticketRegistry.updateTicket(refreshToken);
        }
    }

    private void consumeOAuthCode(final AccessTokenRequestContext tokenRequestContext) throws Exception {
        if (isCodeTokenConsumed(tokenRequestContext)) {
            val token = tokenRequestContext.getToken();
            token.update();
            LOGGER.trace("Updated OAuth code [{}]", token.getId());
            if (token.isExpired()) {
                if (ticketRegistry.deleteTicket(token) == 0) {
                    LOGGER.warn("OAuth code [{}] was already redeemed by another token request", token.getId());
                    OAuth20Utils.revokeTokensIssuedFromCode(ticketRegistry, token.getId());
                    throw new InvalidTicketException(token.getId());
                }
            } else {
                ticketRegistry.updateTicket(token);
            }
        }
    }

    /*
     * A refresh token that is rotated is removed before new tokens are issued for it, so that of the requests that
     * present it at the same time only one is issued tokens and the others are refused (RFC 9700, section 4.14.2).
     */
    private void consumeRefreshToken(final AccessTokenRequestContext tokenRequestContext) throws Exception {
        val refreshToken = tokenRequestContext.getToken();
        if (tokenRequestContext.isRefreshToken() && tokenRequestContext.isExpireOldRefreshToken() && !refreshToken.isStateless()) {
            refreshToken.markTicketExpired();
            if (ticketRegistry.deleteTicket(refreshToken) == 0) {
                LOGGER.warn("Refresh token [{}] was already rotated by another token request", refreshToken.getId());
                throw new InvalidTicketException(refreshToken.getId());
            }
            LOGGER.debug("Removed rotated refresh token [{}]", refreshToken.getId());
        }
    }

    private static boolean isAccessTokenStored(final AccessTokenRequestContext tokenRequestContext, final OAuth20AccessToken accessToken) {
        return tokenRequestContext.getResponseType() != OAuth20ResponseTypes.ID_TOKEN && accessToken.getExpiresIn() > 0;
    }

    private static boolean isCodeTokenConsumed(final AccessTokenRequestContext tokenRequestContext) {
        return tokenRequestContext.isCodeToken() && !tokenRequestContext.getToken().isStateless();
    }

    protected @Nullable Ticket addTicketToRegistry(final Ticket ticket) throws Exception {
        LOGGER.debug("Adding ticket [{}] to registry", ticket);
        return ticketRegistry.addTicket(ticket);
    }

    /**
     * Record the use of the parent ticket-granting ticket, once per token request after every token linked to it
     * has been added. A stateless ticket-granting ticket is left alone: the stateless
     * registry hands out an encoded ticket that cannot be compacted again, and the cookie keeps the original ticket anyway.
     *
     * @param ticketGrantingTicket the ticket-granting ticket
     * @throws Exception the exception
     */
    protected void updateTicketGrantingTicket(final Ticket ticketGrantingTicket) throws Exception {
        if (ticketGrantingTicket != null && !ticketGrantingTicket.isStateless() && !ticketGrantingTicket.isExpired()) {
            LOGGER.debug("Updating parent ticket-granting ticket [{}]", ticketGrantingTicket);
            ticketGrantingTicket.update();
            ticketRegistry.updateTicket(ticketGrantingTicket);
        }
    }

    /**
     * Generate a refresh token for the access token. It keeps the authorization details of the code or refresh
     * token being exchanged (RFC 9396), so that access tokens it is later exchanged for are granted them again.
     *
     * @param tokenRequestContext the token request context
     * @param accessTokenId       the access token id
     * @return the refresh token
     * @throws Throwable the throwable
     */
    protected Ticket generateRefreshToken(final AccessTokenRequestContext tokenRequestContext,
                                          final String accessTokenId)
            throws Throwable {
        LOGGER.debug("Creating refresh token for [{}]", tokenRequestContext.getService());
        val refreshTokenFactory = (OAuth20RefreshTokenFactory) ticketFactory.get(OAuth20RefreshToken.class);
        val ticketGrantingTicket = tokenRequestContext.getTicketGrantingTicket() == null || tokenRequestContext.getTicketGrantingTicket().isExpired()
            ? null : tokenRequestContext.getTicketGrantingTicket();
        val scopes = tokenRequestContext.getGrantType() == OAuth20GrantTypes.REFRESH_TOKEN
            ? tokenRequestContext.getToken().getScopes() : tokenRequestContext.getScopes();
        val refreshToken = refreshTokenFactory.create(tokenRequestContext.getService(),
            bindRefreshTokenToProofOfPossessionKey(tokenRequestContext),
            ticketGrantingTicket,
            scopes,
            determineRefreshTokenResources(tokenRequestContext),
            tokenRequestContext.getRegisteredService().getClientId(),
            accessTokenId,
            tokenRequestContext.getClaims(),
            tokenRequestContext.getResponseType(),
            tokenRequestContext.getGrantType());

        refreshToken.setAuthorizationDetails(OAuth20Utils.getAuthorizationDetails(tokenRequestContext.getToken()));
        if (tokenRequestContext.getGrantType() == OAuth20GrantTypes.TOKEN_EXCHANGE) {
            limitExpirationToTokenExchangePolicy(refreshToken, tokenRequestContext);
        }

        if (refreshToken.getExpirationPolicy().getTimeToLive() > 0) {
            LOGGER.debug("Adding refresh token [{}] to the registry", refreshToken);
            return addTicketToRegistry(refreshToken);
        }
        LOGGER.debug("Refresh token expiration policy for [{}] does not allow refresh tokens to be added to the registry",
            refreshToken.getId());
        return null;
    }

    /**
     * A refresh token keeps the resources of the grant it was issued from, the code or the refresh token it replaces,
     * even when the access token issued with it was narrowed to fewer resources (RFC 8707, section 2.2). Otherwise, it
     * has the resources of the request.
     *
     * @param tokenRequestContext the token request context
     * @return the resources of the refresh token
     */
    protected Collection<String> determineRefreshTokenResources(final AccessTokenRequestContext tokenRequestContext) {
        return Optional.ofNullable(tokenRequestContext.getToken())
            .<Collection<String>>map(OAuth20Token::getResources)
            .orElseGet(tokenRequestContext::getResources);
    }

    /**
     * A refresh token issued to a public client that presented a DPoP proof is bound to the proof's key, and may only be used
     * again with a proof made with that key (RFC 9449, section 5). Refresh tokens of confidential clients are left unbound,
     * since client authentication already constrains them and the client remains free to rotate its DPoP key.
     *
     * @param tokenRequestContext the token request context
     * @return the authentication of the refresh token
     */
    protected @Nullable Authentication bindRefreshTokenToProofOfPossessionKey(final AccessTokenRequestContext tokenRequestContext) {
        val authentication = tokenRequestContext.getAuthentication();
        val confirmation = tokenRequestContext.getDpopConfirmation();
        if (authentication != null && StringUtils.isNotBlank(confirmation)
            && OAuth20Utils.isPublicClient(tokenRequestContext.getRegisteredService())) {
            return DefaultAuthenticationBuilder.newInstance(authentication)
                .addAttribute(OAuth20Constants.DPOP_CONFIRMATION, confirmation)
                .build();
        }
        return authentication;
    }

    /**
     * Locate the user code linked to the device code. User codes are never redeemed on their own, so a user code
     * that is gone has expired and the end-user can no longer approve the request; that is reported as
     * {@code expired_token} (RFC 8628, section 3.5).
     *
     * @param deviceCodeTicket the device code
     * @return the user code
     */
    private OAuth20DeviceUserCode getDeviceUserCodeFromRegistry(final OAuth20DeviceToken deviceCodeTicket) {
        return FunctionUtils.doAndHandle(
                () -> ticketRegistry.getTicket(deviceCodeTicket.getUserCode(), OAuth20DeviceUserCode.class),
                throwable -> {
                    LOGGER.error("Provided user code [{}] is invalid or expired and cannot be found in the ticket registry",
                        deviceCodeTicket.getUserCode());
                    throw new OAuth20ExpiredTokenException(deviceCodeTicket.getUserCode());
                })
            .get();
    }

    /**
     * Locate the device code in the ticket registry. The lookup does not filter out expired tickets, so that an expired
     * device code that is still held by CAS is removed and reported as {@code expired_token} (RFC 8628, section 3.5);
     * an unknown or already redeemed device code is reported as {@code invalid_grant}.
     *
     * @param deviceCode the device code
     * @return the device token
     * @throws Exception the exception
     */
    private OAuth20DeviceToken getDeviceTokenFromTicketRegistry(final String deviceCode) throws Exception {
        val ticket = FunctionUtils.doAndHandle(
                () -> ticketRegistry.getTicket(deviceCode, _ -> true),
                throwable -> {
                    LoggingUtils.error(LOGGER, throwable);
                    return null;
                })
            .get();
        if (ticket instanceof final OAuth20DeviceToken deviceToken) {
            if (deviceToken.isExpired()) {
                LOGGER.warn("Device code [{}] has expired", deviceCode);
                ticketRegistry.deleteTicket(deviceToken);
                throw new OAuth20ExpiredTokenException(deviceCode);
            }
            return deviceToken;
        }
        LOGGER.warn("Device code [{}] cannot be found; it may be unknown or already redeemed", deviceCode);
        throw new InvalidOAuth20DeviceTokenException(deviceCode);
    }

    private DeviceTokens createDeviceTokensInTicketRegistry(final AccessTokenRequestContext tokenRequestContext)
            throws Throwable {

        val deviceTokenFactory = (OAuth20DeviceTokenFactory) ticketFactory.get(OAuth20DeviceToken.class);
        val deviceUserCodeFactory = (OAuth20DeviceUserCodeFactory) ticketFactory.get(OAuth20DeviceUserCode.class);

        val deviceToken = deviceTokenFactory.createDeviceCode(tokenRequestContext.getService(),
            tokenRequestContext.getScopes(), tokenRequestContext.getResources(), tokenRequestContext.getRegisteredService().getClientId());
        LOGGER.debug("Created device code token [{}]", deviceToken.getId());

        val deviceUserCode = deviceUserCodeFactory.createDeviceUserCode(deviceToken.getService());
        LOGGER.debug("Created device user code token [{}]", deviceUserCode.getId());

        val addedDeviceUserCode = addTicketToRegistry(deviceUserCode);
        LOGGER.debug("Added device user code [{}] to registry", addedDeviceUserCode);

        deviceToken.setUserCode(addedDeviceUserCode.getId());
        val addedDeviceToken = addTicketToRegistry(deviceToken);
        LOGGER.debug("Added device token [{}] to registry", addedDeviceToken);

        return new DeviceTokens(addedDeviceToken, addedDeviceUserCode);
    }

    protected record AccessAndRefreshTokens(Ticket accessToken, Ticket refreshToken) {
    }

    protected record DeviceTokens(Ticket deviceCode, Ticket userCode) {
    }
}
