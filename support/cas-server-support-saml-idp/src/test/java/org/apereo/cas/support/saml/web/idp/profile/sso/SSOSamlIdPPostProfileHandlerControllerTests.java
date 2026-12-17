package org.apereo.cas.support.saml.web.idp.profile.sso;

import module java.base;
import org.apereo.cas.authentication.PrincipalException;
import org.apereo.cas.mock.MockTicketGrantingTicket;
import org.apereo.cas.services.DefaultRegisteredServiceAccessStrategy;
import org.apereo.cas.support.saml.BaseSamlIdPConfigurationTests;
import org.apereo.cas.support.saml.SamlException;
import org.apereo.cas.support.saml.SamlIdPConstants;
import org.apereo.cas.support.saml.SamlProtocolConstants;
import org.apereo.cas.support.saml.SamlUtils;
import org.apereo.cas.support.saml.services.SamlRegisteredService;
import org.apereo.cas.support.saml.services.idp.metadata.SamlRegisteredServiceMetadataAdaptor;
import org.apereo.cas.support.saml.util.Saml20HexRandomIdGenerator;
import org.apereo.cas.support.saml.web.idp.profile.slo.SamlIdPHttpRedirectDeflateEncoder;
import org.apereo.cas.util.EncodingUtils;
import org.apereo.cas.web.flow.CasWebflowConstants;
import lombok.val;
import net.shibboleth.shared.net.URLBuilder;
import org.apache.commons.lang3.Strings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.opensaml.messaging.context.MessageContext;
import org.opensaml.saml.common.SAMLObjectBuilder;
import org.opensaml.saml.common.xml.SAMLConstants;
import org.opensaml.saml.saml2.core.AuthnRequest;
import org.opensaml.saml.saml2.core.Issuer;
import org.pac4j.jee.context.JEEContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * This is {@link SSOSamlIdPPostProfileHandlerControllerTests}.
 *
 * @author Misagh Moayyed
 * @since 6.2.0
 */
@Tag("SAML2Web")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
@TestPropertySource(properties = {
    "cas.tgc.crypto.enabled=false",
    "cas.authn.saml-idp.metadata.file-system.location=file:src/test/resources/metadata"
})
class SSOSamlIdPPostProfileHandlerControllerTests extends BaseSamlIdPConfigurationTests {

    private SamlRegisteredService samlRegisteredService;

    @BeforeEach
    void beforeEach() {
        servicesManager.deleteAll();
        samlRegisteredService = getSamlRegisteredServiceFor(false, false,
            false, "https://cassp.example.org");
        servicesManager.save(samlRegisteredService);
    }

    @Test
    @Order(1)
    void verifyPostSignRequest() throws Throwable {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val authnRequest = signAuthnRequest(request, response, getAuthnRequest());
        val xml = SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString();
        val result = performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml));
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());
    }

    @Test
    @Order(2)
    void verifyPostRequestWithInvalidOptionalSignature() throws Throwable {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val adaptor = SamlRegisteredServiceMetadataAdaptor.get(samlRegisteredServiceCachingMetadataResolver,
            samlRegisteredService, samlRegisteredService.getServiceId()).orElseThrow();
        assertFalse(adaptor.isAuthnRequestsSigned());
        val authnRequest = signAuthnRequest(request, response, getAuthnRequest());
        authnRequest.setAssertionConsumerServiceURL("https://unregistered.example.org/acs");
        val xml = SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString();

        val result = performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml));
        assertEquals(HttpStatus.BAD_REQUEST.value(), result.getResponse().getStatus());
        assertNotNull(result.getModelAndView());
        assertEquals(CasWebflowConstants.VIEW_ID_SERVICE_ERROR, result.getModelAndView().getViewName());
        assertInstanceOf(SamlException.class,
            result.getModelAndView().getModel().get(CasWebflowConstants.ATTRIBUTE_ERROR_ROOT_CAUSE_EXCEPTION));
    }

    @Test
    @Order(2)
    void verifyPostRequestWithAcsListedOnlyForAnotherBinding() throws Throwable {
        val service = getSamlRegisteredServiceFor("https://redirect-acs.example.org");
        service.setMetadataLocation("classpath:metadata/sp-metadata-redirect-acs.xml");
        servicesManager.save(service);

        var result = performPostProfileRequest(new MockHttpServletRequest(), new MockHttpServletResponse(),
            encodedAuthnRequestFor(service.getServiceId(), "https://redirect-acs.example.org/acs", SAMLConstants.SAML2_POST_BINDING_URI));
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());

        for (val refused : Map.of("https://redirect-acs.example.org/unknown", SAMLConstants.SAML2_POST_BINDING_URI,
            "https://redirect-acs.example.org/acs", SAMLConstants.SAML2_ARTIFACT_BINDING_URI).entrySet()) {
            result = performPostProfileRequest(new MockHttpServletRequest(), new MockHttpServletResponse(),
                encodedAuthnRequestFor(service.getServiceId(), refused.getKey(), refused.getValue()));
            assertEquals(HttpStatus.BAD_REQUEST.value(), result.getResponse().getStatus());
            assertNotNull(result.getModelAndView());
            assertInstanceOf(SamlException.class,
                result.getModelAndView().getModel().get(CasWebflowConstants.ATTRIBUTE_ERROR_ROOT_CAUSE_EXCEPTION));
        }

        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val tgt = new MockTicketGrantingTicket("casuser");
        ticketRegistry.addTicket(tgt);
        ticketGrantingTicketCookieGenerator.addCookie(request, response, tgt.getId());
        request.setCookies(response.getCookies());
        result = performPostProfileRequest(request, response,
            encodedAuthnRequestFor(service.getServiceId(), "https://redirect-acs.example.org/acs", SAMLConstants.SAML2_POST_BINDING_URI));
        assertNull(result.getModelAndView());
        assertEquals(HttpStatus.OK.value(), result.getResponse().getStatus());
        assertTrue(result.getResponse().getContentAsString().contains("redirect-acs.example.org"));
    }

    @Test
    @Order(2)
    void verifyRedirectRequest() throws Throwable {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val authnRequest = signAuthnRequest(request, response, getAuthnRequest());

        val encoder = new SamlIdPHttpRedirectDeflateEncoder("https://cas.example.org/login", authnRequest);
        encoder.doEncode();
        val result = performRedirectProfileRequest(request, response, encoder.getRedirectUrl());
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());
    }

    @Test
    @Order(3)
    void verifyPutRequest() throws Exception {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val result = performRedirectHeadRequest(request, response);
        assertEquals(HttpStatus.BAD_REQUEST.value(), result.getResponse().getStatus());
    }

    @Test
    @Order(3)
    void verifyBadRequest() {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val result = assertDoesNotThrow(() -> performPostProfileRequest(request, response, "Bad Data"));
        assertEquals(HttpStatus.BAD_REQUEST.value(), result.getResponse().getStatus());
    }

    @Test
    @Order(4)
    void verifyPostRequest() {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val authnRequest = getAuthnRequest();
        val xml = SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString();
        val result = assertDoesNotThrow(() -> performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml)));
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());
    }

    @Test
    @Order(5)
    void verifyPostRequestWithSso() throws Throwable {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val tgt = new MockTicketGrantingTicket("casuser");
        ticketRegistry.addTicket(tgt);
        ticketGrantingTicketCookieGenerator.addCookie(request, response, tgt.getId());
        request.setCookies(response.getCookies());
        val authnRequest = getAuthnRequest();
        val xml = SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString();
        samlIdPDistributedSessionStore.set(new JEEContext(request, response),
            SamlProtocolConstants.PARAMETER_SAML_RELAY_STATE, "relay-state");
        val result = performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml));
        assertNull(result.getModelAndView());
        assertEquals(HttpStatus.OK.value(), result.getResponse().getStatus());
        assertNotNull(result.getResponse().getContentAsString());
    }

    @Test
    @Order(6)
    void verifyPostRequestWithSsoForcedAuthn() throws Throwable {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val tgt = new MockTicketGrantingTicket("casuser");
        ticketRegistry.addTicket(tgt);
        ticketGrantingTicketCookieGenerator.addCookie(request, response, tgt.getId());
        request.setCookies(response.getCookies());
        val authnRequest = getAuthnRequest();
        authnRequest.setForceAuthn(true);
        val xml = SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString();
        samlIdPDistributedSessionStore.set(new JEEContext(request, response),
            SamlProtocolConstants.PARAMETER_SAML_RELAY_STATE, "relay-state");
        val result = performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml));
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());
    }

    @Test
    @Order(7)
    void verifyPostRequestWithUnknownCookie() {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val tgt = new MockTicketGrantingTicket("casuser");
        ticketGrantingTicketCookieGenerator.addCookie(request, response, tgt.getId());
        request.setCookies(response.getCookies());
        val authnRequest = getAuthnRequest();
        val xml = SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString();
        samlIdPDistributedSessionStore.set(new JEEContext(request, response),
            SamlProtocolConstants.PARAMETER_SAML_RELAY_STATE, "relay-state");
        val result = assertDoesNotThrow(() -> performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml)));
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());
    }

    @Test
    @Order(8)
    void verifyPostRequestWithSsoAndAccessStrategy() throws Throwable {
        samlRegisteredService.setAccessStrategy(new DefaultRegisteredServiceAccessStrategy(Map.of("authnMethod", Set.of("X509"))));
        servicesManager.save(samlRegisteredService);

        val response = new MockHttpServletResponse();
        val request = new MockHttpServletRequest();
        val tgt = new MockTicketGrantingTicket("casuser");
        ticketRegistry.addTicket(tgt);
        ticketGrantingTicketCookieGenerator.addCookie(request, response, tgt.getId());
        request.setCookies(response.getCookies());
        val authnRequest = getAuthnRequest();
        val xml = SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString();
        samlIdPDistributedSessionStore.set(new JEEContext(request, response),
            SamlProtocolConstants.PARAMETER_SAML_RELAY_STATE, "relay-state");
        val mv = performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml)).getModelAndView();
        assertNotNull(mv);
        val ex = mv.getModel().get(CasWebflowConstants.ATTRIBUTE_ERROR_ROOT_CAUSE_EXCEPTION);
        assertInstanceOf(PrincipalException.class, ex);
        assertEquals(CasWebflowConstants.VIEW_ID_SERVICE_ERROR, mv.getViewName());
        assertEquals(HttpStatus.BAD_REQUEST, mv.getStatus());
    }

    private MvcResult performPostProfileRequest(final MockHttpServletRequest request,
                                                final MockHttpServletResponse response,
                                                final String samlRequest) throws Exception {
        val builder = prepareRequest(request, response, post(SamlIdPConstants.ENDPOINT_SAML2_SSO_PROFILE_POST)
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .param(SamlProtocolConstants.PARAMETER_SAML_REQUEST, samlRequest));
        return mockMvc.perform(builder).andReturn();
    }

    private MvcResult performRedirectProfileRequest(final MockHttpServletRequest request,
                                                    final MockHttpServletResponse response,
                                                    final String redirectUrl) throws Exception {
        val queryStrings = Strings.CI.remove(redirectUrl, "https://cas.example.org/login?");
        val builder = prepareRequest(request, response, get(SamlIdPConstants.ENDPOINT_SAML2_SSO_PROFILE_REDIRECT));
        new URLBuilder(redirectUrl)
            .getQueryParams()
            .forEach(param -> builder.queryParam(Objects.requireNonNull(param.getFirst()), Objects.requireNonNull(param.getSecond())));
        builder.with(servletRequest -> {
            servletRequest.setQueryString(queryStrings);
            return servletRequest;
        });
        return mockMvc.perform(builder).andReturn();
    }

    private MvcResult performRedirectHeadRequest(final MockHttpServletRequest request,
                                                 final MockHttpServletResponse response) throws Exception {
        return mockMvc.perform(prepareRequest(request, response, head(SamlIdPConstants.ENDPOINT_SAML2_SSO_PROFILE_REDIRECT))).andReturn();
    }

    private static MockHttpServletRequestBuilder prepareRequest(final MockHttpServletRequest request,
                                                                final MockHttpServletResponse response,
                                                                final MockHttpServletRequestBuilder builder) {
        if (request.getSession(false) instanceof final MockHttpSession session) {
            builder.session(session);
        }
        val cookies = new ArrayList<Cookie>();
        if (request.getCookies() != null) {
            cookies.addAll(List.of(request.getCookies()));
        }
        cookies.addAll(List.of(response.getCookies()));
        if (!cookies.isEmpty()) {
            builder.cookie(cookies.toArray(Cookie[]::new));
        }
        return builder;
    }

    private AuthnRequest signAuthnRequest(final HttpServletRequest request,
                                          final HttpServletResponse response,
                                          final AuthnRequest authnRequest) throws Exception {
        val adaptor = SamlRegisteredServiceMetadataAdaptor
            .get(samlRegisteredServiceCachingMetadataResolver, samlRegisteredService,
                samlRegisteredService.getServiceId()).orElseThrow();
        return samlIdPObjectSigner.encode(authnRequest, samlRegisteredService,
            adaptor, response, request, SAMLConstants.SAML2_POST_BINDING_URI, authnRequest, new MessageContext());
    }

    private AuthnRequest getAuthnRequest() {
        var builder = (SAMLObjectBuilder) openSamlConfigBean.getBuilderFactory()
            .getBuilder(AuthnRequest.DEFAULT_ELEMENT_NAME);
        val authnRequest = (AuthnRequest) Objects.requireNonNull(builder).buildObject();
        authnRequest.setProtocolBinding(SAMLConstants.SAML2_POST_BINDING_URI);
        builder = (SAMLObjectBuilder) openSamlConfigBean.getBuilderFactory()
            .getBuilder(Issuer.DEFAULT_ELEMENT_NAME);
        val issuer = (Issuer) Objects.requireNonNull(builder).buildObject();
        issuer.setValue(samlRegisteredService.getServiceId());
        authnRequest.setIssuer(issuer);
        authnRequest.setID(Saml20HexRandomIdGenerator.INSTANCE.getNewString());
        return authnRequest;
    }

    private String encodedAuthnRequestFor(final String entityId, final String acsUrl, final String binding) {
        val authnRequest = getAuthnRequest();
        authnRequest.getIssuer().setValue(entityId);
        authnRequest.setAssertionConsumerServiceURL(acsUrl);
        authnRequest.setProtocolBinding(binding);
        return EncodingUtils.encodeBase64(SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString());
    }
}
