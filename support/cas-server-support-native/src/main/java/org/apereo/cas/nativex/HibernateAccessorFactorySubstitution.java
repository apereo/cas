package org.apereo.cas.nativex;

import com.oracle.svm.core.annotate.Substitute;
import com.oracle.svm.core.annotate.TargetClass;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.accessor.AccessorFactory;
import org.hibernate.accessor.spi.AccessorConfiguration;

/**
 * Uses reflection in native images where Hibernate's class-file accessors cannot generate classes at runtime.
 *
 * @author Misagh Moayyed
 * @since 8.1.0
 */
@TargetClass(AccessorFactory.class)
@NoArgsConstructor(access = AccessLevel.PRIVATE)
final class HibernateAccessorFactorySubstitution {
    /**
     * Preserve the caller's access configuration while avoiding runtime class generation.
     *
     * @param configuration accessor configuration
     * @return reflection-based accessor factory
     */
    @Substitute
    public static AccessorFactory classFile(final AccessorConfiguration configuration) {
        return AccessorFactory.reflection(configuration);
    }
}
