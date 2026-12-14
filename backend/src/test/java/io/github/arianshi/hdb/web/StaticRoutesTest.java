package io.github.arianshi.hdb.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.arianshi.hdb.support.AbstractAppTest;
import org.junit.jupiter.api.Test;

class StaticRoutesTest extends AbstractAppTest {

    @Test
    void staticPagesForwardToExportedHtml() throws Exception {
        mvc.perform(get("/insights")).andExpect(status().isOk()).andExpect(forwardedUrl("/insights.html"));
        mvc.perform(get("/ask")).andExpect(status().isOk()).andExpect(forwardedUrl("/ask.html"));
    }
}
