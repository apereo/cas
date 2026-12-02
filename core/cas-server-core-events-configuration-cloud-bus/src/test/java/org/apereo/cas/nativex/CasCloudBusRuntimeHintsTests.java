package org.apereo.cas.nativex;

import module java.base;
import lombok.val;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.predicate.RuntimeHintsPredicates;
import static org.junit.jupiter.api.Assertions.*;

/**
 * @author Misagh Moayyed
 * @since 8.1.0
 */
@Tag("Native")
class CasCloudBusRuntimeHintsTests {
    @Test
    void verifyHints() throws Exception {
        val hints = new RuntimeHints();
        new CasCloudBusRuntimeHints().registerHints(hints, getClass().getClassLoader());
        val type = Class.forName(
            "org.springframework.cloud.function.context.config.ContextFunctionCatalogAutoConfiguration$CollectionLimitModule");
        assertTrue(RuntimeHintsPredicates.reflection().onConstructorInvocation(type.getDeclaredConstructor()).test(hints));
    }
}
