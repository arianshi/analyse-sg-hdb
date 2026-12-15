package io.github.arianshi.hdb.web;

import io.github.arianshi.hdb.RateLimitProperties;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Limits each client to a number of API requests a minute, with a separate, stricter limit for starting Ask runs. Each
 * client has a token bucket; a refused request gets {@code 429} with {@code Retry-After}. Health probes are exempt.
 */
@Component
public class RateLimitFilter extends OncePerRequestFilter {

    static final String ASK_PATH = "/api/ask";
    private static final int MAX_TRACKED_CLIENTS = 10_000;

    private final RateLimitProperties props;
    private final Clock clock;
    private final Map<String, TokenBucket> general = new ConcurrentHashMap<>();
    private final Map<String, TokenBucket> ask = new ConcurrentHashMap<>();

    public RateLimitFilter(RateLimitProperties props, Clock clock) {
        this.props = props;
        this.clock = clock;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !props.enabled() || !path.startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean isAsk = "POST".equals(request.getMethod()) && ASK_PATH.equals(request.getRequestURI());
        Map<String, TokenBucket> buckets = isAsk ? ask : general;
        int perMinute = isAsk ? props.askPerMinute() : props.requestsPerMinute();
        String key = ClientKey.of(request);

        TokenBucket bucket = buckets.computeIfAbsent(key, k -> new TokenBucket(perMinute, clock));
        if (bucket.tryConsume()) {
            if (buckets.size() > MAX_TRACKED_CLIENTS) {
                buckets.values().removeIf(TokenBucket::isFull);
            }
            chain.doFilter(request, response);
            return;
        }
        long wait = bucket.secondsUntilToken();
        response.setStatus(429);
        response.setHeader("Retry-After", Long.toString(wait));
        response.setContentType("application/problem+json");
        response.getWriter()
                .write("{\"type\":\"about:blank\",\"title\":\"Too Many Requests\",\"status\":429,"
                        + "\"detail\":\"Too many requests from this address. Try again in " + wait + " seconds.\"}");
    }
}
