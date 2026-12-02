package org.apereo.cas.mcp;

import module java.base;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import lombok.extern.slf4j.Slf4j;
import lombok.val;
import org.jspecify.annotations.Nullable;

/**
 * This is {@link CasMcpProgress}, which reports the progress of a long tool call to the MCP client, as
 * {@code notifications/progress} on the response stream of the call. Progress is only reported when the client asked for
 * it, by sending a progress token with the call, and failures to report it never fail the call.
 *
 * @author Misagh Moayyed
 * @param exchange      the MCP exchange of the call, if any
 * @param progressToken the progress token the client sent, if any
 * @since 8.1.0
 */
@Slf4j
public record CasMcpProgress(@Nullable McpSyncServerExchange exchange, @Nullable Object progressToken) {

    /**
     * Progress reporting for a tool call.
     *
     * @param exchange the MCP exchange of the call, if any
     * @param request  the tool call request, if any
     * @return the progress reporting, which does nothing when the client did not ask for progress
     */
    public static CasMcpProgress of(@Nullable final McpSyncServerExchange exchange, final McpSchema.@Nullable CallToolRequest request) {
        return new CasMcpProgress(exchange, request != null ? request.progressToken() : null);
    }

    /**
     * Report progress.
     *
     * @param progress how much is done
     * @param total    how much there is to do
     * @param message  what is done
     */
    public void report(final long progress, final long total, final String message) {
        if (exchange != null && progressToken != null) {
            try {
                val notification = new McpSchema.ProgressNotification(progressToken, (double) progress, (double) total, message, null);
                exchange.progressNotification(notification);
            } catch (final Exception e) {
                LOGGER.debug("Unable to report progress to the MCP client: [{}]", e.getMessage());
            }
        }
    }
}
