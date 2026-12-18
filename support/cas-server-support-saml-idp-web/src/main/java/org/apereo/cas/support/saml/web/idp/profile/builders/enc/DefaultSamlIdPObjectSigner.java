package org.apereo.cas.support.saml.web.idp.profile.builders.enc;

import module java.base;
import org.apereo.cas.configuration.CasConfigurationProperties;
import org.apereo.cas.configuration.model.support.saml.idp.SamlIdPResponseProperties;
import org.apereo.cas.support.saml.SamlException;
import org.apereo.cas.support.saml.SamlIdPUtils;
import org.apereo.cas.support.saml.SamlUtils;
import org.apereo.cas.support.saml.idp.metadata.locator.SamlIdPMetadataCredentialResolver;
import org.apereo.cas.support.saml.idp.metadata.locator.SamlIdPMetadataLocator;
import org.apereo.cas.support.saml.idp.metadata.locator.SamlIdPSamlRegisteredServiceCriterion;
import org.apereo.cas.support.saml.services.SamlRegisteredService;
import org.apereo.cas.support.saml.services.idp.metadata.SamlRegisteredServiceMetadataAdaptor;
import org.apereo.cas.util.DigestUtils;
import org.apereo.cas.util.LoggingUtils;
import org.apereo.cas.util.RegexUtils;
import org.apereo.cas.util.crypto.CertUtils;
import org.apereo.cas.util.crypto.PrivateKeyFactoryBean;
import org.apereo.cas.util.function.FunctionUtils;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.google.common.collect.Sets;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import net.shibboleth.shared.resolver.CriteriaSet;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.tuple.Pair;
import org.jspecify.annotations.Nullable;
import org.opensaml.core.criterion.EntityIdCriterion;
import org.opensaml.messaging.context.MessageContext;
import org.opensaml.saml.common.SAMLObject;
import org.opensaml.saml.common.binding.impl.SAMLOutboundDestinationHandler;
import org.opensaml.saml.common.binding.security.impl.EndpointURLSchemeSecurityHandler;
import org.opensaml.saml.common.binding.security.impl.SAMLOutboundProtocolMessageSigningHandler;
import org.opensaml.saml.criterion.EntityRoleCriterion;
import org.opensaml.saml.criterion.RoleDescriptorCriterion;
import org.opensaml.saml.metadata.criteria.entity.impl.EvaluableEntityRoleEntityDescriptorCriterion;
import org.opensaml.saml.metadata.resolver.MetadataResolver;
import org.opensaml.saml.saml2.core.RequestAbstractType;
import org.opensaml.saml.saml2.metadata.IDPSSODescriptor;
import org.opensaml.saml.saml2.metadata.RoleDescriptor;
import org.opensaml.saml.security.impl.SAMLMetadataSignatureSigningParametersResolver;
import org.opensaml.security.credential.AbstractCredential;
import org.opensaml.security.credential.BasicCredential;
import org.opensaml.security.credential.Credential;
import org.opensaml.security.credential.MutableCredential;
import org.opensaml.security.credential.UsageType;
import org.opensaml.security.criteria.UsageCriterion;
import org.opensaml.security.x509.BasicX509Credential;
import org.opensaml.xmlsec.AlgorithmPolicyConfiguration;
import org.opensaml.xmlsec.SignatureSigningConfiguration;
import org.opensaml.xmlsec.SignatureSigningParameters;
import org.opensaml.xmlsec.config.impl.DefaultSecurityConfigurationBootstrap;
import org.opensaml.xmlsec.context.SecurityParametersContext;
import org.opensaml.xmlsec.criterion.SignatureSigningConfigurationCriterion;
import org.opensaml.xmlsec.impl.BasicSignatureSigningConfiguration;
import org.springframework.core.io.ByteArrayResource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * This is {@link DefaultSamlIdPObjectSigner}.
 *
 * @author Misagh Moayyed
 * @since 5.0.0
 */
@Slf4j
@RequiredArgsConstructor
@Getter
public class DefaultSamlIdPObjectSigner implements SamlIdPObjectSigner {
    private static final int SIGNING_KEYS_CACHE_SIZE = 100;

    private static final Duration SIGNING_KEYS_CACHE_EXPIRATION = Duration.ofHours(1);

    private final MetadataResolver samlIdPMetadataResolver;

    private final CasConfigurationProperties casProperties;

    private final SamlIdPMetadataLocator samlIdPMetadataLocator;

    @Getter(AccessLevel.NONE)
    private volatile @Nullable SamlIdPMetadataCredentialResolver signingCredentialResolver;

    @Getter(AccessLevel.NONE)
    private final Cache<String, PrivateKey> signingPrivateKeys = Caffeine.newBuilder()
        .maximumSize(SIGNING_KEYS_CACHE_SIZE)
        .expireAfterAccess(SIGNING_KEYS_CACHE_EXPIRATION)
        .build();

    private static boolean doesCredentialFingerprintMatch(final AbstractCredential credential,
                                                          final SamlRegisteredService samlRegisteredService) {
        val fingerprint = samlRegisteredService.getSigningCredentialFingerprint();
        if (StringUtils.isNotBlank(fingerprint)) {
            val digest = DigestUtils.digest("SHA-1", Objects.requireNonNull(credential.getPublicKey()).getEncoded());
            val pattern = RegexUtils.createPattern(fingerprint, Pattern.CASE_INSENSITIVE);
            LOGGER.debug("Matching credential fingerprint [{}] against filter [{}] for service [{}]",
                digest, fingerprint, samlRegisteredService.getName());
            return pattern.matcher(digest).find();
        }
        return true;
    }

    private static AbstractCredential finalizeSigningCredential(final MutableCredential credential, final Credential original) {
        credential.setEntityId(original.getEntityId());
        credential.setUsageType(original.getUsageType());
        Objects.requireNonNull(original.getCredentialContextSet())
            .forEach(ctx -> Objects.requireNonNull(credential.getCredentialContextSet()).add(ctx));
        return (AbstractCredential) credential;
    }

    @Override
    public <T extends SAMLObject> T encode(final T samlObject,
                                           final SamlRegisteredService service,
                                           final SamlRegisteredServiceMetadataAdaptor adaptor,
                                           final HttpServletResponse response,
                                           final HttpServletRequest request,
                                           final String binding,
                                           final RequestAbstractType authnRequest,
                                           final MessageContext messageContext)
            throws Exception {
        LOGGER.trace("Attempting to encode [{}] for [{}]", samlObject.getClass().getName(), adaptor.getEntityId());
        val outboundContext = buildOutboundContext(samlObject, adaptor, Pair.of(authnRequest, messageContext), binding);
        prepareSecurityParametersContext(adaptor, outboundContext, service);
        prepareEndpointURLSchemeSecurityHandler(outboundContext);
        prepareSamlOutboundDestinationHandler(outboundContext);
        prepareSamlOutboundProtocolMessageSigningHandler(outboundContext);
        return samlObject;
    }

    /**
     * Prepare saml outbound protocol message signing handler.
     *
     * @param outboundContext the outbound context
     * @throws Exception the exception
     */
    protected void prepareSamlOutboundProtocolMessageSigningHandler(final MessageContext outboundContext) throws Exception {
        LOGGER.trace("Attempting to sign the outbound SAML message...");
        val handler = new SAMLOutboundProtocolMessageSigningHandler();
        handler.setSignErrorResponses(casProperties.getAuthn().getSamlIdp().getResponse().isSignError());
        handler.initialize();
        handler.invoke(outboundContext);
        LOGGER.debug("Signed SAML message successfully");
    }

    /**
     * Prepare saml outbound destination handler.
     *
     * @param outboundContext the outbound context
     * @throws Exception the exception
     */
    protected void prepareSamlOutboundDestinationHandler(final MessageContext outboundContext) throws Exception {
        val handlerDest = new SAMLOutboundDestinationHandler();
        handlerDest.initialize();
        handlerDest.invoke(outboundContext);
    }

    /**
     * Prepare endpoint url scheme security handler.
     *
     * @param outboundContext the outbound context
     * @throws Exception the exception
     */
    protected void prepareEndpointURLSchemeSecurityHandler(final MessageContext outboundContext) throws Exception {
        val handlerEnd = new EndpointURLSchemeSecurityHandler();
        handlerEnd.initialize();
        handlerEnd.invoke(outboundContext);
    }

    /**
     * Prepare security parameters context.
     *
     * @param adaptor         the adaptor
     * @param outboundContext the outbound context
     * @param service         the service
     */
    protected void prepareSecurityParametersContext(
        final SamlRegisteredServiceMetadataAdaptor adaptor,
        final MessageContext outboundContext,
        final SamlRegisteredService service) {
        val secParametersContext = outboundContext.ensureSubcontext(SecurityParametersContext.class);
        val roleDesc = adaptor.getSsoDescriptor();
        val signingParameters = buildSignatureSigningParameters(roleDesc, service);
        Objects.requireNonNull(secParametersContext).setSignatureSigningParameters(signingParameters);
    }

    /**
     * Build the outbound message context the signing handlers run on: a fresh context carrying the object to sign,
     * the peer entity and its endpoint. The context of the request being answered is only read, for the
     * authenticated-peer flag that decides whether an endpoint named by the request can be trusted, and is left
     * as it was, so that it still describes the request after signing.
     *
     * @param <T>                   the type parameter
     * @param samlObject            the saml object to sign
     * @param adaptor               the metadata of the service provider
     * @param authenticationContext the request being answered and its message context
     * @param binding               the binding the object is delivered with
     * @return the outbound context
     * @throws SamlException when no endpoint can be resolved for the binding
     */
    protected <T extends SAMLObject> MessageContext buildOutboundContext(
        final T samlObject,
        final SamlRegisteredServiceMetadataAdaptor adaptor,
        final Pair<? extends RequestAbstractType, MessageContext> authenticationContext,
        final String binding)
            throws SamlException {
        LOGGER.trace("Outbound saml object to use is [{}]", samlObject.getClass().getName());
        val outboundContext = new MessageContext();
        outboundContext.setMessage(samlObject);
        SamlIdPUtils.preparePeerEntitySamlEndpointContext(authenticationContext, outboundContext, adaptor, binding);
        return outboundContext;
    }

    /**
     * Build signature signing parameters signature signing parameters.
     * This is only called when the object must be signed. The outbound signing handler silently skips
     * signing when no parameters are present, so parameters that cannot be resolved (for example, every
     * allowed signature algorithm or reference digest method is blocked, or none fits the signing credential)
     * are refused here rather than letting the object go out unsigned.
     *
     * @param descriptor the descriptor
     * @param service    the service
     * @return the signature signing parameters
     * @throws SamlException if no usable signature signing parameters can be resolved
     */
    protected SignatureSigningParameters buildSignatureSigningParameters(final RoleDescriptor descriptor,
                                                                         final SamlRegisteredService service) {
        return FunctionUtils.doUnchecked(() -> {
            val criteria = new CriteriaSet();
            val signatureSigningConfiguration = getSignatureSigningConfiguration(service);
            criteria.add(new SignatureSigningConfigurationCriterion(signatureSigningConfiguration));
            criteria.add(new RoleDescriptorCriterion(descriptor));

            val resolver = new SAMLMetadataSignatureSigningParametersResolver();
            LOGGER.trace("Resolving signature signing parameters for [{}]", descriptor.getElementQName().getLocalPart());
            val params = resolver.resolveSingle(criteria);
            if (params == null) {
                LOGGER.error("Signing is required for service [{}], but no signature signing parameters can be resolved from "
                        + "signature algorithms [{}], reference digest methods [{}], included algorithms [{}] and excluded algorithms [{}]",
                    service.getName(), signatureSigningConfiguration.getSignatureAlgorithms(),
                    signatureSigningConfiguration.getSignatureReferenceDigestMethods(),
                    signatureSigningConfiguration.getIncludedAlgorithms(), signatureSigningConfiguration.getExcludedAlgorithms());
                throw new SamlException("Unable to resolve signature signing parameters for service " + service.getName());
            }
            LOGGER.trace("""
                    Created signature signing parameters.
                    Signature algorithm: [{}]
                    Signature canonicalization algorithm: [{}]
                    Signature reference digest methods: [{}]
                    Signature reference canonicalization algorithm: [{}]""",
                params.getSignatureAlgorithm(),
                params.getSignatureCanonicalizationAlgorithm(),
                params.getSignatureReferenceDigestMethod(),
                params.getSignatureReferenceCanonicalizationAlgorithm());
            return params;
        });
    }

    /**
     * Gets signature signing configuration.
     * The resolved used is {@link SamlIdPMetadataCredentialResolver} that
     * allows the entire criteria set to be passed to the role descriptor resolver.
     * This behavior allows the passing of {@link SamlIdPSamlRegisteredServiceCriterion}
     * so signing configuration, etc can be fetched for a specific service as an override,
     * if on is in fact defined for the service.
     *
     * @param service the service
     * @return the signature signing configuration
     * @throws Throwable the throwable
     */
    protected SignatureSigningConfiguration getSignatureSigningConfiguration(final SamlRegisteredService service) throws Throwable {
        val config = configureSignatureSigningSecurityConfiguration(service);

        val privateKey = getSigningPrivateKey(service);
        val mdCredentialResolver = getSigningCredentialResolver();

        val criteriaSet = new CriteriaSet();
        criteriaSet.add(new SignatureSigningConfigurationCriterion(config));
        criteriaSet.add(new UsageCriterion(UsageType.SIGNING));

        val entityIdCriteriaSet = new CriteriaSet(
            new EvaluableEntityRoleEntityDescriptorCriterion(IDPSSODescriptor.DEFAULT_ELEMENT_NAME),
            new SamlIdPSamlRegisteredServiceCriterion(service));
        LOGGER.trace("Resolving entity id from SAML2 IdP metadata for signature signing configuration is [{}]", service.getName());
        val entityId = Objects.requireNonNull(samlIdPMetadataResolver.resolveSingle(entityIdCriteriaSet)).getEntityID();
        LOGGER.trace("Resolved entity id from SAML2 IdP metadata is [{}]", entityId);
        criteriaSet.add(new EntityIdCriterion(entityId));
        criteriaSet.add(new EntityRoleCriterion(IDPSSODescriptor.DEFAULT_ELEMENT_NAME));
        criteriaSet.add(new SamlIdPSamlRegisteredServiceCriterion(service));

        LOGGER.trace("Resolved signing credentials based on criteria [{}]", criteriaSet);
        val credentials = Sets.newLinkedHashSet(mdCredentialResolver.resolve(criteriaSet));
        LOGGER.trace("Resolved [{}] signing credentials", credentials.size());

        val finalCredentials = new ArrayList<Credential>();
        credentials.stream()
            .map(creds -> getResolvedSigningCredential(creds, privateKey, service))
            .filter(Objects::nonNull)
            .filter(creds -> doesCredentialFingerprintMatch(creds, service))
            .forEach(finalCredentials::add);

        if (finalCredentials.isEmpty()) {
            LOGGER.error("Unable to locate any signing credentials for service [{}]", service.getName());
            throw new IllegalArgumentException("Unable to locate signing credentials");
        }

        config.setSigningCredentials(finalCredentials);
        LOGGER.trace("Signature signing credentials configured with [{}] credentials", finalCredentials.size());
        return config;
    }

    /**
     * The resolver only delegates to the IdP metadata resolver, which resolves per service on every call,
     * so one instance serves every signature. Concurrent first calls may each build one; any of them will do.
     *
     * @return the signing credential resolver
     * @throws Exception the exception
     */
    protected SamlIdPMetadataCredentialResolver getSigningCredentialResolver() throws Exception {
        var resolver = signingCredentialResolver;
        if (resolver == null) {
            resolver = new SamlIdPMetadataCredentialResolver();
            resolver.setRoleDescriptorResolver(SamlIdPUtils.getRoleDescriptorResolver(samlIdPMetadataResolver,
                casProperties.getAuthn().getSamlIdp().getMetadata().getCore().isRequireValidMetadata()));
            resolver.setKeyInfoCredentialResolver(DefaultSecurityConfigurationBootstrap.buildBasicInlineKeyInfoCredentialResolver());
            resolver.initialize();
            signingCredentialResolver = resolver;
        }
        return resolver;
    }

    /**
     * Gets signing private key. Parsed keys are cached by algorithm and a digest of the key material,
     * so a rotated key is parsed on first use without any invalidation.
     *
     * @param registeredService the registered service
     * @return the signing private key
     * @throws Throwable the throwable
     */
    protected PrivateKey getSigningPrivateKey(final SamlRegisteredService registeredService) throws Throwable {
        val signingKey = samlIdPMetadataLocator.resolveSigningKey(Optional.of(registeredService));
        val algorithm = StringUtils.defaultIfBlank(registeredService.getSigningKeyAlgorithm(),
            casProperties.getAuthn().getSamlIdp().getAlgs().getPrivateKeyAlgName());
        LOGGER.debug("Locating signature signing key for [{}] using algorithm [{}]", registeredService.getMetadataLocation(), algorithm);
        val keyContent = signingKey.exists() ? signingKey.getContentAsByteArray() : ArrayUtils.EMPTY_BYTE_ARRAY;
        return signingPrivateKeys.get(algorithm + '|' + DigestUtils.sha256(keyContent), _ -> FunctionUtils.doUnchecked(() -> {
            val privateKeyFactoryBean = new PrivateKeyFactoryBean();
            privateKeyFactoryBean.setLocation(new ByteArrayResource(keyContent));
            privateKeyFactoryBean.setAlgorithm(algorithm);
            privateKeyFactoryBean.setSingleton(false);
            return privateKeyFactoryBean.getObject();
        }));
    }

    protected BasicSignatureSigningConfiguration configureSignatureSigningSecurityConfiguration(final SamlRegisteredService service) {
        val config = DefaultSecurityConfigurationBootstrap.buildDefaultSignatureSigningConfiguration();
        LOGGER.trace("Default signature signing blocked algorithms: [{}]", config.getExcludedAlgorithms());
        LOGGER.trace("Default signature signing signature algorithms: [{}]", config.getSignatureAlgorithms());
        LOGGER.trace("Default signature signing signature canonicalization algorithm: [{}]", config.getSignatureCanonicalizationAlgorithm());
        LOGGER.trace("Default signature signing allowed algorithms: [{}]", config.getIncludedAlgorithms());
        LOGGER.trace("Default signature signing reference digest methods: [{}]", config.getSignatureReferenceDigestMethods());

        val samlIdp = casProperties.getAuthn().getSamlIdp();
        val globalAlgorithms = samlIdp.getAlgs();

        val overrideSignatureReferenceDigestMethods = service.getSigningSignatureReferenceDigestMethods().isEmpty()
            ? globalAlgorithms.getOverrideSignatureReferenceDigestMethods()
            : service.getSigningSignatureReferenceDigestMethods();
        if (overrideSignatureReferenceDigestMethods != null && !overrideSignatureReferenceDigestMethods.isEmpty()) {
            config.setSignatureReferenceDigestMethods(overrideSignatureReferenceDigestMethods);
        }

        val overrideSignatureAlgorithms = service.getSigningSignatureAlgorithms().isEmpty()
            ? globalAlgorithms.getOverrideSignatureAlgorithms()
            : service.getSigningSignatureAlgorithms();
        if (overrideSignatureAlgorithms != null && !overrideSignatureAlgorithms.isEmpty()) {
            config.setSignatureAlgorithms(overrideSignatureAlgorithms);
        }

        val overrideBlockedSignatureAlgorithms = service.getSigningSignatureBlackListedAlgorithms().isEmpty()
            ? globalAlgorithms.getOverrideBlockedSignatureSigningAlgorithms()
            : service.getSigningSignatureBlackListedAlgorithms();
        if (overrideBlockedSignatureAlgorithms != null && !overrideBlockedSignatureAlgorithms.isEmpty()) {
            config.setExcludedAlgorithms(overrideBlockedSignatureAlgorithms);
        }

        val overrideAllowedAlgorithms = service.getSigningSignatureWhiteListedAlgorithms().isEmpty()
            ? globalAlgorithms.getOverrideAllowedSignatureSigningAlgorithms()
            : service.getSigningSignatureWhiteListedAlgorithms();
        if (overrideAllowedAlgorithms != null && !overrideAllowedAlgorithms.isEmpty()) {
            config.setIncludedAlgorithms(overrideAllowedAlgorithms);
        }

        if (StringUtils.isNotBlank(service.getSigningSignatureCanonicalizationAlgorithm())) {
            config.setSignatureCanonicalizationAlgorithm(service.getSigningSignatureCanonicalizationAlgorithm());
        } else if (StringUtils.isNotBlank(globalAlgorithms.getOverrideSignatureCanonicalizationAlgorithm())) {
            config.setSignatureCanonicalizationAlgorithm(globalAlgorithms.getOverrideSignatureCanonicalizationAlgorithm());
        }
        LOGGER.trace("Finalized signature signing blocked algorithms: [{}]", config.getExcludedAlgorithms());
        LOGGER.trace("Finalized signature signing signature algorithms: [{}]", config.getSignatureAlgorithms());
        LOGGER.trace("Finalized signature signing signature canonicalization algorithm: [{}]", config.getSignatureCanonicalizationAlgorithm());
        LOGGER.trace("Finalized signature signing allowed algorithms: [{}]", config.getIncludedAlgorithms());
        LOGGER.trace("Finalized signature signing reference digest methods: [{}]", config.getSignatureReferenceDigestMethods());

        if (StringUtils.isNotBlank(service.getWhiteListBlackListPrecedence())) {
            val precedence = AlgorithmPolicyConfiguration.Precedence.valueOf(service.getWhiteListBlackListPrecedence().trim().toUpperCase(Locale.ENGLISH));
            config.setIncludeExcludePrecedence(precedence);
        }
        return config;
    }

    protected @Nullable AbstractCredential getResolvedSigningCredential(final Credential credential,
                                                                        final PrivateKey privateKey,
                                                                        final SamlRegisteredService service) {
        try {
            val samlIdp = casProperties.getAuthn().getSamlIdp();
            val credType = SamlIdPResponseProperties.SignatureCredentialTypes.valueOf(
                StringUtils.defaultIfBlank(service.getSigningCredentialType(),
                    samlIdp.getResponse().getCredentialType().name()).toUpperCase(Locale.ENGLISH));
            LOGGER.trace("Requested credential type [{}] is found for service [{}]", credType, service.getName());

            return switch (credType) {
                case BASIC -> {
                    LOGGER.debug("Building credential signing key [{}] based on requested credential type", credType);
                    if (credential.getPublicKey() == null) {
                        throw new IllegalArgumentException("Unable to identify the public key from the signing credential");
                    }
                    yield finalizeSigningCredential(new BasicCredential(credential.getPublicKey(), privateKey), credential);
                }
                case X509 -> {
                    if (credential instanceof final BasicX509Credential value) {
                        val certificate = value.getEntityCertificate();
                        LOGGER.debug("Locating signature signing certificate from credential [{}]", CertUtils.toString(certificate));
                        yield finalizeSigningCredential(new BasicX509Credential(certificate, privateKey), credential);
                    }
                    val signingCert = samlIdPMetadataLocator.resolveSigningCertificate(Optional.of(service));
                    LOGGER.debug("Locating signature signing certificate file from [{}]", signingCert);
                    val certificate = SamlUtils.readCertificate(signingCert);
                    yield finalizeSigningCredential(new BasicX509Credential(certificate, privateKey), credential);
                }
            };
        } catch (final Throwable e) {
            LoggingUtils.error(LOGGER, e);
        }
        return null;
    }
}
