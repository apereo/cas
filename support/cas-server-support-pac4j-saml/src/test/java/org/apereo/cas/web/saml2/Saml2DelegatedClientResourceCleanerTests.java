package org.apereo.cas.web.saml2;

import module java.base;
import org.apereo.cas.authentication.CasSSLContext;
import org.apereo.cas.configuration.CasConfigurationProperties;
import org.apereo.cas.support.pac4j.authentication.clients.DefaultDelegatedIdentityProviderFactory;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import lombok.val;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.opensaml.saml.metadata.resolver.impl.AbstractReloadingMetadataResolver;
import org.pac4j.core.client.BaseClient;
import org.pac4j.saml.client.SAML2Client;
import org.pac4j.saml.metadata.SAML2ServiceProviderMetadataResolver;
import org.springframework.context.ConfigurableApplicationContext;

import static org.mockito.Mockito.*;

/**
 * Tests cleanup of delegated SAML metadata resolvers.
 */
@Tag("Delegation")
class Saml2DelegatedClientResourceCleanerTests {
    @Test
    void verifySharedResolverDestroyedOnceWithoutReinitialization() {
        val resolver = mock(AbstractReloadingMetadataResolver.class);
        val wrapper = mock(SAML2ServiceProviderMetadataResolver.class);
        when(wrapper.resolve(false)).thenReturn(resolver);
        val first = mock(SAML2Client.class);
        val second = mock(SAML2Client.class);
        val lazy = mock(SAML2Client.class);
        when(first.getServiceProviderMetadataResolver()).thenReturn(wrapper);
        when(second.getServiceProviderMetadataResolver()).thenReturn(wrapper);

        new Saml2DelegatedClientResourceCleaner().destroy(List.of(first, second, lazy));

        verify(resolver).destroy();
        verify(wrapper, times(2)).resolve(false);
        verify(wrapper, never()).resolve(true);
        verify(lazy, never()).init();
    }

    @Test
    void verifyFactoryReleasesSamlResolverAfterCacheInvalidation() throws Exception {
        val properties = new CasConfigurationProperties();
        final Cache<String, List<BaseClient>> cache = Caffeine.newBuilder().build();
        val factory = new DefaultDelegatedIdentityProviderFactory(properties, List.of(),
            mock(CasSSLContext.class), cache, mock(ConfigurableApplicationContext.class));
        factory.setResourceCleaners(List.of(new Saml2DelegatedClientResourceCleaner()));

        val resolver = mock(AbstractReloadingMetadataResolver.class);
        val wrapper = mock(SAML2ServiceProviderMetadataResolver.class);
        when(wrapper.resolve(false)).thenReturn(resolver);
        val client = mock(SAML2Client.class);
        when(client.getServiceProviderMetadataResolver()).thenReturn(wrapper);

        factory.store(properties.getServer().getName(), List.of(client));
        cache.invalidateAll();
        factory.destroy();
        factory.destroy();

        verify(resolver).destroy();
        verify(wrapper).resolve(false);
        verify(wrapper, never()).resolve(true);
        verify(client, never()).init();
    }
}
