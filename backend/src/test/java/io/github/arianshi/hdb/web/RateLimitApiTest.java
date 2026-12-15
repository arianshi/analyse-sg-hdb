package io.github.arianshi.hdb.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.arianshi.hdb.support.AbstractAppTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = {
    "app.rate-limit.enabled=true",
    "app.rate-limit.requests-per-minute=3",
    "app.rate-limit.ask-per-minute=2"
})
class RateLimitApiTest extends AbstractAppTest {

    private static final String ASK = "{\"question\":\"Punggol prices over time\"}";

    @Test
    void burstThenTooManyRequests() throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(get("/api/meta").header("X-Forwarded-For", "198.51.100.1")).andExpect(status().isOk());
        }
        mvc.perform(get("/api/meta").header("X-Forwarded-For", "198.51.100.1"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @Test
    void askHasItsOwnStricterLimit() throws Exception {
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/ask").contentType("application/json").content(ASK)
                            .header("X-Forwarded-For", "198.51.100.2"))
                    .andExpect(status().isAccepted());
        }
        mvc.perform(post("/api/ask").contentType("application/json").content(ASK)
                        .header("X-Forwarded-For", "198.51.100.2"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void healthProbesAreExempt() throws Exception {
        for (int i = 0; i < 10; i++) {
            mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        }
    }

    @Test
    void anotherClientIsNotAffected() throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(get("/api/meta").header("X-Forwarded-For", "198.51.100.3")).andExpect(status().isOk());
        }
        mvc.perform(get("/api/meta").header("X-Forwarded-For", "198.51.100.3")).andExpect(status().isTooManyRequests());
        mvc.perform(get("/api/meta").header("X-Forwarded-For", "198.51.100.4")).andExpect(status().isOk());
    }

    @Test
    void spoofedEarlierEntryDoesNotEscapeTheLimit() throws Exception {
        for (int i = 0; i < 3; i++) {
            mvc.perform(get("/api/meta").header("X-Forwarded-For", "203.0.113." + i + ", 198.51.100.5"))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/meta").header("X-Forwarded-For", "203.0.113.99, 198.51.100.5"))
                .andExpect(status().isTooManyRequests());
    }
}
