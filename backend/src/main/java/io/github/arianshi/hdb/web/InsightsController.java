package io.github.arianshi.hdb.web;

import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.insights.Fact;
import io.github.arianshi.hdb.insights.InsightService;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** The computed, cited statements about a selection. */
@RestController
@RequestMapping("/api")
@Profile("!refresh-snapshot")
public class InsightsController {

    private final InsightService insights;

    public InsightsController(InsightService insights) {
        this.insights = insights;
    }

    @GetMapping("/insights")
    public List<Fact> insights(Filters filters) {
        return insights.insights(filters);
    }
}
