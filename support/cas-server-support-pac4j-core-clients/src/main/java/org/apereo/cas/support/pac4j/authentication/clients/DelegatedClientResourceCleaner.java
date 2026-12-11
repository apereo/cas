package org.apereo.cas.support.pac4j.authentication.clients;

import module java.base;

import org.pac4j.core.client.BaseClient;

/**
 * Releases protocol-specific resources owned by retired delegated clients.
 *
 * @since 8.0.0
 */
@FunctionalInterface
public interface DelegatedClientResourceCleaner {
    /**
     * Release resources associated with the given clients.
     *
     * @param clients the retired clients
     */
    void destroy(List<BaseClient> clients);
}
