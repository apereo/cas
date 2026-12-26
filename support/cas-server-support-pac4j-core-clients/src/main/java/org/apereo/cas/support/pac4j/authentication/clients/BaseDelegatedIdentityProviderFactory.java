package org.apereo.cas.support.pac4j.authentication.clients;

import module java.base;
import org.apereo.cas.authentication.CasSSLContext;
import org.apereo.cas.configuration.CasConfigurationProperties;
import org.apereo.cas.configuration.model.support.pac4j.Pac4jBaseClientProperties;
import org.apereo.cas.pac4j.client.DelegatedIdentityProviderFactory;
import org.apereo.cas.util.concurrent.CasReentrantLock;
import com.github.benmanes.caffeine.cache.Cache;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.apache.commons.lang3.ObjectUtils;
import org.jooq.lambda.Unchecked;
import org.pac4j.core.client.BaseClient;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;

/**
 * This is {@link BaseDelegatedIdentityProviderFactory}.
 *
 * @author Misagh Moayyed
 * @since 6.2.0
 */
@Slf4j
@RequiredArgsConstructor
public abstract class BaseDelegatedIdentityProviderFactory implements DelegatedIdentityProviderFactory {

    protected final CasConfigurationProperties casProperties;

    protected final Collection<DelegatedClientFactoryCustomizer> customizers;

    protected final CasSSLContext casSSLContext;

    protected final Cache<String, List<BaseClient>> clientsCache;

    protected final ConfigurableApplicationContext applicationContext;

    private final CasReentrantLock lock = new CasReentrantLock();

    // Keep the clients owned by this factory independently of the refresh-scoped cache.
    private final AtomicReference<List<BaseClient>> clientsToDestroy = new AtomicReference<>(List.of());

    private List<DelegatedClientResourceCleaner> resourceCleaners = List.of();

    protected abstract List<BaseClient> load() throws Exception;

    /**
     * Set protocol-specific resource cleaners.
     *
     * @param cleaners the resource cleaners
     */
    public void setResourceCleaners(final List<DelegatedClientResourceCleaner> cleaners) {
        this.resourceCleaners = List.copyOf(cleaners);
    }

    @Override
    public void destroy() throws Exception {
        val clients = clientsToDestroy.getAndSet(List.of());
        if (clients.isEmpty()) {
            return;
        }
        for (val cleaner : resourceCleaners) {
            try {
                cleaner.destroy(clients);
            } catch (final Exception e) {
                LOGGER.warn("Unable to release delegated client resources", e);
            }
        }
        clients.stream()
            .filter(Closeable.class::isInstance)
            .map(Closeable.class::cast)
            .forEach(Unchecked.consumer(Closeable::close));
    }

    /**
     * Builds the identity providers. A caller that arrives while another build is in flight waits
     * for it and is handed its result. Giving up on the lock is not an option here: the cache is
     * still empty until the build in flight stores into it, and an empty provider list reads
     * downstream as "no identity providers are configured" rather than as a failure.
     *
     * @return the identity providers, never null
     */
    @Override
    public final List<BaseClient> build() {
        val key = casProperties.getServer().getName();
        return lock.executeAndThrow(() -> {
            val core = casProperties.getAuthn().getPac4j().getCore();
            val clients = !core.isLazyInit() || retrieve(key).isEmpty() ? load() : retrieve(key);
            store(key, clients);
            return clients;
        });
    }

    @Override
    public void store(final String key, final List<BaseClient> currentClients) {
        clientsCache.put(key, currentClients);
        if (Objects.equals(key, casProperties.getServer().getName())) {
            clientsToDestroy.set(List.copyOf(currentClients));
        }
    }

    @Override
    public List<BaseClient> retrieve(final String key) {
        val cachedClients = clientsCache.getIfPresent(key);
        return ObjectUtils.getIfNull(cachedClients, new ArrayList<>());
    }

    @Override
    public List<BaseClient> rebuild() {
        clientsCache.invalidateAll();
        return build();
    }

    protected BaseClient configureClient(final BaseClient client,
                                         final Pac4jBaseClientProperties clientProperties,
                                         final CasConfigurationProperties givenProperties) {
        if (clientProperties != null) {
            DelegatedIdentityProviderFactory.configureClientName(client, clientProperties.getClientName());
            DelegatedIdentityProviderFactory.configureClientCustomProperties(client, clientProperties);
            DelegatedIdentityProviderFactory.configureClientCallbackUrl(client, clientProperties, casProperties.getServer().getLoginUrl());
            DelegatedIdentityProviderFactory.configureLogoutPropagation(client, clientProperties);
        }

        invokeClientCustomizers(client);

        if (!givenProperties.getAuthn().getPac4j().getCore().isLazyInit()) {
            client.init();
        }
        LOGGER.debug("Configured external identity provider [{}]", client.getName());
        return client;
    }


    protected void invokeClientCustomizers(final BaseClient client) {
        customizers.forEach(customizer -> customizer.customize(client));
    }

    @Override
    public List<BaseClient> buildFrom(final CasConfigurationProperties properties) throws Exception {
        val newClients = new LinkedHashSet<BaseClient>();
        val builders = getDelegatedClientBuilders();
        for (val builder : builders) {
            val builtClients = builder.build(properties);
            LOGGER.debug("Builder [{}] provides [{}] clients", builder.getName(), builtClients.size());
            builtClients.forEach(Unchecked.consumer(instance -> {
                val preparedClient = configureClient(instance.getClient(), instance.getProperties(), properties);
                val configuredClients = builder.configure(preparedClient, instance.getProperties(), properties);
                configuredClients
                    .stream()
                    .filter(configured -> configured.equals(preparedClient))
                    .forEach(this::invokeClientCustomizers);
                newClients.addAll(configuredClients);
            }));
        }

        return List.copyOf(newClients);
    }

    private List<ConfigurableDelegatedClientBuilder> getDelegatedClientBuilders() {
        val builders = new ArrayList<>(applicationContext.getBeansOfType(ConfigurableDelegatedClientBuilder.class).values());
        AnnotationAwareOrderComparator.sort(builders);
        return builders;
    }
}
