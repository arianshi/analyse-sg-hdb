package io.github.arianshi.hdb.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.arianshi.hdb.ask.AskService;
import io.github.arianshi.hdb.support.AbstractAppTest;
import io.github.arianshi.hdb.support.QueuedAskConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MvcResult;

@Import(QueuedAskConfig.class)
class AskHeartbeatTest extends AbstractAppTest {

    @Autowired
    AskService ask;

    @AfterEach
    void clear() {
        QueuedAskConfig.PENDING.clear();
    }

    @Test
    void heartbeatReachesOpenStreams() throws Exception {
        String body = mvc.perform(post("/api/ask").contentType("application/json")
                        .content("{\"question\":\"Punggol prices over time\"}"))
                .andExpect(status().isAccepted())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String id = body.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        MvcResult started = mvc.perform(get("/api/ask/" + id + "/events"))
                .andExpect(request().asyncStarted())
                .andReturn();
        ask.heartbeat();
        QueuedAskConfig.PENDING.poll().run();

        String events = mvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(events).contains(":heartbeat");
    }
}
