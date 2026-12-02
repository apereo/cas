package org.apereo.cas.nativex;

import module java.base;
import org.apereo.cas.util.nativex.CasRuntimeHintsRegistrar;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.aot.hint.RuntimeHints;

/**
 * Registers reflective construction used by Spring Cloud Function's JSON mapper.
 *
 * @author Misagh Moayyed
 * @since 8.1.0
 */
public class CasCloudBusRuntimeHints implements CasRuntimeHintsRegistrar {
    @Override
    public void registerHints(final @NonNull RuntimeHints hints, final @Nullable ClassLoader classLoader) {
        registerReflectionHintsForConstructors(hints, List.of(
            "org.springframework.cloud.function.context.config.ContextFunctionCatalogAutoConfiguration$CollectionLimitModule"));
    }
}
