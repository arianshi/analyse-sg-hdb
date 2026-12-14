package io.github.arianshi.hdb.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.arianshi.hdb.support.AbstractAppTest;
import org.junit.jupiter.api.Test;

class InsightsApiTest extends AbstractAppTest {

    @Test
    void insightsEndpoint() throws Exception {
        mvc.perform(get("/api/insights"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == 'yoy')].statement").isNotEmpty())
                .andExpect(jsonPath("$[0].sources[0]").value("data.gov.sg:d_8b84c4ee58e3cfc0ece0d773c8ca6abc"));
    }

    @Test
    void insightsForAThinTownAreEmpty() throws Exception {
        mvc.perform(get("/api/insights").param("town", "PUNGGOL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));
    }
}
