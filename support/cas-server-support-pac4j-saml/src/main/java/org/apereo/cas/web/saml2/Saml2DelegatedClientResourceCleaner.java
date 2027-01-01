package org.apereo.cas.web.saml2;

import module java.base;
import org.apereo.cas.support.pac4j.authentication.clients.DelegatedClientResourceCleaner;

import lombok.extern.slf4j.Slf4j;
import lombok.val;
import net.shibboleth.shared.component.DestructableComponent;
import org.pac4j.core.client.BaseClient;
import org.pac4j.saml.client.SAML2Client;
import org.pac4j.saml.metadata.SAML2ServiceProviderMetadataResolver;

/**
 * Releases service provider metadata resolvers owned by delegated SAML clients.
 *
 * @since 8.0.0
 */
@Slf4j
public class Saml2DelegatedClientResourceCleaner implements DelegatedClientResourceCleaner {
    @Override
    public void destroy(final List<BaseClient> clients) {
        // Clients built from aggregate metadata may share the same resolver.
        val destroyed = Collections.newSetFromMap(new IdentityHashMap<DestructableComponent, Boolean>());
        for (val client : clients) {
            if (client instanceof final SAML2Client saml2Client) {
                try {
                    if (saml2Client.getServiceProviderMetadataResolver() instanceof final SAML2ServiceProviderMetadataResolver wrapper
                        && wrapper.resolve(false) instanceof final DestructableComponent component
                        && destroyed.add(component)) {
                        component.destroy();
                    }
                } catch (final Exception e) {
                    LOGGER.warn("Unable to release SAML service provider metadata resolver for client [{}]", client.getName(), e);
                }
            }
        }
    }
}
