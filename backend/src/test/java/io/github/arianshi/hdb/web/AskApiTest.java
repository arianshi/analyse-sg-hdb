package io.github.arianshi.hdb.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.arianshi.hdb.support.AbstractAppTest;
import io.github.arianshi.hdb.support.SyncAskConfig;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.context.annotation.Import;

@Import(SyncAskConfig.class)
class AskApiTest extends AbstractAppTest {

    @Test
    void askLifecycle() throws Exception {
        String body = mvc.perform(post("/api/ask")
                        .contentType("application/json")
                        .content("{\"question\":\"Compare Bishan and Ang Mo Kio prices in 2024\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.id").isNotEmpty())
                .andReturn()
                .getResponse()
                .getContentAsString();
        String id = body.replaceAll(".*\"id\":\"([^\"]+)\".*", "$1");

        MvcResult started = mvc.perform(get("/api/ask/" + id + "/events"))
                .andExpect(request().asyncStarted())
                .andReturn();
        String events = mvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(events).contains("event:stage").contains("event:result");

        mvc.perform(get("/api/ask/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    void questionValidation() throws Exception {
        mvc.perform(post("/api/ask").contentType("application/json").content("{\"question\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
        String tooLong = "x".repeat(301);
        mvc.perform(post("/api/ask").contentType("application/json").content("{\"question\":\"" + tooLong + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unknownRunIs404() throws Exception {
        mvc.perform(get("/api/ask/no-such-run"))
                .andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"));
    }

    @Test
    void samplesListFiveQuestions() throws Exception {
        mvc.perform(get("/api/ask/samples"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(5));
    }
}
