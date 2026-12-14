package io.github.arianshi.hdb.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.arianshi.hdb.support.AbstractAppTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "app.security.origin-secret=s3cret")
class OriginVerifyFilterTest extends AbstractAppTest {

    @Test
    void rejectsRequestsWithoutTheOriginHeader() throws Exception {
        mvc.perform(get("/api/meta"))
                .andExpect(status().isForbidden())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        mvc.perform(get("/insights")).andExpect(status().isForbidden());
    }

    @Test
    void rejectsAWrongOriginHeader() throws Exception {
        mvc.perform(get("/api/meta").header("X-Origin-Verify", "guess")).andExpect(status().isForbidden());
    }

    @Test
    void acceptsTheMatchingOriginHeader() throws Exception {
        mvc.perform(get("/api/meta").header("X-Origin-Verify", "s3cret")).andExpect(status().isOk());
    }

    @Test
    void healthProbesBypassTheCheck() throws Exception {
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/readiness")).andExpect(status().isOk());
    }
}
