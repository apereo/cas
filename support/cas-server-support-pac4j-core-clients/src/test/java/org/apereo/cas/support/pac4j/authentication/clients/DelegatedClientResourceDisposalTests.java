package org.apereo.cas.support.pac4j.authentication.clients;

import module java.base;
import org.apereo.cas.authentication.CasSSLContext;
import org.apereo.cas.configuration.CasConfigurationProperties;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.val;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.pac4j.core.client.BaseClient;
import org.springframework.context.ConfigurableApplicationContext;

import static org.mockito.Mockito.*;

/**
 * Tests disposal of delegated authentication clients.
 */
@Tag("Delegation")
class DelegatedClientResourceDisposalTests {
    @Test
    void verifyCloseableClientsAreDestroyedAfterCacheInvalidation() throws Exception {
        val properties = new CasConfigurationProperties();
        val key = properties.getServer().getName();
        final Cache<String, List<BaseClient>> cache = Caffeine.newBuilder().build();
        val factory = new DefaultDelegatedIdentityProviderFactory(properties, List.of(),
            mock(CasSSLContext.class), cache, mock(ConfigurableApplicationContext.class));
        val oldClient = mock(BaseClient.class, withSettings().extraInterfaces(Closeable.class));
        val regularClient = mock(BaseClient.class);
        val newClient = mock(BaseClient.class, withSettings().extraInterfaces(Closeable.class));
        val cleaner = mock(DelegatedClientResourceCleaner.class);
        factory.setResourceCleaners(List.of(cleaner));
        factory.store(key, List.of(oldClient, regularClient));

        cache.invalidateAll();
        cache.put(key, List.of(newClient));
        factory.destroy();
        factory.destroy();

        verify((Closeable) oldClient).close();
        verifyNoInteractions(regularClient, newClient);
        verify(cleaner).destroy(List.of(oldClient, regularClient));
        verifyNoMoreInteractions(cleaner);
    }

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
