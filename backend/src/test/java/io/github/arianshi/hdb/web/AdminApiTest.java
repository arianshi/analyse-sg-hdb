package io.github.arianshi.hdb.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.arianshi.hdb.data.DataService;
import io.github.arianshi.hdb.support.AbstractAppTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "app.refresh-api-key=test-key")
class AdminApiTest extends AbstractAppTest {

    @Autowired
    DataService data;

    @Test
    void refreshNeedsTheRightKey() throws Exception {
        mvc.perform(post("/api/admin/refresh")).andExpect(status().isForbidden());
        mvc.perform(post("/api/admin/refresh").header("X-API-Key", "wrong")).andExpect(status().isForbidden());
    }

    @Test
    void refreshWithTheKeyReloadsTheData() throws Exception {
        var before = data.current();

        mvc.perform(post("/api/admin/refresh").header("X-API-Key", "test-key"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rows").value(216));

        assertThat(data.current()).isNotSameAs(before);
    }
}
