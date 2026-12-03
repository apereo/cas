package org.apereo.cas.oidc.web.controllers.dynareg;

import module java.base;
import org.apereo.cas.configuration.support.Beans;
import org.apereo.cas.oidc.OidcConfigurationContext;
import org.apereo.cas.oidc.OidcConstants;
import org.apereo.cas.oidc.dynareg.OidcClientRegistrationRequest;
import org.apereo.cas.oidc.web.controllers.BaseOidcController;
import org.apereo.cas.services.OidcRegisteredService;
import org.apereo.cas.services.RegisteredServiceProperty;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.services.OAuthRegisteredServiceClientSecret;
import org.apereo.cas.support.oauth.util.OAuth20Utils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.apache.commons.lang3.SerializationException;
import org.apache.commons.lang3.SerializationUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * This is {@link OidcClientConfigurationEndpointController}.
 *
 * @author Misagh Moayyed
 * @since 6.1.0
 */
@Slf4j
@Tag(name = "OpenID Connect")
public class OidcClientConfigurationEndpointController extends BaseOidcController {
    public OidcClientConfigurationEndpointController(final OidcConfigurationContext configurationContext) {
        super(configurationContext);
    }

    /**
     * Answer the registration of the client, as RFC 7592 describes for its client configuration endpoint. An expired
     * client secret is renewed on a copy of the registered client, which is then saved, so that the instance the services
     * manager keeps is not changed before it is saved; a client that cannot be copied is renewed in place.
     *
     * @param clientId the client id
     * @param request  the request
     * @param response the response
     * @return the response entity
     */
    @GetMapping(value = {
        '/' + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.CLIENT_CONFIGURATION_URL,
        "/**/" + OidcConstants.CLIENT_CONFIGURATION_URL
    }, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Handle client configuration request", parameters = @Parameter(name = OAuth20Constants.CLIENT_ID, description = "Client ID", required = true))
    public ResponseEntity<?> handleRequestInternal(
        @RequestParam(name = OAuth20Constants.CLIENT_ID) final String clientId,
        final HttpServletRequest request, final HttpServletResponse response) {

        if (!getConfigurationContext().getIssuerService().validateIssuer(request, List.of(OidcConstants.CLIENT_CONFIGURATION_URL))) {
            val body = OAuth20Utils.getErrorResponseBody(OAuth20Constants.INVALID_REQUEST, "Invalid issuer");
            return ResponseEntity.badRequest().body(body);
        }

        val service = OAuth20Utils.getRegisteredOAuthServiceByClientId(getConfigurationContext().getServicesManager(), clientId);
        if (service instanceof final OidcRegisteredService registeredService) {
            val oidcRegisteredService = copyOf(registeredService);
            if (processClientSecretExpirationIfAny(oidcRegisteredService)) {
                getConfigurationContext().getServicesManager().save(oidcRegisteredService);
            }
            val regResponse = OidcClientRegistrationUtils.getClientRegistrationResponse(oidcRegisteredService, getConfigurationContext());
            return new ResponseEntity<>(regResponse, HttpStatus.OK);
        }
        val body = OAuth20Utils.getErrorResponseBody(OAuth20Constants.INVALID_REQUEST, "Unknown client");
        return ResponseEntity.badRequest().body(body);
    }

    /**
     * Update the client with the metadata sent, as RFC 7592 describes for its client configuration endpoint, here with
     * {@code PATCH}. The update, and the renewal of an expired client secret, are applied to a copy of the registered
     * client, so that the instance the services manager keeps is not changed before the update is saved; an update that
     * cannot be accepted, or of a client that cannot be copied, is answered with {@code invalid_client_metadata} and leaves
     * the client as it was.
     *
     * @param clientId  the client id
     * @param jsonInput the client metadata
     * @param request   the request
     * @param response  the response
     * @return the client registration response
     * @throws Exception the exception
     */
    @PatchMapping(value = {
        '/' + OidcConstants.BASE_OIDC_URL + '/' + OidcConstants.CLIENT_CONFIGURATION_URL,
        "/**/" + OidcConstants.CLIENT_CONFIGURATION_URL
    }, produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Handle client configuration updates",
        parameters = @Parameter(name = OAuth20Constants.CLIENT_ID, in = ParameterIn.QUERY, description = "Client ID", required = true),
        requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(
            description = "Client registration request",
            content = @Content(
                mediaType = MediaType.APPLICATION_JSON_VALUE,
                schema = @Schema(implementation = OidcClientRegistrationRequest.class)
            )
        )
    )
    public ResponseEntity<?> handleUpdates(
        @RequestParam(name = OAuth20Constants.CLIENT_ID) final String clientId,
        @RequestBody(required = false) final String jsonInput,
        final HttpServletRequest request, final HttpServletResponse response)
            throws Exception {

        if (!getConfigurationContext().getIssuerService().validateIssuer(request, List.of(OidcConstants.CLIENT_CONFIGURATION_URL))) {
            val body = OAuth20Utils.getErrorResponseBody(OAuth20Constants.INVALID_REQUEST, "Invalid issuer");
            return new ResponseEntity<>(body, HttpStatus.BAD_REQUEST);
        }
        var service = OAuth20Utils.getRegisteredOAuthServiceByClientId(
            getConfigurationContext().getServicesManager(), clientId, OidcRegisteredService.class);
        if (service != null) {
            try {
                service = SerializationUtils.clone(service);
                if (StringUtils.isNotBlank(jsonInput)) {
                    val registrationRequest = (OidcClientRegistrationRequest) getConfigurationContext()
                        .getClientRegistrationRequestSerializer().from(jsonInput);
                    LOGGER.debug("Received client registration request [{}]", registrationRequest);
                    service = getConfigurationContext().getClientRegistrationRequestTranslator()
                        .translate(registrationRequest, Optional.of(service));
                }
            } catch (final Exception e) {
                LOGGER.warn("Client metadata update of [{}] is refused: [{}]", clientId, e.getMessage());
                val body = OAuth20Utils.getErrorResponseBody("invalid_client_metadata", "Unable to accept client metadata");
                return new ResponseEntity<>(body, HttpStatus.BAD_REQUEST);
            }
            val secretUpdated = processClientSecretExpirationIfAny(service);
            if (StringUtils.isNotBlank(jsonInput) || secretUpdated) {
                getConfigurationContext().getServicesManager().save(service);
            }
            val clientResponse = OidcClientRegistrationUtils.getClientRegistrationResponse(service, getConfigurationContext());
            return new ResponseEntity<>(clientResponse, HttpStatus.OK);
        }
        return ResponseEntity.badRequest().build();
    }

    private static OidcRegisteredService copyOf(final OidcRegisteredService service) {
        try {
            return SerializationUtils.clone(service);
        } catch (final SerializationException e) {
            LOGGER.warn("Client [{}] cannot be copied, so its expired client secret is renewed in place: [{}]", service.getClientId(), e.getMessage());
            return service;
        }
    }

    protected boolean processClientSecretExpirationIfAny(final OidcRegisteredService service) {
        val clientSecretExp = Beans.newDuration(getConfigurationContext().getCasProperties()
            .getAuthn().getOidc().getRegistration().getClientSecretExpiration()).toSeconds();
        if (clientSecretExp > 0) {
            val currentTime = ZonedDateTime.now(ZoneOffset.UTC).truncatedTo(ChronoUnit.SECONDS);
            val expirationDate = currentTime.plusSeconds(clientSecretExp);

            val secrets = service.getClientSecrets()
                .stream()
                .map(secret -> {
                    val expired = getConfigurationContext().getClientSecretValidator().isClientSecretExpired(secret, service);
                    val clientSecretGenerator = getConfigurationContext().getClientSecretGenerator();
                    return expired
                        ? new OAuthRegisteredServiceClientSecret(clientSecretGenerator.getNewString(), expirationDate.toEpochSecond())
                        : secret;
                })
                .collect(Collectors.toList());
            val dynamicRegistrationPropName = RegisteredServiceProperty.RegisteredServiceProperties.OIDC_DYNAMIC_CLIENT_REGISTRATION.getPropertyName();
            if (secrets.isEmpty() && service.getProperties().containsKey(dynamicRegistrationPropName)
                && OidcClientRegistrationUtils.usesClientSecret(service.getTokenEndpointAuthenticationMethod())) {
                val clientSecretGenerator = getConfigurationContext().getClientSecretGenerator().getNewString();
                secrets.add(new OAuthRegisteredServiceClientSecret(clientSecretGenerator, expirationDate.toEpochSecond()));
            }
            service.setClientSecrets(secrets);
            return true;
        }
        return false;
    }
}
