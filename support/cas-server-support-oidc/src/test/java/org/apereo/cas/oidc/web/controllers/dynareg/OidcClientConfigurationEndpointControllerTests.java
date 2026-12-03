package org.apereo.cas.oidc.web.controllers.dynareg;

import module java.base;
import org.apereo.cas.oidc.AbstractOidcTests;
import org.apereo.cas.oidc.OidcConstants;
import org.apereo.cas.services.DefaultRegisteredServiceExpirationPolicy;
import org.apereo.cas.services.OidcRegisteredService;
import org.apereo.cas.support.oauth.OAuth20Constants;
import lombok.val;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * This is {@link OidcClientConfigurationEndpointControllerTests}.
 *
 * @author Misagh Moayyed
 * @since 6.2.0
 */
@Tag("OIDCWeb")
class OidcClientConfigurationEndpointControllerTests {

    @Nested
    @TestPropertySource(properties = "cas.authn.oidc.registration.dynamic-client-registration-enabled=false")
    class DisabledTests extends AbstractOidcTests {
        @Test
        void verifyOperation() throws Throwable {
            val clientId = UUID.randomUUID().toString();
            val accessToken = getAccessToken(clientId, Set.of(OidcConstants.CLIENT_CONFIGURATION_SCOPE));
            ticketRegistry.addTicket(accessToken);
            mockMvc
                .perform(get("/cas/oidc/" + OidcConstants.CLIENT_CONFIGURATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, clientId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer %s".formatted(accessToken.getId()))
                    .accept(MediaType.APPLICATION_JSON)
                    .with(withHttpRequestProcessor())
                )
                .andExpect(status().isNotImplemented());

            mockMvc
                .perform(patch("/cas/oidc/" + OidcConstants.CLIENT_CONFIGURATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, clientId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer %s".formatted(accessToken.getId()))
                    .accept(MediaType.APPLICATION_JSON)
                    .with(withHttpRequestProcessor())
                )
                .andExpect(status().isNotImplemented());
        }
    }

    @Nested
    @TestPropertySource(properties = {
        "cas.authn.oidc.registration.dynamic-client-registration-enabled=true",
        "cas.authn.oidc.registration.client-secret-expiration=PT1H"
    })
    class DefaultTests extends AbstractOidcTests {
        @Test
        void verifyBadEndpointRequest() throws Throwable {
            val clientId = UUID.randomUUID().toString();
            val accessToken = getAccessToken(clientId, Set.of(OidcConstants.CLIENT_CONFIGURATION_SCOPE));
            mockMvc
                .perform(get("/cas/oidc/" + OidcConstants.CLIENT_CONFIGURATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, clientId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer %s".formatted(UUID.randomUUID().toString()))
                    .accept(MediaType.APPLICATION_JSON)
                    .with(withHttpRequestProcessor())
                )
                .andExpect(status().isUnauthorized());

            ticketRegistry.addTicket(accessToken);
            mockMvc
                .perform(get("/cas/oidc/" + OidcConstants.CLIENT_CONFIGURATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, clientId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer %s".formatted(accessToken.getId()))
                    .accept(MediaType.APPLICATION_JSON)
                    .with(withHttpRequestProcessor())
                    .with(r -> {
                        r.setServerName("sso2.example.org");
                        return r;
                    })
                )
                .andExpect(status().isBadRequest());

            mockMvc
                .perform(patch("/cas/oidc/" + OidcConstants.CLIENT_CONFIGURATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, clientId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer %s".formatted(accessToken.getId()))
                    .accept(MediaType.APPLICATION_JSON)
                    .with(withHttpRequestProcessor())
                    .with(r -> {
                        r.setServerName("sso2.example.org");
                        return r;
                    })
                )
                .andExpect(status().isBadRequest());

            mockMvc
                .perform(get("/cas/oidc/" + OidcConstants.CLIENT_CONFIGURATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, UUID.randomUUID().toString())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer %s".formatted(accessToken.getId()))
                    .accept(MediaType.APPLICATION_JSON)
                    .with(withHttpRequestProcessor())
                )
                .andExpect(status().isUnauthorized());
        }

        @Test
        void verifyGetOperation() throws Throwable {
            val clientId = UUID.randomUUID().toString();
            val service = getOidcRegisteredService(clientId);
            service.markAsDynamicallyRegistered();
            service.setExpirationPolicy(new DefaultRegisteredServiceExpirationPolicy(
                ZonedDateTime.now(Clock.systemUTC()).toString()));
            servicesManager.save(service);
            val accessToken = getAccessToken(clientId, Set.of(OidcConstants.CLIENT_CONFIGURATION_SCOPE));
            ticketRegistry.addTicket(accessToken);
            mockMvc
                .perform(get("/cas/oidc/" + OidcConstants.CLIENT_CONFIGURATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, clientId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer %s".formatted(accessToken.getId()))
                    .accept(MediaType.APPLICATION_JSON)
                    .with(withHttpRequestProcessor())
                )
                .andExpect(status().isOk());

            service.getClientSecrets().clear();
            servicesManager.save(service);
            mockMvc
                .perform(get("/cas/oidc/" + OidcConstants.CLIENT_CONFIGURATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, clientId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer %s".formatted(accessToken.getId()))
                    .accept(MediaType.APPLICATION_JSON)
                    .with(withHttpRequestProcessor())
                )
                .andExpect(status().isOk());
        }

        @Test
        void verifyRejectsCrossClientReadAndWrite() throws Throwable {
            val tokenClientId = UUID.randomUUID().toString();
            val requestedClientId = UUID.randomUUID().toString();
            val service = getOidcRegisteredService(requestedClientId);
            servicesManager.save(service);

            val accessToken = getAccessToken(tokenClientId, Set.of(OidcConstants.CLIENT_CONFIGURATION_SCOPE));
            ticketRegistry.addTicket(accessToken);
            val authorization = "Bearer %s".formatted(accessToken.getId());
            mockMvc
                .perform(get("/cas/oidc/" + OidcConstants.CLIENT_CONFIGURATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, requestedClientId)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .accept(MediaType.APPLICATION_JSON)
                    .with(withHttpRequestProcessor()))
                .andExpect(status().isUnauthorized());

            mockMvc
                .perform(patch("/cas/oidc/" + OidcConstants.CLIENT_CONFIGURATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, requestedClientId)
                    .header(HttpHeaders.AUTHORIZATION, authorization)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""
                        {"redirect_uris":["https://attacker.example.org/callback"]}
                        """)
                    .with(withHttpRequestProcessor()))
                .andExpect(status().isUnauthorized());
        }

        @Test
        void verifyUpdateOperation() throws Throwable {
            val clientId = UUID.randomUUID().toString();
            var service = getOidcRegisteredService(clientId);
            val clientSecretExpiration = ZonedDateTime.now(ZoneOffset.UTC).minusDays(1);
            service.getClientSecrets().forEach(secret -> secret.expireAt(clientSecretExpiration));
            servicesManager.save(service);
            val originalSecret = oauthRegisteredServiceCipherExecutor.decode(service.getClientSecrets().getFirst().getValue());

            val jsonBody = """
                {"redirect_uris": ["https://apereo.github.io"],
                "client_name": "Apereo Blog",
                "contacts": ["cas@example.org"],
                "grant_types": ["client_credentials"],
                "introspection_signed_response_alg": "RS256",
                "introspection_encrypted_response_alg": "RSA1_5",
                "introspection_encrypted_response_enc": "A128CBC-HS256"
                }""";

            val accessToken = getAccessToken(clientId, Set.of(OidcConstants.CLIENT_CONFIGURATION_SCOPE));
            ticketRegistry.addTicket(accessToken);
            mockMvc
                .perform(patch("/cas/oidc/" + OidcConstants.CLIENT_CONFIGURATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, clientId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer %s".formatted(accessToken.getId()))
                    .accept(MediaType.APPLICATION_JSON)
                    .content(jsonBody)
                    .with(withHttpRequestProcessor())
                )
                .andExpect(status().isOk());

            service = servicesManager.findServiceBy(service.getId(), OidcRegisteredService.class);
            service.getClientSecrets().forEach(secret -> assertNotEquals(secret.getExpiration(), clientSecretExpiration));
            assertEquals(1, service.getClientSecrets().size());
            val renewedSecret = service.getClientSecrets().getFirst();
            assertNotEquals(originalSecret, oauthRegisteredServiceCipherExecutor.decode(renewedSecret.getValue()));
            assertFalse(renewedSecret.hasClientSecretExpired(service));
        }

        @Test
        void verifyUpdateToPublicClientRemovesSecret() throws Throwable {
            val clientId = UUID.randomUUID().toString();
            var service = getOidcRegisteredService(clientId);
            servicesManager.save(service);
            assertFalse(service.getClientSecrets().isEmpty());

            val jsonBody = """
                {"redirect_uris": ["https://apereo.github.io"],
                "client_name": "Apereo Blog",
                "token_endpoint_auth_method": "none"
                }""";
            val accessToken = getAccessToken(clientId, Set.of(OidcConstants.CLIENT_CONFIGURATION_SCOPE));
            ticketRegistry.addTicket(accessToken);
            mockMvc
                .perform(patch("/cas/oidc/" + OidcConstants.CLIENT_CONFIGURATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, clientId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer %s".formatted(accessToken.getId()))
                    .accept(MediaType.APPLICATION_JSON)
                    .content(jsonBody)
                    .with(withHttpRequestProcessor())
                )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token_endpoint_auth_method").value("none"))
                .andExpect(jsonPath("$.client_secret").doesNotExist())
                .andExpect(jsonPath("$.client_secret_expires_at").doesNotExist());
            service = servicesManager.findServiceBy(service.getId(), OidcRegisteredService.class);
            assertTrue(service.getClientSecrets().isEmpty());
        }


        /**
         * An update that is refused leaves the client as it was, although the services manager may hand out the very
         * instance it keeps; a redirect URI that another parser cannot read still counts as a host of its own.
         */
        @Test
        void verifyRefusedUpdateLeavesClientUnchanged() throws Throwable {
            val clientId = UUID.randomUUID().toString();
            val service = getOidcRegisteredService(clientId);
            servicesManager.save(service);
            val serviceId = service.getServiceId();
            val subjectType = service.getSubjectType();
            val accessToken = getAccessToken(clientId, Set.of(OidcConstants.CLIENT_CONFIGURATION_SCOPE));
            ticketRegistry.addTicket(accessToken);
            for (val otherRedirectUri : List.of("https://other.example.org/cb", "https://other.example.org/cb?x={y}")) {
                val jsonBody = """
                    {"redirect_uris": ["https://client.example.org/cb", "%s"],
                    "subject_type": "pairwise"}""".formatted(otherRedirectUri);
                mockMvc
                    .perform(patch("/cas/oidc/" + OidcConstants.CLIENT_CONFIGURATION_URL)
                        .param(OAuth20Constants.CLIENT_ID, clientId)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer %s".formatted(accessToken.getId()))
                        .accept(MediaType.APPLICATION_JSON)
                        .content(jsonBody)
                        .with(withHttpRequestProcessor())
                    )
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value("invalid_client_metadata"));
                val stored = servicesManager.findServiceBy(service.getId(), OidcRegisteredService.class);
                assertEquals(serviceId, stored.getServiceId());
                assertEquals(subjectType, stored.getSubjectType());
            }
        }
    }    

    @Nested
    @TestPropertySource(properties = {
        "cas.authn.oidc.registration.dynamic-client-registration-enabled=true",
        "cas.authn.oidc.registration.client-secret-expiration=PT3S"
    })
    class ClientSecretExpirationTests extends AbstractOidcTests {
        @Test
        void verifyOperation() throws Throwable {
            val clientId = UUID.randomUUID().toString();
            val service = getOidcRegisteredService(clientId);
            val clientSecretExpiration = ZonedDateTime.now(Clock.systemUTC()).minusSeconds(3);
            service.getClientSecrets().forEach(secret -> secret.expireAt(clientSecretExpiration));
            servicesManager.save(service.markAsDynamicallyRegistered());
            val accessToken = getAccessToken(clientId, Set.of(OidcConstants.CLIENT_CONFIGURATION_SCOPE));
            ticketRegistry.addTicket(accessToken);
            val originalSecret = oauthRegisteredServiceCipherExecutor.decode(service.getClientSecrets().getFirst().getValue());
            mockMvc
                .perform(get("/cas/oidc/" + OidcConstants.CLIENT_CONFIGURATION_URL)
                    .param(OAuth20Constants.CLIENT_ID, clientId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer %s".formatted(accessToken.getId()))
                    .accept(MediaType.APPLICATION_JSON)
                    .with(withHttpRequestProcessor())
                )
                .andExpect(status().isOk());

            val updatedService = servicesManager.findServiceBy(service.getId(), OidcRegisteredService.class);
            val decodedSecret = oauthRegisteredServiceCipherExecutor.decode(updatedService.getClientSecrets().getFirst().getValue());
            assertNotEquals(decodedSecret, originalSecret);
            assertEquals(originalSecret, oauthRegisteredServiceCipherExecutor.decode(service.getClientSecrets().getFirst().getValue()),
                "The secret is renewed on a copy of the client, which is then saved");
        }
    }
}
