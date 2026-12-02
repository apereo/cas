package org.apereo.cas.mcp;

import module java.base;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.ObjectPostProcessor;
import org.springframework.security.web.authentication.www.BasicAuthenticationConverter;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.util.matcher.RequestMatcher;
import jakarta.servlet.http.HttpServletRequest;

/**
 * This is {@link CasMcpBasicAuthenticationPostProcessor}. CAS shares one security filter chain across its endpoints, so
 * the HTTP Basic authentication the MCP endpoint turns on would otherwise read the {@code Authorization} header of every
 * request, such as an OAuth token request whose client authenticates with HTTP Basic, and refuse it when the credentials
 * are not those of a CAS administrator. This keeps HTTP Basic authentication to the MCP endpoint; actuator endpoints that
 * require authentication turn it on for themselves.
 *
 * @author Misagh Moayyed
 * @since 8.1.0
 */
@RequiredArgsConstructor
public class CasMcpBasicAuthenticationPostProcessor implements ObjectPostProcessor<BasicAuthenticationFilter> {
    private final RequestMatcher mcpEndpoint;

    @Override
    public <O extends BasicAuthenticationFilter> O postProcess(final O filter) {
        filter.setAuthenticationConverter(new McpEndpointBasicAuthenticationConverter(mcpEndpoint));
        return filter;
    }

    /**
     * Reads HTTP Basic credentials of requests to the MCP endpoint only.
     */
    @RequiredArgsConstructor
    public static class McpEndpointBasicAuthenticationConverter extends BasicAuthenticationConverter {
        private final RequestMatcher mcpEndpoint;

        @Override
        public @Nullable UsernamePasswordAuthenticationToken convert(final HttpServletRequest request) {
            return mcpEndpoint.matches(request) ? super.convert(request) : null;
        }
    }
}
