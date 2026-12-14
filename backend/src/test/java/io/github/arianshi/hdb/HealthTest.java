package io.github.arianshi.hdb;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.arianshi.hdb.support.AbstractAppTest;
import java.time.Duration;
import org.junit.jupiter.api.Test;

class HealthTest extends AbstractAppTest {

    @Test
    void livenessIsUp() throws Exception {
        mvc.perform(get("/actuator/health/liveness"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void propertiesBind() {
        assertThat(props.minSample()).isEqualTo(3);
        assertThat(props.datasetId()).isEqualTo("d_8b84c4ee58e3cfc0ece0d773c8ca6abc");
        assertThat(props.ask().heartbeat()).isEqualTo(Duration.ofSeconds(15));
    }
}
