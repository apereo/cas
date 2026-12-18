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
import org.apereo.cas.support.saml.idp.SamlIdPSessionManager;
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
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.opensaml.messaging.context.MessageContext;
import org.opensaml.saml.common.SAMLObjectBuilder;
import org.opensaml.saml.common.xml.SAMLConstants;
import org.opensaml.saml.saml2.core.AuthnRequest;
import org.opensaml.saml.saml2.core.Issuer;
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
@TestPropertySource(properties = {
    "cas.tgc.crypto.enabled=false",
    "cas.authn.saml-idp.metadata.file-system.location=file:src/test/resources/metadata"
})
class SSOSamlIdPPostProfileHandlerControllerTests extends BaseSamlIdPConfigurationTests {

    private SamlRegisteredService samlRegisteredService;

    @BeforeEach
    void beforeEach() {
        samlRegisteredService = getSamlRegisteredServiceFor(false, false,
            false, "https://cassp.example.org");
        servicesManager.save(samlRegisteredService);
    }

    @Test
    void verifyPostSignRequest() throws Throwable {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val authnRequest = signAuthnRequest(request, response, getAuthnRequest());
        val xml = SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString();
        val result = performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml));
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());
    }

    @Test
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
    void verifyRedirectResponseBindingIsRefusedBeforeLogin() throws Throwable {
        val service = getSamlRegisteredServiceFor("redirect:only:service");
        servicesManager.save(service);
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val authnRequest = getAuthnRequest(service.getServiceId());
        authnRequest.setProtocolBinding(SAMLConstants.SAML2_REDIRECT_BINDING_URI);
        val xml = SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString();

        val result = performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml));
        assertRefusedForBinding(result, SAMLConstants.SAML2_REDIRECT_BINDING_URI);
        assertNoAuthenticationRequestStored(result, authnRequest);
    }

    @Test
    void verifyRedirectBindingIsRefusedEvenWhenPostAcsSharesTheLocation() throws Throwable {
        val service = getSamlRegisteredServiceFor("redirect:and:post:service");
        servicesManager.save(service);
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val authnRequest = getAuthnRequest(service.getServiceId());
        authnRequest.setProtocolBinding(SAMLConstants.SAML2_REDIRECT_BINDING_URI);
        authnRequest.setAssertionConsumerServiceURL("https://redirect-and-post.example.org/acs");
        val xml = SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString();

        val result = performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml));
        assertRefusedForBinding(result, SAMLConstants.SAML2_REDIRECT_BINDING_URI);
        assertNoAuthenticationRequestStored(result, authnRequest);
    }

    @Test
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
    void verifyPutRequest() throws Exception {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val result = performRedirectHeadRequest(request, response);
        assertEquals(HttpStatus.BAD_REQUEST.value(), result.getResponse().getStatus());
    }

    @Test
    void verifyBadRequest() {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val result = assertDoesNotThrow(() -> performPostProfileRequest(request, response, "Bad Data"));
        assertEquals(HttpStatus.BAD_REQUEST.value(), result.getResponse().getStatus());
    }

    @Test
    void verifyPostRequest() {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val authnRequest = getAuthnRequest();
        val xml = SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString();
        val result = assertDoesNotThrow(() -> performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml)));
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());
    }

    @Test
    void verifyPostRequestWithSso() throws Throwable {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val tgt = new MockTicketGrantingTicket("casuser");
        ticketRegistry.addTicket(tgt);
        ticketGrantingTicketCookieGenerator.addCookie(request, response, tgt.getId());
        request.setCookies(response.getCookies());
        val authnRequest = getAuthnRequest();
        val xml = SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString();
        samlIdPDistributedSessionStore.set(request, response,
            SamlProtocolConstants.PARAMETER_SAML_RELAY_STATE, "relay-state");
        val result = performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml));
        assertNull(result.getModelAndView());
        assertEquals(HttpStatus.OK.value(), result.getResponse().getStatus());
        assertNotNull(result.getResponse().getContentAsString());
    }

    @Test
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
        samlIdPDistributedSessionStore.set(request, response,
            SamlProtocolConstants.PARAMETER_SAML_RELAY_STATE, "relay-state");
        val result = performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml));
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());
    }

    @Test
    void verifyPostRequestWithUnknownCookie() {
        val request = new MockHttpServletRequest();
        val response = new MockHttpServletResponse();
        val tgt = new MockTicketGrantingTicket("casuser");
        ticketGrantingTicketCookieGenerator.addCookie(request, response, tgt.getId());
        request.setCookies(response.getCookies());
        val authnRequest = getAuthnRequest();
        val xml = SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString();
        samlIdPDistributedSessionStore.set(request, response,
            SamlProtocolConstants.PARAMETER_SAML_RELAY_STATE, "relay-state");
        val result = assertDoesNotThrow(() -> performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml)));
        assertEquals(HttpStatus.FOUND.value(), result.getResponse().getStatus());
    }

    @Test
    void verifyPostRequestWithSsoAndAccessStrategy() throws Throwable {
        val strategyService = getSamlRegisteredServiceFor(false, false,
            false, "https://cassp-strategy.example.org");
        strategyService.setAccessStrategy(new DefaultRegisteredServiceAccessStrategy(Map.of("authnMethod", Set.of("X509"))));
        servicesManager.save(strategyService);

        val response = new MockHttpServletResponse();
        val request = new MockHttpServletRequest();
        val tgt = new MockTicketGrantingTicket("casuser");
        ticketRegistry.addTicket(tgt);
        ticketGrantingTicketCookieGenerator.addCookie(request, response, tgt.getId());
        request.setCookies(response.getCookies());
        val authnRequest = getAuthnRequest(strategyService.getServiceId());
        val xml = SamlUtils.transformSamlObject(openSamlConfigBean, authnRequest).toString();
        samlIdPDistributedSessionStore.set(request, response,
            SamlProtocolConstants.PARAMETER_SAML_RELAY_STATE, "relay-state");
        val mv = performPostProfileRequest(request, response, EncodingUtils.encodeBase64(xml)).getModelAndView();
        assertNotNull(mv);
        val ex = mv.getModel().get(CasWebflowConstants.ATTRIBUTE_ERROR_ROOT_CAUSE_EXCEPTION);
        assertInstanceOf(PrincipalException.class, ex);
        assertEquals(CasWebflowConstants.VIEW_ID_SERVICE_ERROR, mv.getViewName());
        assertEquals(HttpStatus.BAD_REQUEST, mv.getStatus());
    }

    private static void assertRefusedForBinding(final MvcResult result, final String binding) {
        assertEquals(HttpStatus.BAD_REQUEST.value(), result.getResponse().getStatus());
        val mv = result.getModelAndView();
        assertNotNull(mv);
        assertEquals(CasWebflowConstants.VIEW_ID_SERVICE_ERROR, mv.getViewName());
        val error = mv.getModel().get(CasWebflowConstants.ATTRIBUTE_ERROR_ROOT_CAUSE_EXCEPTION);
        val exception = assertInstanceOf(SamlException.class, error);
        assertTrue(exception.getMessage().contains(binding));
    }

    private void assertNoAuthenticationRequestStored(final MvcResult result, final AuthnRequest authnRequest) {
        val request = new MockHttpServletRequest();
        request.setSession(result.getRequest().getSession());
        request.addParameter(SamlIdPConstants.AUTHN_REQUEST_ID, authnRequest.getID());
        val stored = SamlIdPSessionManager.of(openSamlConfigBean, samlIdPDistributedSessionStore)
            .fetch(request, AuthnRequest.class);
        assertTrue(stored.isEmpty());
    }

    private MvcResult performPostProfileRequest(final MockHttpServletRequest request,
                                                final MockHttpServletResponse response,
                                                final String samlRequest)
            throws Exception {
        val builder = prepareRequest(request, response, post(SamlIdPConstants.ENDPOINT_SAML2_SSO_PROFILE_POST)
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .param(SamlProtocolConstants.PARAMETER_SAML_REQUEST, samlRequest));
        return mockMvc.perform(builder).andReturn();
    }

    private MvcResult performRedirectProfileRequest(final MockHttpServletRequest request,
                                                    final MockHttpServletResponse response,
                                                    final String redirectUrl)
            throws Exception {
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
                                                 final MockHttpServletResponse response)
            throws Exception {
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
                                          final AuthnRequest authnRequest)
            throws Exception {
        val adaptor = SamlRegisteredServiceMetadataAdaptor
            .get(samlRegisteredServiceCachingMetadataResolver, samlRegisteredService,
                samlRegisteredService.getServiceId()).orElseThrow();
        return samlIdPObjectSigner.encode(authnRequest, samlRegisteredService,
            adaptor, response, request, SAMLConstants.SAML2_POST_BINDING_URI, authnRequest, new MessageContext());
    }

    private AuthnRequest getAuthnRequest() {
        return getAuthnRequest(samlRegisteredService.getServiceId());
    }

    private AuthnRequest getAuthnRequest(final String entityId) {
        var builder = (SAMLObjectBuilder) openSamlConfigBean.getBuilderFactory()
            .getBuilder(AuthnRequest.DEFAULT_ELEMENT_NAME);
        val authnRequest = (AuthnRequest) Objects.requireNonNull(builder).buildObject();
        authnRequest.setProtocolBinding(SAMLConstants.SAML2_POST_BINDING_URI);
        builder = (SAMLObjectBuilder) openSamlConfigBean.getBuilderFactory()
            .getBuilder(Issuer.DEFAULT_ELEMENT_NAME);
        val issuer = (Issuer) Objects.requireNonNull(builder).buildObject();
        issuer.setValue(entityId);
        authnRequest.setIssuer(issuer);
        authnRequest.setID(Saml20HexRandomIdGenerator.INSTANCE.getNewString());
        return authnRequest;
    }
}
