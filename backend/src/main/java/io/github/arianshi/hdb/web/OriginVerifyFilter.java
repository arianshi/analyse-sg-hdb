package io.github.arianshi.hdb.web;

import io.github.arianshi.hdb.SecurityProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Lets requests in only when they came through CloudFront, which adds the secret in {@code X-Origin-Verify}. Without
 * this, the load balancer's plain-HTTP address would serve the data past the HTTPS redirect. Health probes are exempt,
 * since the cluster calls them directly. The check is off when no secret is configured.
 */
@Component
public class OriginVerifyFilter extends OncePerRequestFilter {

    static final String HEADER = "X-Origin-Verify";
    private static final String HEALTH_PREFIX = "/actuator/health";

    private final byte[] secret;

    public OriginVerifyFilter(SecurityProperties props) {
        String value = props.originSecret();
        this.secret = value == null ? new byte[0] : value.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return secret.length == 0 || request.getRequestURI().startsWith(HEALTH_PREFIX);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String given = request.getHeader(HEADER);
        if (given != null && MessageDigest.isEqual(secret, given.getBytes(StandardCharsets.UTF_8))) {
            chain.doFilter(request, response);
            return;
        }
        response.setStatus(403);
        response.setContentType("application/problem+json");
        response.getWriter()
                .write("{\"type\":\"about:blank\",\"title\":\"Forbidden\",\"status\":403,"
                        + "\"detail\":\"This service is reached through its CloudFront address only.\"}");
    }
}
