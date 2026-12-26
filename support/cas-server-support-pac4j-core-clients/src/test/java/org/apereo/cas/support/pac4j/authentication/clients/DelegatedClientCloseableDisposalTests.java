package org.apereo.cas.support.pac4j.authentication.clients;

import module java.base;
import org.apereo.cas.authentication.CasSSLContext;
import org.apereo.cas.configuration.CasConfigurationProperties;

import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.val;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.pac4j.core.client.BaseClient;
import org.springframework.context.ConfigurableApplicationContext;

import static org.mockito.Mockito.*;

/**
 * Tests disposal of closeable delegated authentication clients.
 */
@Tag("Delegation")
class DelegatedClientCloseableDisposalTests {
    @Test
    void verifyCloseableClientsAreDestroyed() throws Exception {
        val properties = new CasConfigurationProperties();
        val factory = new DefaultDelegatedIdentityProviderFactory(properties, List.of(),
            mock(CasSSLContext.class), Caffeine.newBuilder().build(), mock(ConfigurableApplicationContext.class));
        val client = mock(BaseClient.class, withSettings().extraInterfaces(Closeable.class));
        factory.store(properties.getServer().getName(), List.of(client));
        factory.destroy();
        verify((Closeable) client).close();
    }
}
