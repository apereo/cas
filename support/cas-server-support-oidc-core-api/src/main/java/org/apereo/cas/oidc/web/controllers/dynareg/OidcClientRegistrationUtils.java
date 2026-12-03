package org.apereo.cas.oidc.web.controllers.dynareg;

import module java.base;
import org.apereo.cas.oidc.OidcConfigurationContext;
import org.apereo.cas.oidc.OidcConstants;
import org.apereo.cas.oidc.dynareg.OidcClientRegistrationResponse;
import org.apereo.cas.oidc.jwks.OidcJsonWebKeyStoreUtils;
import org.apereo.cas.oidc.jwks.generator.OidcJsonWebKeystoreGeneratorService;
import org.apereo.cas.services.OidcRedirectUriUtils;
import org.apereo.cas.services.OidcRegisteredService;
import org.apereo.cas.services.RegisteredServiceProperty;
import org.apereo.cas.services.RegisteredServiceProperty.RegisteredServiceProperties;
import org.apereo.cas.support.oauth.OAuth20ClientAuthenticationMethods;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20GrantTypes;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.services.OAuthRegisteredServiceClientSecret;
import org.apereo.cas.util.DateTimeUtils;
import org.apereo.cas.util.ResourceUtils;
import org.apereo.cas.util.function.FunctionUtils;
import lombok.experimental.UtilityClass;
import lombok.val;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.apache.hc.core5.net.URIBuilder;
import org.jose4j.jwk.JsonWebKeySet;
import org.jspecify.annotations.Nullable;

/**
 * This is {@link OidcClientRegistrationUtils}.
 *
 * @author Misagh Moayyed
 * @since 6.1.0
 */
@UtilityClass
public class OidcClientRegistrationUtils {
    /**
     * The service id of a client registered with the given redirect URIs.
     *
     * @param redirectUris the redirect URIs
     * @return the service id
     * @see OidcRedirectUriUtils#toServiceId(Collection)
     */
    public static String toServiceId(final Collection<String> redirectUris) {
        return OidcRedirectUriUtils.toServiceId(redirectUris);
    }

    /**
     * The redirect URIs a service id matches.
     *
     * @param serviceId the service id
     * @return the redirect URIs
     * @see OidcRedirectUriUtils#toRedirectUris(String)
     */
    public static List<String> toRedirectUris(final String serviceId) {
        return OidcRedirectUriUtils.toRedirectUris(serviceId);
    }

    /**
     * Whether a client that authenticates at the token endpoint with the given method uses a client secret: no method,
     * which CAS treats as a secret sent in the request or in HTTP Basic, or one of the {@code client_secret_*} methods.
     * Public clients ({@code none}) and clients that authenticate with keys or certificates are given no secret
     * (RFC 7591, section 3.2.1).
     *
     * @param tokenEndpointAuthenticationMethod the token endpoint authentication method, if any
     * @return true if the client uses a client secret
     */
    public static boolean usesClientSecret(@Nullable final String tokenEndpointAuthenticationMethod) {
        return StringUtils.isBlank(tokenEndpointAuthenticationMethod)
            || Stream.of(OAuth20ClientAuthenticationMethods.CLIENT_SECRET_BASIC, OAuth20ClientAuthenticationMethods.CLIENT_SECRET_POST,
                    OAuth20ClientAuthenticationMethods.CLIENT_SECRET_JWT)
                .anyMatch(method -> Strings.CI.equals(method.getType(), tokenEndpointAuthenticationMethod));
    }

    /**
     * Gets client registration response.
     *
     * @param registeredService    the registered service
     * @param configurationContext the configuration context
     * @return the client registration response
     */
    public static OidcClientRegistrationResponse getClientRegistrationResponse(
        final OidcRegisteredService registeredService,
        final OidcConfigurationContext configurationContext) {
        val clientResponse = new OidcClientRegistrationResponse();
        clientResponse.setApplicationType(registeredService.getApplicationType());
        clientResponse.setClientId(registeredService.getClientId());

        val decodedSecret = registeredService
            .getClientSecrets()
            .stream()
            .map(secret -> {
                val decoded = configurationContext.getRegisteredServiceCipherExecutor().decode(secret.getValue());
                return new OAuthRegisteredServiceClientSecret(Objects.requireNonNull(decoded), secret.getExpiration());
            })
            .findFirst();

        decodedSecret.ifPresent(secret -> clientResponse.setClientSecret(secret.getValue()));
        clientResponse.setSubjectType(registeredService.getSubjectType());
        clientResponse.setTokenEndpointAuthMethod(registeredService.getTokenEndpointAuthenticationMethod());
        clientResponse.setDpopBoundAccessTokens(registeredService.isDpopBoundAccessTokens() ? Boolean.TRUE : null);
        clientResponse.setTlsClientCertificateBoundAccessTokens(registeredService.isTlsClientCertificateBoundAccessTokens() ? Boolean.TRUE : null);
        clientResponse.setClientName(registeredService.getName());
        clientResponse.setRedirectUris(toRedirectUris(registeredService.getServiceId()));
        clientResponse.setUserInfoSignedResponseAlg(registeredService.getUserInfoSigningAlg());
        clientResponse.setUserInfoEncryptedResponseAlg(registeredService.getUserInfoEncryptedResponseAlg());
        clientResponse.setUserInfoEncryptedResponseEncoding(registeredService.getUserInfoEncryptedResponseEncoding());

        clientResponse.setContacts(
            registeredService.getContacts()
                .stream()
                .map(contact -> StringUtils.defaultIfBlank(contact.getEmail(), contact.getName()))
                .filter(StringUtils::isNotBlank)
                .collect(Collectors.toList())
        );
        clientResponse.setGrantTypes(registeredService.getSupportedGrantTypes().isEmpty()
            ? Arrays.stream(OAuth20GrantTypes.values()).map(type -> type.getType().toLowerCase(Locale.ENGLISH)).collect(Collectors.toList())
            : registeredService.getSupportedGrantTypes().stream().sorted().collect(Collectors.toList()));
        clientResponse.setResponseTypes(registeredService.getSupportedResponseTypes().isEmpty()
            ? Arrays.stream(OAuth20ResponseTypes.values()).map(type -> type.getType().toLowerCase(Locale.ENGLISH)).collect(Collectors.toList())
            : registeredService.getSupportedResponseTypes().stream().sorted().collect(Collectors.toList()));
        if (!registeredService.getScopes().isEmpty()) {
            clientResponse.setScope(String.join(" ", new TreeSet<>(registeredService.getScopes())));
        }

        val validator = configurationContext.getUrlValidator();
        val keystore = OidcJsonWebKeyStoreUtils.resolveJsonWebKeySet(registeredService);
        FunctionUtils.doUnchecked(param -> {
            if (Objects.requireNonNull(validator).isValid(keystore)) {
                clientResponse.setJwksUri(keystore);
            } else if (ResourceUtils.doesResourceExist(keystore)) {
                val res = ResourceUtils.getResourceFrom(keystore);
                val jsonWebKeys = OidcJsonWebKeystoreGeneratorService.toJsonWebKeyStore(res);
                clientResponse.setJwks(jsonWebKeys.toJson());
            } else if (StringUtils.isNotBlank(keystore)) {
                val jwks = new JsonWebKeySet(keystore);
                clientResponse.setJwks(jwks.toJson());
            }
            clientResponse.setLogo(registeredService.getLogo());
            clientResponse.setPolicyUri(registeredService.getInformationUrl());
            clientResponse.setTermsOfUseUri(registeredService.getPrivacyUrl());
            clientResponse.setRedirectUris(toRedirectUris(registeredService.getServiceId()));

            val serverPrefix = configurationContext.getCasProperties().getServer().getPrefix();
            val clientConfigUri = getClientConfigurationUri(registeredService, serverPrefix);
            clientResponse.setRegistrationClientUri(clientConfigUri);
        });
        decodedSecret.ifPresent(secret -> clientResponse.setClientSecretExpiresAt(
            secret.isWithoutExpiration() ? 0L : secret.toEffectiveExpiration().toEpochSecond()));
        val dynamicRegistrationPropName = RegisteredServiceProperty.RegisteredServiceProperties.OIDC_DYNAMIC_CLIENT_REGISTRATION.getPropertyName();
        if (registeredService.getProperties().containsKey(dynamicRegistrationPropName)) {
            val dt = registeredService.getProperties()
                .get(RegisteredServiceProperties.OIDC_DYNAMIC_CLIENT_REGISTRATION_DATE.getPropertyName())
                .getValue(String.class);
            clientResponse.setClientIdIssuedAt(DateTimeUtils.localDateTimeOf(dt).toEpochSecond(ZoneOffset.UTC));
        }
        return clientResponse;
    }

    /**
     * Gets client configuration uri.
     *
     * @param registeredService the registered service
     * @param serverPrefix      the server prefix
     * @return the client configuration uri
     * @throws URISyntaxException the uri syntax exception
     */
    public static String getClientConfigurationUri(final OidcRegisteredService registeredService,
                                                   final String serverPrefix)
            throws URISyntaxException {
        return new URIBuilder(serverPrefix
            .concat('/' + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.CLIENT_CONFIGURATION_URL))
            .addParameter(OAuth20Constants.CLIENT_ID, registeredService.getClientId())
            .build()
            .toString();
    }
}
