package org.apereo.cas.support.saml.web.idp.profile;

import module java.base;
import org.apereo.cas.CasProtocolConstants;
import org.apereo.cas.services.UnauthorizedServiceException;
import org.apereo.cas.support.saml.BaseSamlIdPConfigurationTests;
import org.apereo.cas.support.saml.SamlException;
import org.apereo.cas.support.saml.SamlIdPConstants;
import org.apereo.cas.support.saml.SamlProtocolConstants;
import org.apereo.cas.support.saml.idp.SamlIdPSessionManager;
import org.apereo.cas.support.saml.services.SamlRegisteredService;
import org.apereo.cas.web.flow.CasWebflowConstants;
import lombok.val;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.opensaml.saml.common.xml.SAMLConstants;
import org.opensaml.saml.saml2.core.AuthnRequest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.UriComponentsBuilder;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * This is {@link SamlIdPInitiatedProfileHandlerControllerTests}.
 *
 * @author Misagh Moayyed
 * @since 6.2.0
 */
@Tag("SAML2Web")
class SamlIdPInitiatedProfileHandlerControllerTests extends BaseSamlIdPConfigurationTests {
    private SamlRegisteredService samlRegisteredService;

    @BeforeEach
    void beforeEach() {
        this.samlRegisteredService = getSamlRegisteredServiceForTestShib();
        servicesManager.save(samlRegisteredService);
    }

    @Test
    void verifyUnsignedRequestForServiceProviderThatSignsRequests() throws Throwable {
        val service = getSamlRegisteredServiceForTestShib();
        service.setServiceId("signed:authn:service");
        servicesManager.save(service);

        val result = performIdPInitiatedSsoRequest(
            SamlIdPConstants.PROVIDER_ID, service.getServiceId(),
            SamlIdPConstants.TARGET, "relay-state");
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());

        val loginUrl = UriComponentsBuilder.fromUriString(Objects.requireNonNull(result.getResponse().getRedirectedUrl())).build();
        val serviceUrl = URLDecoder.decode(Objects.requireNonNull(loginUrl.getQueryParams().getFirst(CasProtocolConstants.PARAMETER_SERVICE)),
            StandardCharsets.UTF_8);
        val authnRequestId = UriComponentsBuilder.fromUriString(serviceUrl).build().getQueryParams().getFirst(SamlIdPConstants.AUTHN_REQUEST_ID);
        val request = new MockHttpServletRequest();
        request.setSession(result.getRequest().getSession());
        request.addParameter(SamlIdPConstants.AUTHN_REQUEST_ID, Objects.requireNonNull(authnRequestId));
        val storedRequest = (AuthnRequest) SamlIdPSessionManager.of(openSamlConfigBean, samlIdPDistributedSessionStore)
            .fetch(request, AuthnRequest.class).orElseThrow().getLeft();
        assertFalse(storedRequest.isSigned());
        assertNull(storedRequest.getSignature());
    }

    @Test
    void verifyNoShire() throws Throwable {
        val service = getSamlRegisteredServiceForTestShib();
        service.setServiceId("no:acs:service");
        servicesManager.save(service);

        val result = performIdPInitiatedSsoRequest(SamlIdPConstants.PROVIDER_ID, service.getServiceId());
        val error = assertServiceErrorView(result, SamlException.class);
        assertTrue(error.getMessage().contains(service.getServiceId()));
        assertTrue(error.getMessage().contains(SAMLConstants.SAML2_POST_BINDING_URI));
    }

    @Test
    void verifyRegisteredShire() throws Throwable {
        val result = performIdPInitiatedSsoRequest(
            SamlIdPConstants.PROVIDER_ID, samlRegisteredService.getServiceId(),
            SamlIdPConstants.SHIRE, "https://sp.testshib.org/Shibboleth.sso/SAML2/POST");
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());
    }

    @Test
    void verifyUnregisteredShire() throws Throwable {
        val result = performIdPInitiatedSsoRequest(
            SamlIdPConstants.PROVIDER_ID, samlRegisteredService.getServiceId(),
            SamlIdPConstants.SHIRE, "https://unregistered.example.org/acs");
        val error = assertServiceErrorView(result, SamlException.class);
        assertTrue(error.getMessage().contains("https://unregistered.example.org/acs"));
        assertTrue(error.getMessage().contains(SAMLConstants.SAML2_POST_BINDING_URI));
    }

    @Test
    void verifyBadServiceWithNoMetadata() throws Throwable {
        val service = new SamlRegisteredService();
        service.setServiceId(UUID.randomUUID().toString());
        service.setName(service.getServiceId());
        servicesManager.save(service);

        val result = performIdPInitiatedSsoRequest(SamlIdPConstants.PROVIDER_ID, service.getServiceId());
        assertEquals(HttpStatus.BAD_REQUEST.value(), result.getResponse().getStatus());
        assertNotNull(result.getModelAndView());
        assertEquals(CasWebflowConstants.VIEW_ID_SERVICE_ERROR, result.getModelAndView().getViewName());
        assertInstanceOf(UnauthorizedServiceException.class,
            result.getModelAndView().getModel().get(CasWebflowConstants.ATTRIBUTE_ERROR_ROOT_CAUSE_EXCEPTION));
    }

    @Test
    void verifyNoProvider() throws Throwable {
        val result = performIdPInitiatedSsoRequest();
        val error = assertServiceErrorView(result, UnauthorizedServiceException.class);
        assertTrue(error.getMessage().contains(SamlIdPConstants.PROVIDER_ID));
    }

    @Test
    void verifyBadService() throws Throwable {
        val result = performIdPInitiatedSsoRequest(SamlIdPConstants.PROVIDER_ID, "xxxxxx");
        assertEquals(HttpStatus.BAD_REQUEST.value(), result.getResponse().getStatus());
        assertNotNull(result.getModelAndView());
        assertEquals(CasWebflowConstants.VIEW_ID_SERVICE_ERROR, result.getModelAndView().getViewName());
        assertInstanceOf(UnauthorizedServiceException.class,
            result.getModelAndView().getModel().get(CasWebflowConstants.ATTRIBUTE_ERROR_ROOT_CAUSE_EXCEPTION));
    }

    @Test
    void verifyOperation() throws Throwable {
        val result = performIdPInitiatedSsoRequest(
            SamlIdPConstants.PROVIDER_ID, samlRegisteredService.getServiceId(),
            "CName1", "SomeParameter",
            "CName2", "SomeParameter",
            SamlIdPConstants.SIGNATURE, "some-signature",
            SamlProtocolConstants.PARAMETER_SAML_REQUEST, "some-saml-request",
            SamlIdPConstants.TARGET, "relay-state");
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());
        val redirectUrl = result.getResponse().getRedirectedUrl();
        assertNotNull(redirectUrl);
        assertTrue(redirectUrl.contains("CName1="));
        assertTrue(redirectUrl.contains("CName2="));
        assertFalse(redirectUrl.contains("%s=".formatted(SamlProtocolConstants.PARAMETER_SAML_REQUEST)));
        assertFalse(redirectUrl.contains("%s=".formatted(SamlIdPConstants.SIGNATURE)));
    }

    @Test
    void verifyOperationWithTime() throws Throwable {
        val result = performIdPInitiatedSsoRequest(
            SamlIdPConstants.PROVIDER_ID, samlRegisteredService.getServiceId(),
            SamlIdPConstants.TARGET, "relay-state",
            SamlIdPConstants.TIME, String.valueOf(new Date().getTime()));
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());
    }

    private static <T extends Exception> T assertServiceErrorView(final MvcResult result, final Class<T> rootCause) {
        assertEquals(HttpStatus.BAD_REQUEST.value(), result.getResponse().getStatus());
        val modelAndView = result.getModelAndView();
        assertNotNull(modelAndView);
        assertEquals(CasWebflowConstants.VIEW_ID_SERVICE_ERROR, modelAndView.getViewName());
        return assertInstanceOf(rootCause, modelAndView.getModel().get(CasWebflowConstants.ATTRIBUTE_ERROR_ROOT_CAUSE_EXCEPTION));
    }

    private MvcResult performIdPInitiatedSsoRequest(final String... parameters) throws Exception {
        val builder = get(SamlIdPConstants.ENDPOINT_SAML2_IDP_INIT_PROFILE_SSO);
        for (var i = 0; i < parameters.length; i += 2) {
            builder.param(parameters[i], parameters[i + 1]);
        }
        return mockMvc.perform(builder).andReturn();
    }
}
