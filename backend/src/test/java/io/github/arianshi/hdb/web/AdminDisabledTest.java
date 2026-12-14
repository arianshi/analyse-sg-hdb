package io.github.arianshi.hdb.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.arianshi.hdb.support.AbstractAppTest;
import org.junit.jupiter.api.Test;

/** With no key configured the refresh is off, whatever header is sent. */
class AdminDisabledTest extends AbstractAppTest {

    @Test
    void refreshDisabledWithoutKey() throws Exception {
        mvc.perform(post("/api/admin/refresh").header("X-API-Key", "anything")).andExpect(status().isForbidden());
    }
}
