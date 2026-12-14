package io.github.arianshi.hdb.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.arianshi.hdb.support.AbstractAppTest;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

class ExplorerApiTest extends AbstractAppTest {

    /** Every JSON endpoint, with the selection it is asked about. The CSV is checked separately (it streams). */
    private static final List<String> ENDPOINTS = List.of(
            "/api/meta",
            "/api/summary",
            "/api/trend",
            "/api/towns/ranking",
            "/api/distribution",
            "/api/lease-effect",
            "/api/storey-premium",
            "/api/transactions");

    private MockHttpServletRequestBuilder withTown(String path, String town) {
        return get(path).param("town", town);
    }

    @Test
    void everyEndpointAnswersOnFixture() throws Exception {
        for (String path : ENDPOINTS) {
            mvc.perform(get(path)).andExpect(status().isOk());
        }
    }

    @Test
    void summaryForAmkIn2024() throws Exception {
        mvc.perform(get("/api/summary")
                        .param("town", "ANG MO KIO")
                        .param("from", "2024-01")
                        .param("to", "2024-12"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactions").value(36))
                .andExpect(jsonPath("$.medianPrice").value(529_500.0));
    }

    @Test
    void metaDescribesData() throws Exception {
        mvc.perform(get("/api/meta"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latestMonth").value("2024-12"))
                .andExpect(jsonPath("$.latestMonthPartial").value(false))
                .andExpect(jsonPath("$.provenance.mode").value("SNAPSHOT"))
                .andExpect(jsonPath("$.towns.length()").value(2));
    }

    @Test
    void repeatedTownParameterSelectsSeveralTowns() throws Exception {
        mvc.perform(get("/api/summary").param("town", "ANG MO KIO").param("town", "BISHAN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.transactions").value(216));
    }

    @Test
    void zeroMatchReturns200EverywhereWithoutNaN() throws Exception {
        for (String path : ENDPOINTS) {
            String body = mvc.perform(withTown(path, "PUNGGOL"))
                    .andExpect(status().isOk())
                    .andReturn()
                    .getResponse()
                    .getContentAsString();
            assertThat(body).as(path).doesNotContain("NaN");
        }
    }

    @Test
    void badInputIs400ProblemDetail() throws Exception {
        String[][] bad = {
            {"/api/summary", "from", "2024-12", "to", "2024-01"},
            {"/api/summary", "from", "2024-13"},
            {"/api/trend", "metric", "FOO"},
            {"/api/transactions", "size", "500"},
            {"/api/transactions", "sort", "foo"},
            {"/api/distribution", "bins", "0"},
            {"/api/summary", "priceMin", "abc"},
        };
        for (String[] request : bad) {
            MockHttpServletRequestBuilder req = get(request[0]);
            for (int i = 1; i < request.length; i += 2) {
                req.param(request[i], request[i + 1]);
            }
            mvc.perform(req)
                    .andExpect(status().isBadRequest())
                    .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                    .andExpect(jsonPath("$.detail").isNotEmpty());
        }
    }

    @Test
    void csvDownload() throws Exception {
        MvcResult started = mvc.perform(get("/api/transactions.csv"))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult done = mvc.perform(asyncDispatch(started))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Disposition", "attachment; filename=\"hdb-resale.csv\""))
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andReturn();

        String body = done.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body.lines()).hasSize(217);
    }

    @Test
    void openApiDocsServed() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    void corsAllowsDevOrigin() throws Exception {
        mvc.perform(options("/api/meta")
                        .header("Origin", "http://localhost:3000")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:3000"));
    }
}
