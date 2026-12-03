package org.apereo.cas.oidc.web.controllers.dynareg;

import module java.base;
import org.apereo.cas.configuration.support.Beans;
import org.apereo.cas.oidc.OidcConfigurationContext;
import org.apereo.cas.oidc.OidcConstants;
import org.apereo.cas.oidc.dynareg.OidcClientIdMetadataDocumentFetcher;
import org.apereo.cas.oidc.dynareg.OidcClientRegistrationRequest;
import org.apereo.cas.oidc.profile.OidcUserProfileSigningAndEncryptionService;
import org.apereo.cas.services.DefaultRegisteredServiceContact;
import org.apereo.cas.services.DefaultRegisteredServiceMultifactorPolicy;
import org.apereo.cas.services.OidcBackchannelTokenDeliveryModes;
import org.apereo.cas.services.OidcRedirectUriUtils;
import org.apereo.cas.services.OidcRegisteredService;
import org.apereo.cas.services.OidcSubjectTypes;
import org.apereo.cas.services.PairwiseOidcRegisteredServiceUsernameAttributeProvider;
import org.apereo.cas.support.oauth.OAuth20ClientAuthenticationMethods;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.services.OAuthRegisteredServiceClientSecret;
import org.apereo.cas.util.CollectionUtils;
import org.apereo.cas.util.RandomUtils;
import org.apereo.cas.util.function.FunctionUtils;
import org.apereo.cas.util.serialization.JacksonObjectMapperFactory;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jose4j.jws.AlgorithmIdentifiers;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.util.Assert;
import tools.jackson.databind.ObjectMapper;

/**
 * This is {@link OidcDefaultClientRegistrationRequestTranslator}. A registration request is validated before the client
 * it updates, which may be the very instance the services manager hands out, is changed, so that a refused update leaves
 * the client as it was. The {@code sector_identifier_uri} of a client is fetched with the protections of client ID
 * metadata documents: public addresses only, no redirects, a single attempt, a bounded size and a timeout. A client is
 * given the scopes it asks for that discovery advertises, or all of them when it asks for none, but never the scopes that
 * register or configure clients, and {@code offline_access} only with the {@code refresh_token} grant.
 *
 * @author Misagh Moayyed
 * @since 6.6.0
 */
@RequiredArgsConstructor
@Slf4j
public class OidcDefaultClientRegistrationRequestTranslator implements OidcClientRegistrationRequestTranslator {
    /**
     * The largest sector identifier document read, in bytes.
     */
    public static final int MAXIMUM_SECTOR_IDENTIFIER_DOCUMENT_SIZE = 64 * 1024;

    private static final ObjectMapper MAPPER = JacksonObjectMapperFactory.builder()
        .defaultTypingEnabled(false).build().toObjectMapper();

    private static final int GENERATED_CLIENT_NAME_LENGTH = 8;

    private static final int PAIRWISE_SUBJECT_SALT_LENGTH = 32;

    private static final Set<String> REGISTRATION_SCOPES = Set.of(OidcConstants.CLIENT_REGISTRATION_SCOPE, OidcConstants.CLIENT_CONFIGURATION_SCOPE);

    private final ObjectProvider<OidcConfigurationContext> configurationContext;

    private final OidcClientIdMetadataDocumentFetcher sectorIdentifierDocumentFetcher;

    @Override
    public OidcRegisteredService translate(
        final OidcClientRegistrationRequest registrationRequest,
        final Optional<OidcRegisteredService> givenService)
            throws Exception {

        val context = configurationContext.getObject();

        val containsFragment = registrationRequest.getRedirectUris()
            .stream()
            .anyMatch(uri -> uri.contains("#"));
        if (containsFragment) {
            throw new IllegalArgumentException("Redirect URI cannot contain a fragment");
        }
        validate(registrationRequest);

        val registeredService = givenService.orElseGet(OidcRegisteredService::new);
        if (StringUtils.isNotBlank(registrationRequest.getClientName())) {
            registeredService.setName(registrationRequest.getClientName());
        } else if (StringUtils.isBlank(registeredService.getName())) {
            registeredService.setName(RandomUtils.randomAlphabetic(GENERATED_CLIENT_NAME_LENGTH));
        }

        registeredService.setServiceId(OidcClientRegistrationUtils.toServiceId(registrationRequest.getRedirectUris()));

        registeredService.setSectorIdentifierUri(registrationRequest.getSectorIdentifierUri());
        registeredService.setSubjectType(registrationRequest.getSubjectType());
        processPairwiseSubjects(context, registeredService);

        if (StringUtils.isNotBlank(registrationRequest.getJwksUri())) {
            if (context.getUrlValidator().isValid(registrationRequest.getJwksUri())) {
                registeredService.setJwks(registrationRequest.getJwksUri());
            }
        } else {
            val jwks = registrationRequest.getJwks();
            if (jwks != null && !jwks.getJsonWebKeys().isEmpty()) {
                jwks.getJsonWebKeys()
                    .stream()
                    .filter(key -> StringUtils.isBlank(key.getKeyId()))
                    .forEach(key -> key.setKeyId(RandomUtils.randomAlphabetic(6)));
                registeredService.setJwks(jwks.toJson());
            }
        }

        FunctionUtils.doIfNotBlank(registrationRequest.getTokenEndpointAuthMethod(),
            _ -> registeredService.setTokenEndpointAuthenticationMethod(registrationRequest.getTokenEndpointAuthMethod()));
        registeredService.setDpopBoundAccessTokens(registrationRequest.isDpopBoundAccessTokens());
        registeredService.setTlsClientCertificateBoundAccessTokens(registrationRequest.isTlsClientCertificateBoundAccessTokens());

        if (StringUtils.isBlank(registeredService.getClientId())) {
            registeredService.setClientId(context.getClientIdGenerator().getNewString());
        }
        if (!OidcClientRegistrationUtils.usesClientSecret(registeredService.getTokenEndpointAuthenticationMethod())) {
            registeredService.setClientSecrets(new ArrayList<>());
        } else if (registeredService.getClientSecrets() == null || registeredService.getClientSecrets().isEmpty()) {
            val clientSecret = context.getClientSecretGenerator().getNewString();
            val encodedSecret = context.getRegisteredServiceCipherExecutor().encode(clientSecret);
            registeredService.setClientSecrets(CollectionUtils.wrapList(OAuthRegisteredServiceClientSecret.withoutExpiration(encodedSecret)));
        }
        registeredService.setEvaluationOrder(0);
        val urls = org.springframework.util.StringUtils.collectionToCommaDelimitedString(
            registrationRequest.getPostLogoutRedirectUris());
        registeredService.setLogoutUrl(urls);

        FunctionUtils.doIfNotBlank(registrationRequest.getLogo(), _ -> registeredService.setLogo(registrationRequest.getLogo()));
        FunctionUtils.doIfNotBlank(registrationRequest.getPolicyUri(), _ -> registeredService.setInformationUrl(registrationRequest.getPolicyUri()));
        FunctionUtils.doIfNotBlank(registrationRequest.getTermsOfUseUri(), _ -> registeredService.setPrivacyUrl(registrationRequest.getTermsOfUseUri()));

        processUserInfoSigningAndEncryption(registrationRequest, registeredService);
        processScopesAndResponsesAndGrants(registrationRequest, registeredService);

        if (!registrationRequest.getDefaultAcrValues().isEmpty()) {
            val multifactorPolicy = new DefaultRegisteredServiceMultifactorPolicy();
            multifactorPolicy.setMultifactorAuthenticationProviders(new HashSet<>(registrationRequest.getDefaultAcrValues()));
            registeredService.setMultifactorAuthenticationPolicy(multifactorPolicy);
        }

        processIdTokenSigningAndEncryption(registrationRequest, registeredService);
        processIntrospectionSigningAndEncryption(registrationRequest, registeredService);
        processContacts(registrationRequest, registeredService);
        processTlsClientAuthentication(registrationRequest, registeredService);
        processClientSecretExpiration(context, registeredService);
        processClientBackchannelAuthentication(registrationRequest, registeredService);

        registeredService.setDescription("Registered service ".concat(registeredService.getName()));
        return registeredService;
    }

    /**
     * Give a client that asks for pairwise subject identifiers a generator of them. A client without one gets a generator
     * without a salt of its own when the pairwise subject salt of CAS is defined, which then applies, or else one with a
     * random salt that is kept with the client. A client that has one keeps it, as an administrator may have defined it,
     * and its identifiers stay as they are; only a generator without a salt gets a random one when CAS has none.
     *
     * @param context           the configuration context
     * @param registeredService the client
     */
    private static void processPairwiseSubjects(final OidcConfigurationContext context, final OidcRegisteredService registeredService) {
        if (!Strings.CI.equals(OidcSubjectTypes.PAIRWISE.getType(), registeredService.getSubjectType())) {
            return;
        }
        val salt = PairwiseOidcRegisteredServiceUsernameAttributeProvider.getPairwiseSubjectSalt(context.getApplicationContext().getEnvironment());
        if (!(registeredService.getUsernameAttributeProvider() instanceof PairwiseOidcRegisteredServiceUsernameAttributeProvider)) {
            registeredService.setUsernameAttributeProvider(StringUtils.isNotBlank(salt)
                ? new PairwiseOidcRegisteredServiceUsernameAttributeProvider()
                : PairwiseOidcRegisteredServiceUsernameAttributeProvider.withSalt(RandomUtils.randomAlphanumeric(PAIRWISE_SUBJECT_SALT_LENGTH)));
        } else if (StringUtils.isBlank(salt)) {
            PairwiseOidcRegisteredServiceUsernameAttributeProvider.assignSaltIfMissing(registeredService,
                RandomUtils.randomAlphanumeric(PAIRWISE_SUBJECT_SALT_LENGTH));
        }
    }

    private static void processClientBackchannelAuthentication(final OidcClientRegistrationRequest registrationRequest,
                                                               final OidcRegisteredService registeredService) {
        registeredService.setBackchannelTokenDeliveryMode(registrationRequest.getBackchannelTokenDeliveryMode());
        registeredService.setBackchannelUserCodeParameterSupported(registrationRequest.isBackchannelUserCodeParameterSupported());
        registeredService.setBackchannelClientNotificationEndpoint(registrationRequest.getBackchannelClientNotificationEndpoint());
        registeredService.setBackchannelAuthenticationRequestSigningAlg(registrationRequest.getBackchannelAuthenticationRequestSigningAlg());
    }

    private static void processTlsClientAuthentication(final OidcClientRegistrationRequest registrationRequest,
                                                       final OidcRegisteredService registeredService) {
        FunctionUtils.doIfNotNull(registrationRequest.getTlsClientAuthSanDns(), registeredService::setTlsClientAuthSanDns);
        FunctionUtils.doIfNotNull(registrationRequest.getTlsClientAuthSanEmail(), registeredService::setTlsClientAuthSanEmail);
        FunctionUtils.doIfNotNull(registrationRequest.getTlsClientAuthSanIp(), registeredService::setTlsClientAuthSanIp);
        FunctionUtils.doIfNotNull(registrationRequest.getTlsClientAuthSanUri(), registeredService::setTlsClientAuthSanUri);
        FunctionUtils.doIfNotNull(registrationRequest.getTlsClientAuthSubjectDn(), registeredService::setTlsClientAuthSubjectDn);
    }

    private Set<String> determineScopes(final OidcClientRegistrationRequest registrationRequest, final Collection<String> grantTypes) {
        val discovery = configurationContext.getObject().getCasProperties().getAuthn().getOidc().getDiscovery();
        val scopes = new HashSet<>(discovery.getScopes());
        scopes.removeAll(REGISTRATION_SCOPES);
        if (!grantTypes.contains(OAuth20GrantTypes.REFRESH_TOKEN.getType())) {
            scopes.remove(OidcConstants.StandardScopes.OFFLINE_ACCESS.getScope());
        }
        if (StringUtils.isNotBlank(registrationRequest.getScope())) {
            scopes.retainAll(List.of(registrationRequest.getScope().trim().split("\\s+")));
        }
        return scopes;
    }

    private void processScopesAndResponsesAndGrants(final OidcClientRegistrationRequest registrationRequest,
                                                    final OidcRegisteredService registeredService) {
        FunctionUtils.doIfNotNull(registrationRequest.getGrantTypes(),
            _ -> registeredService.setSupportedGrantTypes(new HashSet<>(registrationRequest.getGrantTypes())));
        FunctionUtils.doIfNotNull(registrationRequest.getResponseTypes(),
            _ -> registeredService.setSupportedResponseTypes(new HashSet<>(registrationRequest.getResponseTypes())));

        if (registeredService.getSupportedGrantTypes().isEmpty()) {
            registeredService.setSupportedGrantTypes(CollectionUtils.wrapHashSet(OAuth20GrantTypes.AUTHORIZATION_CODE.getType()));
        }
        if (registeredService.getSupportedResponseTypes().isEmpty()) {
            registeredService.setSupportedResponseTypes(CollectionUtils.wrapHashSet(OAuth20ResponseTypes.CODE.getType()));
        }

        val refreshTokens = registeredService.getSupportedGrantTypes().contains(OAuth20GrantTypes.REFRESH_TOKEN.getType());
        registeredService.setScopes(determineScopes(registrationRequest, registeredService.getSupportedGrantTypes()));
        registeredService.setGenerateRefreshToken(refreshTokens);
        if (refreshTokens && Strings.CI.equals(OAuth20ClientAuthenticationMethods.NONE.getType(), registeredService.getTokenEndpointAuthenticationMethod())) {
            registeredService.setRenewRefreshToken(true);
        }
    }

    private static void processUserInfoSigningAndEncryption(final OidcClientRegistrationRequest registrationRequest,
                                                            final OidcRegisteredService registeredService) {
        if (!Strings.CI.equals("none", registrationRequest.getUserInfoSignedResponseAlg())) {
            registeredService.setUserInfoSigningAlg(registrationRequest.getUserInfoSignedResponseAlg());
        }
        registeredService.setUserInfoEncryptedResponseAlg(registrationRequest.getUserInfoEncryptedResponseAlg());
        if (StringUtils.isNotBlank(registeredService.getUserInfoEncryptedResponseAlg())) {
            if (StringUtils.isBlank(registrationRequest.getUserInfoEncryptedResponseEncoding())) {
                registeredService.setUserInfoEncryptedResponseEncoding(
                    OidcUserProfileSigningAndEncryptionService.USER_INFO_RESPONSE_ENCRYPTION_ENCODING_DEFAULT);
            } else {
                registeredService.setUserInfoEncryptedResponseEncoding(registrationRequest.getUserInfoEncryptedResponseEncoding());
            }
        }
    }

    private static void processIntrospectionSigningAndEncryption(final OidcClientRegistrationRequest registrationRequest,
                                                                 final OidcRegisteredService registeredService) {
        FunctionUtils.doIfNotBlank(registrationRequest.getIntrospectionSignedResponseAlg(),
            _ -> registeredService.setIntrospectionSignedResponseAlg(registrationRequest.getIntrospectionSignedResponseAlg()));

        FunctionUtils.doIfNotBlank(registrationRequest.getIntrospectionEncryptedResponseAlg(),
            _ -> registeredService.setIntrospectionEncryptedResponseAlg(registrationRequest.getIntrospectionEncryptedResponseAlg()));

        FunctionUtils.doIfNotBlank(registrationRequest.getIntrospectionEncryptedResponseEncoding(),
            _ -> registeredService.setIntrospectionEncryptedResponseEncoding(registrationRequest.getIntrospectionEncryptedResponseEncoding()));
    }

    /**
     * ID tokens are always signed: a client that asks for {@code none} as the ID token signing algorithm is not accepted.
     *
     * @param registrationRequest the registration request
     * @param registeredService   the registered service
     */
    private static void processIdTokenSigningAndEncryption(final OidcClientRegistrationRequest registrationRequest,
                                                           final OidcRegisteredService registeredService) {
        if (Strings.CI.equals(AlgorithmIdentifiers.NONE, registrationRequest.getIdTokenSignedResponseAlg())) {
            throw new IllegalArgumentException("Unsigned ID tokens are not issued");
        }

        FunctionUtils.doIfNotBlank(registrationRequest.getIdTokenSignedResponseAlg(), registeredService::setIdTokenSigningAlg);
        
        if (StringUtils.isNotBlank(registrationRequest.getIdTokenEncryptedResponseAlg())) {
            registeredService.setIdTokenEncryptionAlg(registrationRequest.getIdTokenEncryptedResponseAlg());
            registeredService.setEncryptIdToken(true);
        }

        if (StringUtils.isNotBlank(registrationRequest.getIdTokenEncryptedResponseEncoding())) {
            registeredService.setIdTokenEncryptionEncoding(registrationRequest.getIdTokenEncryptedResponseEncoding());
            registeredService.setEncryptIdToken(true);
        }
    }

    private static void processClientSecretExpiration(final OidcConfigurationContext context,
                                                      final OidcRegisteredService registeredService) {
        val clientSecretExp = Beans.newDuration(context.getCasProperties()
            .getAuthn().getOidc().getRegistration().getClientSecretExpiration()).toSeconds();
        if (clientSecretExp > 0) {
            val currentTime = ZonedDateTime.now(ZoneOffset.UTC);
            val expirationDate = currentTime.plusSeconds(clientSecretExp);
            LOGGER.debug("Client secret shall expire at [{}] while now is [{}]", expirationDate, currentTime);
            val secrets = registeredService.getClientSecrets()
                .stream()
                .map(secret -> {
                    if (secret.hasClientSecretExpired(registeredService)) {
                        val clientSecret = context.getClientSecretGenerator().getNewString();
                        val encodedSecret = context.getRegisteredServiceCipherExecutor().encode(clientSecret);
                        return new OAuthRegisteredServiceClientSecret(encodedSecret, expirationDate);
                    }
                    if (secret.isWithoutExpiration()) {
                        return secret.expireAt(expirationDate);
                    }
                    return secret;
                })
                .collect(Collectors.toList());
            registeredService.setClientSecrets(secrets);
        }
    }

    private static void processContacts(final OidcClientRegistrationRequest registrationRequest,
                                        final OidcRegisteredService registeredService) {
        registeredService.getContacts().clear();
        registrationRequest.getContacts().forEach(givenContact -> {
            val contact = new DefaultRegisteredServiceContact();
            if (givenContact.contains("@")) {
                contact.setEmail(givenContact);
                contact.setName(givenContact.substring(0, givenContact.indexOf('@')));
            } else {
                contact.setName(givenContact);
            }
            registeredService.getContacts().add(contact);
        });
    }

    /**
     * Validate the registration, before any client is changed. A {@code sector_identifier_uri} must be an {@code https}
     * URL whose JSON array lists every redirect URI of the client (OpenID Connect Dynamic Client Registration 1.0,
     * section 5); one that cannot be fetched with the protections of client ID metadata documents, or does not list them,
     * refuses the registration. A client that asks for pairwise subject identifiers with redirect URIs on several hosts
     * must register a {@code sector_identifier_uri} (OpenID Connect Core 1.0, section 8.1), or the host it is given
     * identifiers for could be the host of another client; sectors are read as they are when identifiers are calculated:
     * a web redirect URI is in the sector of its host and any other one in the client's own, so that mixing them needs a
     * sector identifier URI too, and a web redirect URI whose host cannot be read is refused.
     *
     * @param registrationRequest the registration request
     * @throws Exception when the registration is not valid
     */
    private void validate(final OidcClientRegistrationRequest registrationRequest) throws Exception {
        val context = configurationContext.getObject();
        val sectorIdentifierUri = registrationRequest.getSectorIdentifierUri();
        if (StringUtils.isNotBlank(sectorIdentifierUri)) {
            validateSectorIdentifierUri(sectorIdentifierUri, registrationRequest.getRedirectUris());
        } else if (Strings.CI.equals(OidcSubjectTypes.PAIRWISE.getType(), registrationRequest.getSubjectType())
            && OidcRedirectUriUtils.toSectors(registrationRequest.getRedirectUris()).size() > 1) {
            throw new IllegalArgumentException("Pairwise subject identifiers for redirect uris on several hosts need a sector identifier uri");
        }

        val oidc = context.getCasProperties().getAuthn().getOidc();
        val authenticationMethod = registrationRequest.getTokenEndpointAuthMethod();
        if (StringUtils.isNotBlank(authenticationMethod)
            && !context.getDiscoverySettings().getTokenEndpointAuthMethodsSupported().contains(authenticationMethod)) {
            throw new IllegalArgumentException("Unsupported token endpoint authentication method " + authenticationMethod);
        }
        if (StringUtils.isNotBlank(registrationRequest.getScope())) {
            val grantTypes = Objects.requireNonNullElseGet(registrationRequest.getGrantTypes(), List::<String>of);
            Assert.notEmpty(determineScopes(registrationRequest, grantTypes), "None of the requested scopes can be granted to the client");
        }
        if (!oidc.getRegistration().getDynamicClientRegistrationMode().isProtected()
            && (StringUtils.isNotBlank(registrationRequest.getPolicyUri()) || StringUtils.isNotBlank(registrationRequest.getLogo()))) {
            val hosts = registrationRequest.getRedirectUris()
                .stream()
                .map(uri -> FunctionUtils.doUnchecked(() -> new URI(uri).getHost())).toList();
            if (StringUtils.isNotBlank(registrationRequest.getLogo())) {
                val logo = new URI(registrationRequest.getLogo()).getHost();
                if (!hosts.contains(logo)) {
                    throw new IllegalArgumentException("Invalid logo uri from an unknown host");
                }
            }

            if (StringUtils.isNotBlank(registrationRequest.getPolicyUri())) {
                val policy = new URI(registrationRequest.getPolicyUri()).getHost();
                if (!hosts.contains(policy)) {
                    throw new IllegalArgumentException("Invalid policy uri from an unknown host");
                }
            }
        }

        if (Strings.CI.equalsAny(registrationRequest.getBackchannelTokenDeliveryMode(),
            OidcBackchannelTokenDeliveryModes.PUSH.getMode(), OidcBackchannelTokenDeliveryModes.PING.getMode())) {
            Assert.hasText(registrationRequest.getBackchannelClientNotificationEndpoint(),
                "Backchannel client notification endpoint must be specified");
            Assert.isTrue(Strings.CI.startsWith(registrationRequest.getBackchannelClientNotificationEndpoint(), "https://"),
                "Backchannel client notification endpoint MUST be an HTTPS url");
        }
    }

    /**
     * Fetch the sector identifier document, which must list every redirect URI. Its host, the sector of the client, must
     * be read the same way when the document is fetched and when identifiers are calculated.
     *
     * @param sectorIdentifierUri the sector identifier URI
     * @param redirectUris        the redirect URIs of the client
     */
    private void validateSectorIdentifierUri(final String sectorIdentifierUri, final List<String> redirectUris) {
        if (!Strings.CI.startsWith(sectorIdentifierUri, "https://")) {
            throw new IllegalArgumentException("Sector identifier uri must be an https URL");
        }
        val urls = readSectorIdentifierDocument(sectorIdentifierUri);
        if (!urls.containsAll(redirectUris)) {
            throw new IllegalArgumentException("Invalid sector identifier uri");
        }
    }

    private List<String> readSectorIdentifierDocument(final String sectorIdentifierUri) {
        try {
            val uri = new URI(sectorIdentifierUri);
            val host = OidcRedirectUriUtils.toHost(sectorIdentifierUri);
            if (host.isEmpty() || !host.get().equals(uri.getHost())) {
                throw new IllegalArgumentException("Sector identifier uri has no host that can be read");
            }
            val document = sectorIdentifierDocumentFetcher.fetch(uri);
            val expectedType = MAPPER.getTypeFactory().constructParametricType(List.class, String.class);
            return MAPPER.readValue(document.json(), expectedType);
        } catch (final Exception e) {
            LOGGER.warn("Sector identifier uri [{}] cannot be fetched or read: [{}]", sectorIdentifierUri, e.getMessage());
            throw new IllegalArgumentException("Sector identifier uri cannot be fetched", e);
        }
    }

}
