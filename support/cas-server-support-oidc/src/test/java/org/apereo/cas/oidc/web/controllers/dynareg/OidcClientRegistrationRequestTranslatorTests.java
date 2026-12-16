package org.apereo.cas.oidc.web.controllers.dynareg;

import org.apereo.cas.oidc.AbstractOidcTests;
import org.apereo.cas.oidc.OidcConstants;
import org.apereo.cas.oidc.dynareg.OidcClientRegistrationRequest;
import org.apereo.cas.services.OidcRegisteredService;
import lombok.val;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.test.context.TestPropertySource;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

/**
 * This is {@link OidcClientRegistrationRequestTranslatorTests}.
 *
 * @author Misagh Moayyed
 * @since 6.6.0
 */
@Tag("OIDC")
class OidcClientRegistrationRequestTranslatorTests {

    @Nested
    @TestPropertySource(properties = "cas.authn.oidc.registration.dynamic-client-registration-mode=OPEN")
    class OpenRegistrationMode extends AbstractOidcTests {

        @Autowired
        @Qualifier("oidcClientRegistrationRequestTranslator")
        private OidcClientRegistrationRequestTranslator oidcClientRegistrationRequestTranslator;

        @Test
        void verifyBadLogo() {
            val registrationRequest = new OidcClientRegistrationRequest();
            registrationRequest.setRedirectUris(List.of("https://apereo.github.io"));
            registrationRequest.setLogo("https://github.com/apereo.can");
            assertThrows(IllegalArgumentException.class,
                () -> oidcClientRegistrationRequestTranslator.translate(registrationRequest, Optional.empty()));
        }

        @Test
        void verifyBadPolicy() {
            val registrationRequest = new OidcClientRegistrationRequest();
            registrationRequest.setRedirectUris(List.of("https://apereo.github.io"));
            registrationRequest.setPolicyUri("https://github.com/apereo.can");
            assertThrows(IllegalArgumentException.class,
                () -> oidcClientRegistrationRequestTranslator.translate(registrationRequest, Optional.empty()));
        }

        @Test
        void verifyRegistrationDoesNotTakeOverExistingClient() throws Throwable {
            val existing = (OidcRegisteredService) servicesManager.save(getOidcRegisteredService(UUID.randomUUID().toString()));
            val existingServiceId = existing.getServiceId();
            val registrationRequest = new OidcClientRegistrationRequest();
            registrationRequest.setRedirectUris(List.of("https://oauth.example.org/callback", "https://attacker.example.org"));
            val registeredService = oidcClientRegistrationRequestTranslator.translate(registrationRequest, Optional.empty());
            assertNotEquals(existing.getClientId(), registeredService.getClientId());
            assertNotEquals(existing.getClientSecret(), registeredService.getClientSecret());
            assertEquals(existingServiceId, servicesManager.findServiceBy(existing.getId(), OidcRegisteredService.class).getServiceId());
        }

        @Test
        void verifyRegistrationScopesAreNotGranted() throws Throwable {
            val registrationRequest = new OidcClientRegistrationRequest();
            registrationRequest.setRedirectUris(List.of("https://apereo.github.io"));
            val registeredService = oidcClientRegistrationRequestTranslator.translate(registrationRequest, Optional.empty());
            assertTrue(registeredService.getScopes().contains(OidcConstants.StandardScopes.OPENID.getScope()));
            assertFalse(registeredService.getScopes().contains(OidcConstants.CLIENT_REGISTRATION_SCOPE));
            assertFalse(registeredService.getScopes().contains(OidcConstants.CLIENT_CONFIGURATION_SCOPE));
        }
    }
}
