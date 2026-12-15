package io.github.arianshi.hdb.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.arianshi.hdb.support.AbstractAppTest;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

/** With the limit switched off, no request is refused, however many arrive. */
@TestPropertySource(properties = {"app.rate-limit.enabled=false", "app.rate-limit.requests-per-minute=1"})
class RateLimitDisabledTest extends AbstractAppTest {

    @Test
    void neverRefuses() throws Exception {
        for (int i = 0; i < 5; i++) {
            mvc.perform(get("/api/meta")).andExpect(status().isOk());
        }
    }
}
