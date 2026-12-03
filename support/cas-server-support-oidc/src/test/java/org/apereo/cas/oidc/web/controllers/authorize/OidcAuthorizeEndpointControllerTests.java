package org.apereo.cas.oidc.web.controllers.authorize;

import module java.base;
import org.apereo.cas.mock.MockTicketGrantingTicket;
import org.apereo.cas.oidc.AbstractOidcTests;
import org.apereo.cas.oidc.OidcConstants;
import org.apereo.cas.support.oauth.OAuth20Constants;
import org.apereo.cas.support.oauth.OAuth20ResponseTypes;
import org.apereo.cas.support.oauth.profile.DefaultOAuth20UserProfile;
import org.apereo.cas.support.oauth.profile.OAuth20UserProfile;
import org.apereo.cas.ticket.TicketGrantingTicket;
import org.apereo.cas.ticket.accesstoken.OAuth20AccessToken;
import lombok.val;
import org.apache.commons.lang3.StringUtils;
import org.apereo.inspektr.common.web.ClientInfo;
import org.apereo.inspektr.common.web.ClientInfoHolder;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.servlet.view.RedirectView;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

/**
 * This is {@link OidcAuthorizeEndpointControllerTests}.
 *
 * @author Misagh Moayyed
 * @since 6.3.0
 */
@Tag("OIDCWeb")
class OidcAuthorizeEndpointControllerTests {

    @Nested
    @TestPropertySource(properties = "cas.authn.oidc.discovery.require-pushed-authorization-requests=true")
    class PushedAuthorizationRequests extends AbstractOidcTests {
        @Test
        void verifyBadEndpointRequest() throws Exception {
            val id = UUID.randomUUID().toString();
            val result = mockMvc.perform(get("/cas/oidc/" + OidcConstants.AUTHORIZE_URL)
                    .param(OAuth20Constants.CLIENT_ID, id)
                    .with(withHttpRequestProcessor()))
                .andReturn();
            assertEquals(HttpStatus.FORBIDDEN.value(), result.getResponse().getStatus());
        }

        /**
         * Pushed authorization requests are required at every path that reaches the authorization endpoint, an encoded
         * one or the OAuth one under the OpenID Connect base path included, for a valid authorization request of a
         * registered client; a path with path parameters is refused too, by the issuer check, which does not accept it.
         */
        @Test
        void verifyEncodedAndOAuthEndpointRequests() throws Exception {
            val id = UUID.randomUUID().toString();
            servicesManager.save(getOidcRegisteredService(id));
            for (val uri : List.of("/cas/oidc/oidcAuthoriz%65", "/cas/oidc/" + OAuth20Constants.AUTHORIZE_URL)) {
                val result = mockMvc.perform(get(URI.create(uri))
                        .param(OAuth20Constants.CLIENT_ID, id)
                        .param(OAuth20Constants.REDIRECT_URI, "https://oauth.example.org/callback")
                        .param(OAuth20Constants.RESPONSE_TYPE, OAuth20Constants.CODE)
                        .param(OAuth20Constants.SCOPE, OidcConstants.StandardScopes.OPENID.getScope())
                        .with(withHttpRequestProcessor()))
                    .andReturn();
                assertEquals(HttpStatus.FORBIDDEN.value(), result.getResponse().getStatus(), uri);
            }
            val decorated = mockMvc.perform(get(URI.create("/cas/oidc/" + OidcConstants.AUTHORIZE_URL + ";x=y"))
                    .param(OAuth20Constants.CLIENT_ID, id)
                    .param(OAuth20Constants.REDIRECT_URI, "https://oauth.example.org/callback")
                    .param(OAuth20Constants.RESPONSE_TYPE, OAuth20Constants.CODE)
                    .param(OAuth20Constants.SCOPE, OidcConstants.StandardScopes.OPENID.getScope())
                    .with(withHttpRequestProcessor()))
                .andReturn();
            assertEquals(HttpStatus.BAD_REQUEST.value(), decorated.getResponse().getStatus());
            assertNull(decorated.getResponse().getHeader(HttpHeaders.LOCATION));
        }

    }

    @Nested
    class DefaultAuthorizationRequests extends AbstractOidcTests {
        @Test
        void verifyBadEndpointRequest() throws Exception {
            val result = mockMvc.perform(get("/cas/unknown/" + OidcConstants.AUTHORIZE_URL)
                    .with(withHttpRequestProcessor()))
                .andReturn();
            assertEquals(HttpStatus.FORBIDDEN.value(), result.getResponse().getStatus());
        }

        @Test
        void verifyUnknownPrompt() throws Exception {
            val id = UUID.randomUUID().toString();
            val service = getOidcRegisteredService(id);
            service.setBypassApprovalPrompt(true);
            servicesManager.save(service);

            val result = mockMvc.perform(get("/cas/oidc/" + OidcConstants.AUTHORIZE_URL)
                    .param(OAuth20Constants.CLIENT_ID, id)
                    .param(OAuth20Constants.PROMPT, "unknown")
                    .with(withHttpRequestProcessor()))
                .andReturn();
            assertEquals(HttpStatus.BAD_REQUEST.value(), result.getResponse().getStatus());
            assertTrue(result.getResponse().getContentAsString().contains(OAuth20Constants.INVALID_REQUEST));
        }

        @Test
        void verify() throws Throwable {
            val id = UUID.randomUUID().toString();
            val mockRequest = getHttpRequestForEndpoint(OidcConstants.AUTHORIZE_URL);
            mockRequest.setMethod(HttpMethod.GET.name());
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, id);
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, "https://oauth.example.org/");
            mockRequest.setParameter(OAuth20Constants.RESPONSE_TYPE, OAuth20ResponseTypes.TOKEN.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setContextPath("/cas");
            val mockResponse = new MockHttpServletResponse();

            val oauthContext = oidcConfigurationContext;
            oauthContext.getCasProperties().getAuthn().getOauth().getSessionReplication().getCookie().setAutoConfigureCookiePath(false);
            oauthContext.getOauthDistributedSessionCookieGenerator().setCookiePath(StringUtils.EMPTY);

            val service = getOidcRegisteredService(id);
            service.setBypassApprovalPrompt(true);
            servicesManager.save(service);

            val profile = new DefaultOAuth20UserProfile("casuser", OAuth20UserProfile.BASIC_PROFILE_HANDLER_NAME);

            val ticket = new MockTicketGrantingTicket("casuser");
            ticketRegistry.addTicket(ticket);
            profile.addAttribute(TicketGrantingTicket.class.getName(), ticket.getId());
            seedAuthorizeRequest(mockRequest, mockResponse, profile, ticket.getId());

            val result = performAuthorizeFlow(mockRequest, mockResponse);
            val url = getRedirectUrl(result);
            assertNotNull(url);
            assertTrue(url.startsWith("https://oauth.example.org/"));
            val fragment = URI.create(url).getFragment();
            assertTrue(fragment.contains(OAuth20Constants.ACCESS_TOKEN));
            assertTrue(fragment.contains(OAuth20Constants.EXPIRES_IN));
            assertTrue(fragment.contains(OAuth20Constants.TOKEN_TYPE));
        }

        @Test
        void verifyRegistrationScopesNeedRegistration() throws Throwable {
            val withheld = authorizeWithScopes(Set.of());
            assertFalse(withheld.contains(OidcConstants.CLIENT_REGISTRATION_SCOPE));
            assertFalse(withheld.contains(OidcConstants.CLIENT_CONFIGURATION_SCOPE));
            assertTrue(withheld.contains(OidcConstants.StandardScopes.OPENID.getScope()));

            val granted = authorizeWithScopes(Set.of(OidcConstants.CLIENT_REGISTRATION_SCOPE));
            assertTrue(granted.contains(OidcConstants.CLIENT_REGISTRATION_SCOPE));
            assertFalse(granted.contains(OidcConstants.CLIENT_CONFIGURATION_SCOPE));
        }

        private Set<String> authorizeWithScopes(final Set<String> registeredScopes) throws Throwable {
            val id = UUID.randomUUID().toString();
            val mockRequest = getHttpRequestForEndpoint(OidcConstants.AUTHORIZE_URL);
            mockRequest.setMethod(HttpMethod.GET.name());
            mockRequest.setParameter(OAuth20Constants.CLIENT_ID, id);
            mockRequest.setParameter(OAuth20Constants.REDIRECT_URI, "https://oauth.example.org/");
            mockRequest.setParameter(OAuth20Constants.RESPONSE_TYPE, OAuth20ResponseTypes.TOKEN.name().toLowerCase(Locale.ENGLISH));
            mockRequest.setParameter(OAuth20Constants.SCOPE, String.join(" ", OidcConstants.StandardScopes.OPENID.getScope(),
                OidcConstants.CLIENT_REGISTRATION_SCOPE, OidcConstants.CLIENT_CONFIGURATION_SCOPE));
            mockRequest.setContextPath("/cas");
            val mockResponse = new MockHttpServletResponse();

            oidcConfigurationContext.getCasProperties().getAuthn().getOauth().getSessionReplication().getCookie().setAutoConfigureCookiePath(false);
            oidcConfigurationContext.getOauthDistributedSessionCookieGenerator().setCookiePath(StringUtils.EMPTY);

            val service = getOidcRegisteredService(id);
            service.setBypassApprovalPrompt(true);
            service.getScopes().addAll(registeredScopes);
            servicesManager.save(service);

            val profile = new DefaultOAuth20UserProfile("casuser", OAuth20UserProfile.BASIC_PROFILE_HANDLER_NAME);
            val ticket = new MockTicketGrantingTicket("casuser");
            ticketRegistry.addTicket(ticket);
            profile.addAttribute(TicketGrantingTicket.class.getName(), ticket.getId());
            seedAuthorizeRequest(mockRequest, mockResponse, profile, ticket.getId());

            val url = getRedirectUrl(performAuthorizeFlow(mockRequest, mockResponse));
            assertNotNull(url);
            val accessToken = Arrays.stream(URI.create(url).getFragment().split("&"))
                .map(entry -> entry.split("=", 2))
                .filter(entry -> entry.length == 2 && OAuth20Constants.ACCESS_TOKEN.equals(entry[0]))
                .map(entry -> URLDecoder.decode(entry[1], StandardCharsets.UTF_8))
                .findFirst()
                .orElseThrow();
            return Objects.requireNonNull(ticketRegistry.getTicket(accessToken, OAuth20AccessToken.class)).getScopes();
        }

        private MvcResult performRequest(final MockHttpServletRequest request,
                                         final MockHttpServletResponse response)
                throws Exception {
            val builder = request(HttpMethod.valueOf(request.getMethod()), request.getRequestURI())
                .with(mockRequest -> {
                    mockRequest.setScheme(request.getScheme());
                    mockRequest.setServerName(request.getServerName());
                    mockRequest.setServerPort(request.getServerPort());
                    mockRequest.setContextPath(request.getContextPath());
                    return mockRequest;
                });
            val parameterNames = request.getParameterNames();
            while (parameterNames.hasMoreElements()) {
                val parameterName = parameterNames.nextElement();
                val parameterValues = request.getParameterValues(parameterName);
                if (parameterValues != null) {
                    builder.param(parameterName, parameterValues);
                }
            }
            Optional.ofNullable(request.getHeader(HttpHeaders.USER_AGENT)).ifPresent(agent -> builder.header(HttpHeaders.USER_AGENT, agent));
            if (request.getSession(false) instanceof final MockHttpSession session) {
                builder.session(session);
            }
            if (request.getCookies() != null) {
                builder.cookie(request.getCookies());
            }
            if (response.getCookies().length > 0) {
                builder.cookie(response.getCookies());
            }
            return mockMvc.perform(builder).andReturn();
        }

        private MvcResult performAuthorizeFlow(final MockHttpServletRequest request,
                                               final MockHttpServletResponse response)
                throws Exception {
            var currentRequest = request;
            var currentResponse = response;
            var result = performRequest(currentRequest, currentResponse);
            for (var i = 0; i < 5; i++) {
                val redirectUrl = getRedirectUrl(result);
                if (!isInternalCasRedirect(redirectUrl)) {
                    return result;
                }
                currentRequest = buildRedirectRequest(currentRequest, redirectUrl);
                currentResponse = new MockHttpServletResponse();
                result = performRequest(currentRequest, currentResponse);
            }
            return result;
        }

        private void seedAuthorizeRequest(final MockHttpServletRequest request,
                                          final MockHttpServletResponse response,
                                          final OAuth20UserProfile profile,
                                          final String ticketGrantingTicketId) {
            Optional.ofNullable(request.getParameter(OAuth20Constants.CLIENT_ID))
                .ifPresent(clientId -> profile.addAttribute(OAuth20Constants.PROFILE_ATTRIBUTE_CLIENT_ID, clientId));
            oauthDistributedSessionStore.set(request, response, OAuth20Constants.SESSION_ATTRIBUTE_AUTHENTICATED_PROFILE, profile);
            ClientInfoHolder.setClientInfo(ClientInfo.from(request));
            val cookie = ticketGrantingTicketCookieGenerator.addCookie(request, response, ticketGrantingTicketId);
            assertNotNull(cookie);
            if (response.getCookies().length > 0) {
                request.setCookies(response.getCookies());
            }
        }

        private static @Nullable String getRedirectUrl(final MvcResult result) {
            val redirectedUrl = result.getResponse().getRedirectedUrl();
            if (StringUtils.isNotBlank(redirectedUrl)) {
                return redirectedUrl;
            }
            val modelAndView = result.getModelAndView();
            if (modelAndView != null) {
                if (modelAndView.getView() instanceof final RedirectView redirectView) {
                    return redirectView.getUrl();
                }
                if (modelAndView.getViewName() != null && modelAndView.getViewName().startsWith("redirect:")) {
                    return modelAndView.getViewName().substring("redirect:".length());
                }
            }
            return null;
        }

        private static boolean isInternalCasRedirect(final @Nullable String redirectUrl) {
            return StringUtils.isNotBlank(redirectUrl)
                && redirectUrl.startsWith("https://sso.example.org/cas/");
        }

        private static MockHttpServletRequest buildRedirectRequest(final MockHttpServletRequest originalRequest,
                                                                   final String redirectUrl) {
            val uri = URI.create(redirectUrl);
            val request = new MockHttpServletRequest(HttpMethod.GET.name(), uri.getPath());
            request.setScheme(uri.getScheme());
            request.setServerName(uri.getHost());
            request.setServerPort(uri.getPort());
            request.setContextPath("/cas");
            if (originalRequest.getSession(false) instanceof final MockHttpSession session) {
                request.setSession(session);
            }
            if (originalRequest.getCookies() != null) {
                request.setCookies(originalRequest.getCookies());
            }
            val query = uri.getRawQuery();
            if (StringUtils.isNotBlank(query)) {
                Arrays.stream(query.split("&"))
                    .map(entry -> entry.split("=", 2))
                    .filter(entry -> entry.length == 2)
                    .forEach(entry -> request.addParameter(
                        URLDecoder.decode(entry[0], StandardCharsets.UTF_8),
                        URLDecoder.decode(entry[1], StandardCharsets.UTF_8)));
            }
            return request;
        }
    }

}
