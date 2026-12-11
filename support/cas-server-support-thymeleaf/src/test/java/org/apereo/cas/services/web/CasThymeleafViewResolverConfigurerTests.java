package org.apereo.cas.services.web;

import org.apereo.cas.BaseThymeleafTests;
import org.apereo.cas.configuration.model.support.themes.ThemeProperties;
import org.apereo.cas.test.CasTestExtension;
import org.apereo.cas.validation.CasProtocolViewFactory;
import lombok.val;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.config.ConfigurableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Scope;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.View;
import org.thymeleaf.spring6.view.AbstractThymeleafView;
import org.thymeleaf.spring6.view.ThymeleafViewResolver;
import java.util.Locale;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

/**
 * This is {@link CasThymeleafViewResolverConfigurerTests}.
 *
 * @author Misagh Moayyed
 * @since 6.4.0
 */
@SpringBootTest(classes = {
    BaseThymeleafTests.SharedTestConfiguration.class,
    CasThymeleafViewResolverConfigurerTests.CasThymeleafViewResolverConfigurerTestConfiguration.class
}, properties = "cas.custom.properties.test=test")
@Tag("Web")
@ExtendWith(CasTestExtension.class)
class CasThymeleafViewResolverConfigurerTests {

    @Autowired
    @Qualifier("thymeleafViewResolver")
    private ThymeleafViewResolver thymeleafViewResolver;

    @Autowired
    @Qualifier("themeViewResolverFactory")
    private ThemeViewResolverFactory themeViewResolverFactory;

    @Autowired
    @Qualifier("sharedLoginView")
    private View sharedLoginView;

    @Test
    void verifyOperation() throws Throwable {
        val view = thymeleafViewResolver.resolveViewName("testTemplate", Locale.ENGLISH);
        assertNotNull(view);
        assertTrue(((AbstractThymeleafView) view).getStaticVariables().containsKey("cas"));
        assertTrue(((AbstractThymeleafView) view).getStaticVariables().containsKey("casProperties"));

        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();

        view.render(Map.of(), request, response);
        val body = response.getContentAsString();
        assertNotNull(body);
    }

    @Test
    void verifyDirectView() throws Throwable {
        val resolver = themeViewResolverFactory.create(ThemeProperties.DEFAULT_THEME_NAME);
        val view = resolver.resolveViewName("oneCustomView", Locale.ENGLISH);
        assertNotNull(view);
        assertTrue(((AbstractThymeleafView) view).getStaticVariables().containsKey("cas"));
        assertTrue(((AbstractThymeleafView) view).getStaticVariables().containsKey("casProperties"));
    }

    @Test
    void verifySharedViewKeepsTemplate() throws Throwable {
        val view = themeViewResolverFactory.create("test").resolveViewName("sharedLoginView", Locale.ENGLISH);
        assertSame(sharedLoginView, view);
        assertEquals("casLoginView", ((AbstractThymeleafView) sharedLoginView).getTemplateName());
        assertTrue(((AbstractThymeleafView) sharedLoginView).getStaticVariables().containsKey("cas"));
    }

    @Test
    void verifyPrototypeViewIsThemed() throws Throwable {
        val themed = themeViewResolverFactory.create("test").resolveViewName("prototypeLoginView", Locale.ENGLISH);
        assertEquals("test/casLoginView", ((AbstractThymeleafView) themed).getTemplateName());
        val plain = themeViewResolverFactory.create(ThemeProperties.DEFAULT_THEME_NAME).resolveViewName("prototypeLoginView", Locale.ENGLISH);
        assertEquals("casLoginView", ((AbstractThymeleafView) plain).getTemplateName());
        assertTrue(((AbstractThymeleafView) themed).getStaticVariables().containsKey("cas"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"x/..", "__${7*191}__::x/.."})
    void verifyInvalidThemeLeavesTemplate(final String theme) throws Throwable {
        val view = themeViewResolverFactory.create(theme).resolveViewName("testTemplate", Locale.ENGLISH);
        assertEquals("testTemplate", ((AbstractThymeleafView) view).getTemplateName());
    }

    @TestConfiguration(value = "CasThymeleafViewResolverConfigurerTestConfiguration", proxyBeanMethods = false)
    static class CasThymeleafViewResolverConfigurerTestConfiguration {
        @Autowired
        @Qualifier(CasProtocolViewFactory.BEAN_NAME_THYMELEAF_VIEW_FACTORY)
        private CasProtocolViewFactory casProtocolViewFactory;

        @Autowired
        private ConfigurableApplicationContext applicationContext;

        @Bean
        public View oneCustomView() {
            return casProtocolViewFactory.create(applicationContext, "testTemplate");
        }

        @Bean
        public View sharedLoginView() {
            return casProtocolViewFactory.create(applicationContext, "casLoginView");
        }

        @Bean
        @Scope(ConfigurableBeanFactory.SCOPE_PROTOTYPE)
        public View prototypeLoginView() {
            return casProtocolViewFactory.create(applicationContext, "casLoginView");
        }
    }
}
