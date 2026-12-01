package org.apereo.cas.nativex;

import module java.base;
import org.apereo.cas.authentication.credential.UsernamePasswordCredential;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.val;
import org.apache.commons.lang3.StringUtils;
import org.hibernate.accessor.spi.AccessorConfiguration;
import org.hibernate.validator.HibernateValidator;
import org.hibernate.validator.messageinterpolation.ParameterMessageInterpolator;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.BeanInitializationException;
import org.springframework.validation.beanvalidation.BeanValidationPostProcessor;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.constraints.NotBlank;
import static org.junit.jupiter.api.Assertions.*;

/**
 * @author Misagh Moayyed
 * @since 8.1.0
 */
@Tag("Native")
class HibernateAccessorFactorySubstitutionTests {
    @Test
    void verifyCredentialValidation() {
        try (val factory = buildValidatorFactory()) {
            val validator = factory.getValidator();
            val invalid = new UsernamePasswordCredential(StringUtils.EMPTY, StringUtils.EMPTY);
            val properties = validator.validate(invalid).stream()
                .map(violation -> violation.getPropertyPath().toString())
                .collect(Collectors.toSet());
            assertEquals(Set.of("username", "password"), properties);
            assertTrue(validator.validate(new UsernamePasswordCredential("casuser", "Mellon")).isEmpty());
        }
    }

    @Test
    void verifyBeanPostProcessing() {
        try (val factory = buildValidatorFactory()) {
            val processor = new BeanValidationPostProcessor();
            processor.setValidator(factory.getValidator());
            processor.afterPropertiesSet();
            val credential = new UsernamePasswordCredential("casuser", "Mellon");
            assertSame(credential, processor.postProcessBeforeInitialization(credential, "credential"));
            assertThrows(BeanInitializationException.class,
                () -> processor.postProcessBeforeInitialization(new UsernamePasswordCredential(StringUtils.EMPTY, StringUtils.EMPTY), "credential"));
        }
    }

    @Test
    void verifyGetterValidation() {
        try (val factory = buildValidatorFactory()) {
            val validator = factory.getValidator();
            assertEquals(1, validator.validate(new GetterCredential(StringUtils.EMPTY)).size());
            assertTrue(validator.validate(new GetterCredential("casuser")).isEmpty());
        }
    }

    private static ValidatorFactory buildValidatorFactory() {
        val configuration = new AccessorConfiguration(MethodHandles.lookup());
        return Validation.byProvider(HibernateValidator.class).configure()
            .accessorFactory(HibernateAccessorFactorySubstitution.classFile(configuration))
            .messageInterpolator(new ParameterMessageInterpolator())
            .buildValidatorFactory();
    }

    @RequiredArgsConstructor
    private static final class GetterCredential {
        @Getter(onMethod_ = @NotBlank)
        private final String username;
    }
}
