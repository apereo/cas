package org.apereo.cas.oidc.token;

import module java.base;
import org.apereo.cas.audit.AuditActionResolvers;
import org.apereo.cas.audit.AuditResourceResolvers;
import org.apereo.cas.audit.AuditableActions;
import org.apereo.cas.authentication.Authentication;
import org.apereo.cas.authentication.AuthenticationHandler;
import org.apereo.cas.authentication.AuthenticationManager;
import org.apereo.cas.authentication.attribute.AttributeDefinition;
import org.apereo.cas.authentication.principal.Principal;
import org.apereo.cas.configuration.support.Beans;
import org.apereo.cas.oidc.OidcConfigurationContext;
import org.apereo.cas.oidc.OidcConstants;
import org.apereo.cas.oidc.claims.OidcAttributeDefinition;
import org.apereo.cas.oidc.claims.OidcScopeFreeAttributeReleasePolicy;
import org.apereo.cas.services.OidcBackchannelTokenDeliveryModes;
import org.apereo.cas.services.OidcRegisteredService;
import org.apereo.cas.services.RegisteredService;
import org.apereo.cas.services.RegisteredServiceChainingAttributeReleasePolicy;
import org.apereo.cas.services.RegisteredServiceOidcIdTokenExpirationPolicy;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.web.response.accesstoken.OAuth20TokenHashGenerator;
import org.apereo.cas.support.oauth.web.response.accesstoken.response.OAuth20JwtAccessTokenEncoder;
import org.apereo.cas.ticket.AuthenticationAwareTicket;
import org.apereo.cas.ticket.ExpirationPolicy;
import org.apereo.cas.ticket.Ticket;
import org.apereo.cas.ticket.TransientSessionTicket;
import org.apereo.cas.ticket.TransientSessionTicketFactory;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessToken;
import org.apereo.cas.ticket.expiration.FixedInstantExpirationPolicy;
import org.apereo.cas.ticket.idtoken.BaseIdTokenGeneratorService;
import org.apereo.cas.ticket.idtoken.IdTokenGenerationContext;
import org.apereo.cas.ticket.idtoken.OidcIdToken;
import org.apereo.cas.util.CollectionUtils;
import org.apereo.cas.util.DigestUtils;
import org.apereo.cas.util.EncodingUtils;
import org.apereo.cas.util.function.FunctionUtils;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;
import org.apereo.inspektr.audit.annotation.Audit;
import org.jose4j.jwt.JwtClaims;
import org.jose4j.jwt.MalformedClaimException;
import org.jose4j.jwt.NumericDate;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.util.Assert;

/**
 * This is {@link OidcIdTokenGeneratorService}.
 *
 * @author Misagh Moayyed
 * @since 5.0.0
 */
@Slf4j
public class OidcIdTokenGeneratorService extends BaseIdTokenGeneratorService<OidcConfigurationContext> {
    
    protected static final Set<String> STANDARD_ID_TOKEN_CLAIMS = Set.of(
        OAuth20Constants.CLAIM_SUB,
        OAuth20Constants.CLAIM_EXP,
        OidcConstants.JTI,
        OidcConstants.IAT,
        OidcConstants.NBF,
        OidcConstants.TXN,
        OidcConstants.AUD,
        OidcConstants.CLAIM_SESSION_ID,
        OidcConstants.ISS,
        OidcConstants.ACR,
        OidcConstants.AMR
    );
    
    private static final String DEVICE_SECRET_RECORD = "DEVICE_SECRET";

    private static final String DEVICE_SECRET_SESSION = "deviceSecretSession";

    public OidcIdTokenGeneratorService(final ObjectProvider<OidcConfigurationContext> configurationContext) {
        super(configurationContext);
    }

    private static void setClaim(final JwtClaims claims, final String claimName, final Object claimValue) {
        if (claimValue != null && StringUtils.isNotBlank(claimValue.toString())) {
            claims.setClaim(claimName, claimValue);
        }
    }

    @Audit(action = AuditableActions.OIDC_ID_TOKEN,
        actionResolverName = AuditActionResolvers.OIDC_ID_TOKEN_ACTION_RESOLVER,
        resourceResolverName = AuditResourceResolvers.OIDC_ID_TOKEN_RESOURCE_RESOLVER)
    @Override
    public @Nullable OidcIdToken generate(final IdTokenGenerationContext context) throws Throwable {
        Assert.isAssignable(OidcRegisteredService.class, context.getRegisteredService().getClass(),
            "Registered service instance is not registered as an OpenID Connect application");
        if (!context.getAccessToken().getScopes().contains(OidcConstants.StandardScopes.OPENID.getScope())) {
            LOGGER.warn("Authentication request does not include the [{}] scope. CAS will not produce an ID token without this scope.",
                OidcConstants.StandardScopes.OPENID.getScope());
            return null;
        }
        if (context.getGrantType() == OAuth20GrantTypes.JWT_BEARER
            && !getConfigurationContext().getCasProperties().getAuthn().getOidc().getIdToken().isGenerateForJwtBearerGrantType()) {
            LOGGER.debug("ID token generation for grant type [{}] is disabled. Skipping ID token generation.", OAuth20GrantTypes.JWT_BEARER);
            return null;
        }

        val claims = buildJwtClaims(context);
        val deviceSecret = determineDeviceSecret(context, claims);
        val finalIdToken = encodeAndFinalizeToken(claims, context);
        return new OidcIdToken(finalIdToken, claims, deviceSecret);
    }

    /**
     * Determine the device secret of native SSO (OpenID Connect Native SSO for Mobile Apps 1.0, section 3.4) for an ID
     * token issued by the authorization code or the refresh token grant with the {@code device_sso} scope, and add its
     * hash ({@code ds_hash}) and the session reference ({@code sid_ref}) to the ID token. With the refresh token grant, a
     * device secret the request presents that is still valid, one CAS issued for the single sign-on session of the
     * access token, is kept: it is not issued again, since rotating a valid device secret is not recommended (section
     * 3.4.3). Otherwise a new device secret is issued and recorded with its session, so that a later refresh can keep it.
     *
     * @param context the ID token generation context
     * @param claims  the ID token claims
     * @return the device secret to return with the ID token, or an empty value when none is issued
     * @throws Throwable the throwable
     */
    protected String determineDeviceSecret(final IdTokenGenerationContext context, final JwtClaims claims) throws Throwable {
        val grantType = context.getGrantType();
        if ((grantType != OAuth20GrantTypes.AUTHORIZATION_CODE && grantType != OAuth20GrantTypes.REFRESH_TOKEN)
            || !context.getAccessToken().getScopes().contains(OidcConstants.StandardScopes.DEVICE_SSO.getScope())
            || !getConfigurationContext().getDiscoverySettings().isNativeSsoSupported()) {
            return StringUtils.EMPTY;
        }
        val deviceSecretGenerator = getConfigurationContext().getDeviceSecretGenerator();
        val ticketGrantingTicket = context.getAccessToken().getTicketGrantingTicket();
        val presentedDeviceSecret = grantType == OAuth20GrantTypes.REFRESH_TOKEN ? context.getDeviceSecret() : null;
        val keepPresentedDeviceSecret = StringUtils.isNotBlank(presentedDeviceSecret)
            && isDeviceSecretValid(presentedDeviceSecret, ticketGrantingTicket);
        val deviceSecret = keepPresentedDeviceSecret ? presentedDeviceSecret : deviceSecretGenerator.generate();
        claims.setStringClaim(OidcConstants.DS_HASH, deviceSecretGenerator.hash(deviceSecret));
        if (ticketGrantingTicket != null) {
            val encoded = (byte[]) getConfigurationContext().getTicketRegistry().getCipherExecutor()
                .encode(ticketGrantingTicket.getId().getBytes(StandardCharsets.UTF_8));
            claims.setStringClaim(OidcConstants.CLAIM_SESSION_REF, EncodingUtils.encodeUrlSafeBase64(encoded));
            if (!keepPresentedDeviceSecret) {
                recordDeviceSecret(deviceSecret, ticketGrantingTicket);
            }
        }
        return keepPresentedDeviceSecret ? StringUtils.EMPTY : deviceSecret;
    }

    /**
     * Whether a device secret was issued by CAS for the single sign-on session and that session is still valid. The
     * record that names its session is kept by the ticket registry; a stateless ticket registry keeps none, so no device
     * secret is found valid there and each refresh issues a new one.
     *
     * @param deviceSecret         the device secret
     * @param ticketGrantingTicket the single sign-on session of the access token
     * @return true/false
     */
    protected boolean isDeviceSecretValid(final String deviceSecret, @Nullable final Ticket ticketGrantingTicket) {
        if (ticketGrantingTicket == null || ticketGrantingTicket.isStateless() || ticketGrantingTicket.isExpired()) {
            return false;
        }
        val deviceSecretRecord = getConfigurationContext().getTicketRegistry().getTicket(getDeviceSecretTicketId(deviceSecret));
        return deviceSecretRecord instanceof final TransientSessionTicket transientSessionTicket
            && !transientSessionTicket.isExpired()
            && Objects.equals(transientSessionTicket.getProperty(DEVICE_SECRET_SESSION, String.class), ticketGrantingTicket.getId());
    }

    /**
     * Record the device secret with the single sign-on session it was issued for, until that session expires. The record
     * is keyed by a digest of the device secret, not by its {@code ds_hash}, which ID tokens disclose, so it cannot be
     * found without the device secret. The record names no service, so it is never counted among the tickets of an
     * application. A stateless session records nothing.
     *
     * @param deviceSecret         the device secret
     * @param ticketGrantingTicket the single sign-on session
     * @throws Throwable the throwable
     */
    protected void recordDeviceSecret(final String deviceSecret, final Ticket ticketGrantingTicket) throws Throwable {
        if (ticketGrantingTicket.isStateless()) {
            return;
        }
        val properties = new HashMap<String, Serializable>();
        properties.put(DEVICE_SECRET_SESSION, ticketGrantingTicket.getId());
        FunctionUtils.doIfNotNull(ticketGrantingTicket.getExpirationPolicy().toMaximumExpirationTime(ticketGrantingTicket),
            expiration -> properties.put(ExpirationPolicy.class.getName(), new FixedInstantExpirationPolicy(expiration.toInstant())));
        val factory = (TransientSessionTicketFactory) getConfigurationContext().getTicketFactory().get(TransientSessionTicket.class);
        getConfigurationContext().getTicketRegistry().addTicket(factory.create(getDeviceSecretTicketId(deviceSecret), properties));
    }

    private static String getDeviceSecretTicketId(final String deviceSecret) {
        return TransientSessionTicketFactory.normalizeTicketId(DigestUtils.sha256(DEVICE_SECRET_RECORD + ':' + deviceSecret));
    }

    @SuppressWarnings("LongFloatConversion")
    protected JwtClaims buildJwtClaims(final IdTokenGenerationContext context) throws Throwable {
        val accessToken = context.getAccessToken();
        LOGGER.trace("Attempting to produce claims for the ID token [{}]", accessToken);
        val authentication = accessToken.getAuthentication();
        val activePrincipal = buildPrincipalForAttributeFilter(accessToken, context.getRegisteredService());
        val principal = getConfigurationContext().getProfileScopeToAttributesFilter()
            .filter(accessToken.getService(), activePrincipal, context.getRegisteredService(), accessToken);
        LOGGER.debug("Principal to use to build the ID token is [{}]", principal);

        val oidc = getConfigurationContext().getCasProperties().getAuthn().getOidc();
        val claims = new JwtClaims();

        val jwtId = getJwtId(accessToken);
        LOGGER.debug("Calculated ID token jti claim to be [{}]", jwtId);
        claims.setJwtId(jwtId);

        claims.setClaim(OidcConstants.CLAIM_SESSION_ID, DigestUtils.sha(jwtId));
        val oidcRegisteredService = (OidcRegisteredService) context.getRegisteredService();
        claims.setIssuer(getConfigurationContext().getIssuerService().determineIssuer(Optional.of(oidcRegisteredService)));
        val audience = context.getRegisteredService().getAudience().isEmpty()
            ? List.of(accessToken.getClientId())
            : new ArrayList<>(context.getRegisteredService().getAudience());
        claims.setAudience(audience);
        LOGGER.debug("Calculated ID token aud claim to be [{}]", audience);

        buildExpirationClaim(claims, oidcRegisteredService);
        if (context.getGrantType() == OAuth20GrantTypes.TOKEN_EXCHANGE) {
            limitExpirationToAccessToken(claims, accessToken);
        }

        claims.setIssuedAtToNow();
        claims.setNotBeforeMinutesInThePast(Beans.newDuration(oidc.getCore().getSkew()).toMinutes());
        claims.setSubject(principal.getId());

        buildAuthenticationContextClassRef(claims, authentication);

        val amrValues = buildAuthenticationMethods(authentication);
        if (!amrValues.isEmpty()) {
            LOGGER.debug("ID token amr claim calculated as [{}]", amrValues);
            claims.setStringListClaim(OidcConstants.AMR, amrValues.toArray(ArrayUtils.EMPTY_STRING_ARRAY));
        }

        val attributes = authentication.getAttributes();
        claims.setStringClaim(OAuth20Constants.CLIENT_ID, context.getRegisteredService().getClientId());

        val authTime = accessToken.isStateless() || accessToken.getTicketGrantingTicket() == null
            ? authentication.getAuthenticationDate().toEpochSecond()
            : ((AuthenticationAwareTicket) accessToken.getTicketGrantingTicket()).getAuthentication().getAuthenticationDate().toEpochSecond();
        claims.setClaim(OidcConstants.CLAIM_AUTH_TIME, authTime);

        if (attributes.containsKey(OAuth20Constants.STATE)) {
            setClaim(claims, OAuth20Constants.STATE, attributes.get(OAuth20Constants.STATE).getFirst());
        }
        if (attributes.containsKey(OAuth20Constants.NONCE)) {
            setClaim(claims, OAuth20Constants.NONCE, attributes.get(OAuth20Constants.NONCE).getFirst());
        }
        generateAccessTokenHash(context, oidcRegisteredService, claims);

        if (context.getResponseType() == OAuth20ResponseTypes.ID_TOKEN || includeClaimsInIdTokenForcefully(context)) {
            FunctionUtils.doIf(includeClaimsInIdTokenForcefully(context),
                    _ -> LOGGER.warn("Individual claims requested by OpenID scopes are forced to be included in the ID token. "
                        + "This is a violation of the OpenID Connect specification and a workaround via dedicated CAS configuration. "
                        + "Claims should be requested from the userinfo/profile endpoints in exchange for an access token."))
                .accept(claims);
            collectIdTokenClaims(principal, context.getRegisteredService(), claims);
        } else {
            LOGGER.debug("Per OpenID Connect specification, individual claims requested by OpenID scopes "
                + "such as profile, email, address, etc. are only put "
                + "into the OpenID Connect ID token when the response type is set to id_token.");
        }
        claims.setStringClaim(OidcConstants.TXN, UUID.randomUUID().toString());

        if (context.getGrantType() == OAuth20GrantTypes.CIBA) {
            generateCibaClaims(context, claims);
        }

        Optional.ofNullable(accessToken.getAuthentication().getSingleValuedAttribute(OAuth20Constants.CLAIM_ACT, Map.class))
            .ifPresent(value -> claims.setClaim(OAuth20Constants.CLAIM_ACT, value));
        return claims;
    }

    private boolean includeClaimsInIdTokenForcefully(final IdTokenGenerationContext context) {
        val oidcService = (OidcRegisteredService) context.getRegisteredService();
        val properties = getConfigurationContext().getCasProperties().getAuthn().getOidc();
        return properties.getIdToken().isIncludeIdTokenClaims() || oidcService.isIncludeIdTokenClaims();
    }

    private void generateCibaClaims(final IdTokenGenerationContext context, final JwtClaims claims) throws Throwable {
        val deliveryMode = OidcBackchannelTokenDeliveryModes.valueOf(
            ((OidcRegisteredService) context.getRegisteredService()).getBackchannelTokenDeliveryMode().toUpperCase(Locale.ENGLISH));
        if (deliveryMode == OidcBackchannelTokenDeliveryModes.PUSH) {
            val requestId = StringUtils.defaultIfBlank(context.getCibaRequestId(),
                context.getAccessToken().getAuthentication().getSingleValuedAttribute(OidcConstants.AUTH_REQ_ID, String.class));
            claims.setStringClaim(OidcConstants.CLAIM_AUTH_REQ_ID, requestId);

            if (context.getRefreshToken() != null) {
                val jsonWebKey = getConfigurationContext().getIdTokenSigningAndEncryptionService()
                    .getJsonWebKeySigningKey(Optional.of(context.getRegisteredService()));
                val alg = getConfigurationContext().getIdTokenSigningAndEncryptionService()
                    .getJsonWebKeySigningAlgorithm(context.getRegisteredService(), jsonWebKey);
                val hash = OAuth20TokenHashGenerator.builder()
                    .token(context.getRefreshToken().getId())
                    .algorithm(alg)
                    .registeredService(context.getRegisteredService())
                    .build()
                    .generate();
                claims.setClaim(OidcConstants.CLAIM_RT_HASH, hash);
            }
        }
    }

    protected void buildExpirationClaim(final JwtClaims claims, final OidcRegisteredService registeredService) {
        val expirationPolicy = getConfigurationContext().getIdTokenExpirationPolicy().buildTicketExpirationPolicy();
        val timeoutInSeconds = Optional.ofNullable(registeredService.getIdTokenExpirationPolicy())
            .map(RegisteredServiceOidcIdTokenExpirationPolicy::getTimeToKill)
            .filter(StringUtils::isNotBlank)
            .map(ttl -> Beans.newDuration(ttl).toSeconds())
            .orElseGet(expirationPolicy::getTimeToLive);
        LOGGER.debug("ID token expiration policy set to expire the ID token in [{}]", timeoutInSeconds);

        val expirationDate = NumericDate.now();
        expirationDate.addSeconds(timeoutInSeconds);
        claims.setExpirationTime(expirationDate);

        LOGGER.debug("Calculated ID token expiration claim to be [{}]", expirationDate);
    }

    /**
     * Limit the lifetime of an ID token issued by a token exchange to that of the access token it is generated from, which
     * ends with the subject token: the exchange does not extend the validity of the token it starts from (RFC 8693, section 2.1).
     *
     * @param claims      the claims
     * @param accessToken the access token
     * @throws MalformedClaimException the malformed claim exception
     */
    protected void limitExpirationToAccessToken(final JwtClaims claims, final OAuth20AccessToken accessToken) throws MalformedClaimException {
        val accessTokenExpiration = NumericDate.fromSeconds(accessToken.getCreationTime().toEpochSecond() + accessToken.getExpiresIn());
        if (claims.getExpirationTime() == null || claims.getExpirationTime().isAfter(accessTokenExpiration)) {
            claims.setExpirationTime(accessTokenExpiration);
        }
    }

    protected void buildAuthenticationContextClassRef(final JwtClaims claims,
                                                      final Authentication authentication) {
        val mfa = getConfigurationContext().getCasProperties().getAuthn().getMfa();
        val oidc = getConfigurationContext().getCasProperties().getAuthn().getOidc();

        val attributes = authentication.getAttributes();
        val mappedAcrValues = org.springframework.util.StringUtils.commaDelimitedListToSet(mfa.getCore().getAuthenticationContextAttribute())
            .stream()
            .filter(attributes::containsKey)
            .map(attribute -> {
                val acrValues = CollectionUtils.toCollection(attributes.get(attribute));
                val authnContexts = oidc.getCore().getAuthenticationContextReferenceMappings();
                val mappings = CollectionUtils.convertDirectedListToMap(authnContexts);
                val acrMapped = acrValues
                    .stream()
                    .map(acrValue ->
                        mappings.entrySet()
                            .stream()
                            .filter(entry -> entry.getValue().equalsIgnoreCase(acrValue.toString()))
                            .map(Map.Entry::getKey)
                            .findFirst()
                            .orElseGet(acrValue::toString))
                    .collect(Collectors.joining(" "));
                LOGGER.debug("ID token acr claim calculated as [{}]", acrMapped);
                return acrMapped;
            })
            .filter(Objects::nonNull)
            .toList();

        if (!mappedAcrValues.isEmpty()) {
            FunctionUtils.doIf(mappedAcrValues.size() == 1,
                    _ -> claims.setStringClaim(OidcConstants.ACR, mappedAcrValues.getFirst()),
                    _ -> claims.setStringListClaim(OidcConstants.ACR, mappedAcrValues))
                .accept(mappedAcrValues);
        }
    }

    private @Nullable Principal buildPrincipalForAttributeFilter(final OAuth20AccessToken accessToken,
                                                                 final RegisteredService registeredService)
            throws Throwable {
        val authentication = accessToken.getAuthentication();
        val attributes = new HashMap<>(authentication.getPrincipal().getAttributes());
        val authnAttributes = getConfigurationContext().getAuthenticationAttributeReleasePolicy()
            .getAuthenticationAttributesForRelease(authentication, registeredService);
        attributes.putAll(authnAttributes);
        return getConfigurationContext().getPrincipalFactory().createPrincipal(authentication.getPrincipal().getId(), attributes);
    }

    protected void collectIdTokenClaims(final Principal principal,
                                        final RegisteredService registeredService,
                                        final JwtClaims claims) {
        val oidc = getConfigurationContext().getCasProperties().getAuthn().getOidc();
        LOGGER.trace("Comparing principal attributes [{}] with supported claims [{}]",
            principal.getAttributes(), oidc.getDiscovery().getClaims());
        principal.getAttributes()
            .entrySet()
            .stream()
            .filter(entry -> {
                if (isClaimSupportedForRelease(entry.getKey(), registeredService)) {
                    LOGGER.trace("Found supported claim [{}]", entry.getKey());
                    return true;
                }
                LOGGER.debug("Claim [{}] is not defined as a supported claim among [{}]. Skipping...",
                    entry.getKey(), oidc.getDiscovery().getClaims());
                return false;
            })
            .forEach(entry -> handleMappedClaimOrDefault(entry.getKey(), registeredService, principal, claims, entry.getValue()));

        if (!claims.hasClaim(OidcConstants.CLAIM_PREFERRED_USERNAME)) {
            handleMappedClaimOrDefault(OidcConstants.CLAIM_PREFERRED_USERNAME,
                registeredService, principal, claims, principal.getId());
        }
        getConfigurationContext().getIdTokenClaimCollectors()
            .forEach(collector -> collector.conclude(registeredService, claims));
    }

    private boolean isClaimSupportedForRelease(final String claimName, final RegisteredService registeredService) {
        val mapper = getConfigurationContext().getAttributeToScopeClaimMapper();
        val mappedClaim = mapper.toMappedClaimName(claimName, registeredService);
        val oidc = getConfigurationContext().getCasProperties().getAuthn().getOidc();
        val claims = oidc.getDiscovery().getClaims();
        LOGGER.trace("Checking if any of [{}] are specified in the list of discovery claims [{}]",
            List.of(claimName, mappedClaim), claims);
        return claims.contains(claimName)
            || claims.contains(mappedClaim)
            || isClaimDefinitionSupportedForRelease(mappedClaim)
            || isClaimReleasedAllowedByScopeFreePolicy(claimName, registeredService)
            || isClaimInternalForProtocol(claimName, registeredService);
    }

    protected boolean isClaimInternalForProtocol(final String claimName, final RegisteredService registeredService) {
        return StringUtils.isNotBlank(claimName)
            && STANDARD_ID_TOKEN_CLAIMS.contains(claimName.toLowerCase(Locale.ROOT));
    }

    protected boolean isClaimReleasedAllowedByScopeFreePolicy(final String claimName, final RegisteredService registeredService) {
        if (registeredService.getAttributeReleasePolicy() instanceof final OidcScopeFreeAttributeReleasePolicy policy) {
            val allowedAttributes = policy.getAllowedAttributes();
            LOGGER.trace("Checking if claim [{}] is allowed by the scope-free policy [{}]", claimName, allowedAttributes);
            return !policy.claimsMustBeDefinedViaDiscovery() && allowedAttributes.contains(claimName);
        }
        if (registeredService.getAttributeReleasePolicy() instanceof final RegisteredServiceChainingAttributeReleasePolicy chain) {
            return chain
                .getPolicies()
                .stream()
                .filter(OidcScopeFreeAttributeReleasePolicy.class::isInstance)
                .map(OidcScopeFreeAttributeReleasePolicy.class::cast)
                .filter(policy -> !policy.claimsMustBeDefinedViaDiscovery())
                .anyMatch(policy -> policy.getAllowedAttributes().contains(claimName));
        }
        return false;
    }

    private boolean isClaimDefinitionSupportedForRelease(final String claimName) {
        val oidc = getConfigurationContext().getCasProperties().getAuthn().getOidc();
        val claims = oidc.getDiscovery().getClaims();
        val definitionName = getConfigurationContext().getAttributeDefinitionStore()
            .locateAttributeDefinitionByName(claimName)
            .filter(OidcAttributeDefinition.class::isInstance)
            .map(AttributeDefinition::getKey)
            .orElse(claimName);
        LOGGER.trace("Checking if attribute definition [{}] is specified in the list of discovery claims [{}]", definitionName, claims);
        return claims.contains(definitionName);
    }

    protected void handleMappedClaimOrDefault(final String claimName,
                                              final RegisteredService registeredService,
                                              final Principal principal,
                                              final JwtClaims claims,
                                              final Object defaultValue) {
        val mapper = getConfigurationContext().getAttributeToScopeClaimMapper();
        val collectionValues = mapper.mapClaim(claimName, registeredService, principal, defaultValue);
        val collectors = getConfigurationContext().getIdTokenClaimCollectors();
        collectors.forEach(collector -> collector.collect(registeredService, claims, claimName, collectionValues));
    }

    protected String getJwtId(final OAuth20AccessToken ticket) {
        var jwtId = ticket.getId();
        if (ticket.getTicketGrantingTicket() != null) {
            jwtId = ticket.getTicketGrantingTicket().getId();
        }
        return DigestUtils.sha512(jwtId);
    }

    /**
     * Hash the access token exactly as the response carries it. Encoding it again would sign or encrypt a second,
     * different token whenever the algorithm is randomized (ES*, PS*, any JWE).
     *
     * @param context           the context
     * @param registeredService the registered service
     * @param claims            the claims
     * @throws Throwable the throwable
     */
    protected void generateAccessTokenHash(final IdTokenGenerationContext context,
                                           final OidcRegisteredService registeredService,
                                           final JwtClaims claims)
            throws Throwable {
        if (context.getResponseType() == OAuth20ResponseTypes.ID_TOKEN) {
            LOGGER.trace("No access token is issued for response type [{}]; the ID token carries no access token hash", context.getResponseType());
            return;
        }
        val encodedAccessToken = Optional.ofNullable(context.getEncodedAccessToken())
            .filter(StringUtils::isNotBlank)
            .orElseGet(() -> encodeAccessToken(context.getAccessToken(), registeredService));
        val jsonWebKey = getConfigurationContext().getIdTokenSigningAndEncryptionService()
            .getJsonWebKeySigningKey(Optional.of(registeredService));

        val alg = getConfigurationContext().getIdTokenSigningAndEncryptionService()
            .getJsonWebKeySigningAlgorithm(registeredService, jsonWebKey);
        val hash = OAuth20TokenHashGenerator.builder()
            .token(encodedAccessToken)
            .algorithm(alg)
            .registeredService(registeredService)
            .build()
            .generate();
        claims.setClaim(OidcConstants.CLAIM_AT_HASH, hash);
    }

    private String encodeAccessToken(final OAuth20AccessToken accessToken, final OidcRegisteredService registeredService) {
        val oidcIssuer = getConfigurationContext().getIssuerService().determineIssuer(Optional.of(registeredService));
        return OAuth20JwtAccessTokenEncoder.toEncodableCipher(getConfigurationContext(), registeredService, accessToken, oidcIssuer)
            .encode(accessToken.getId());
    }

    protected Set<Object> buildAuthenticationMethods(final Authentication authentication) {
        val allAttributes = new HashMap<>(authentication.getAttributes());
        allAttributes.putAll(authentication.getPrincipal().getAttributes());
        return Stream.of(
                AuthenticationHandler.SUCCESSFUL_AUTHENTICATION_HANDLERS,
                AuthenticationManager.AUTHENTICATION_METHOD_ATTRIBUTE,
                OidcConstants.AMR
            )
            .filter(allAttributes::containsKey)
            .map(name -> CollectionUtils.toCollection(allAttributes.get(name)))
            .findFirst()
            .orElseGet(Set::of);
    }
}

