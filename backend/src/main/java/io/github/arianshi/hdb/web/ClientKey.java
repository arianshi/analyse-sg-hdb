package io.github.arianshi.hdb.web;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Who a request is from, for rate limiting. The load balancer appends the address it saw to {@code X-Forwarded-For}, so
 * the last entry is the one a client cannot forge. Without the header, the remote address is used.
 */
final class ClientKey {

    private ClientKey() {}

    static String of(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            String[] parts = forwarded.split(",");
            String last = parts[parts.length - 1].trim();
            if (!last.isEmpty()) {
                return last;
            }
        }
        return request.getRemoteAddr();
    }
}
