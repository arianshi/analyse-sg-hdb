package io.github.arianshi.hdb.web;

import io.github.arianshi.hdb.analytics.DistributionService;
import io.github.arianshi.hdb.analytics.Histogram;
import io.github.arianshi.hdb.analytics.LeaseEffect;
import io.github.arianshi.hdb.analytics.LeaseService;
import io.github.arianshi.hdb.analytics.Metric;
import io.github.arianshi.hdb.analytics.PageResult;
import io.github.arianshi.hdb.analytics.Ranking;
import io.github.arianshi.hdb.analytics.RankingService;
import io.github.arianshi.hdb.analytics.Series;
import io.github.arianshi.hdb.analytics.Summary;
import io.github.arianshi.hdb.analytics.SummaryService;
import io.github.arianshi.hdb.analytics.TransactionsService;
import io.github.arianshi.hdb.analytics.TrendService;
import io.github.arianshi.hdb.data.DataService;
import io.github.arianshi.hdb.data.Filters;
import io.github.arianshi.hdb.data.GroupBy;
import io.github.arianshi.hdb.data.StoreyStat;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import java.nio.charset.StandardCharsets;

/** The explorer's read-only API. Every endpoint takes the same filters, so a page can ask any of them for one selection. */
@RestController
@RequestMapping("/api")
@Profile("!refresh-snapshot")
public class ExplorerController {

    private final DataService data;
    private final SummaryService summaries;
    private final TrendService trends;
    private final RankingService rankings;
    private final DistributionService distribution;
    private final LeaseService lease;
    private final TransactionsService transactions;

    public ExplorerController(
            DataService data,
            SummaryService summaries,
            TrendService trends,
            RankingService rankings,
            DistributionService distribution,
            LeaseService lease,
            TransactionsService transactions) {
        this.data = data;
        this.summaries = summaries;
        this.trends = trends;
        this.rankings = rankings;
        this.distribution = distribution;
        this.lease = lease;
        this.transactions = transactions;
    }

    @GetMapping("/meta")
    public MetaResponse meta() {
        return MetaResponse.of(data.current());
    }

    @GetMapping("/summary")
    public Summary summary(Filters filters) {
        return summaries.summary(filters);
    }

    @GetMapping("/trend")
    public List<Series> trend(
            Filters filters,
            @RequestParam(defaultValue = "MEDIAN_PRICE") Metric metric,
            @RequestParam(defaultValue = "NONE") GroupBy groupBy,
            @RequestParam(defaultValue = "8") int top) {
        return trends.trend(filters, metric, groupBy, top);
    }

    @GetMapping("/towns/ranking")
    public Ranking ranking(
            Filters filters,
            @RequestParam(defaultValue = "MEDIAN_PRICE") Metric metric,
            @RequestParam(defaultValue = "12") int windowMonths,
            @RequestParam(defaultValue = "5") int compareYears) {
        return rankings.ranking(filters, metric, windowMonths, compareYears);
    }

    @GetMapping("/distribution")
    public Histogram distribution(Filters filters, @RequestParam(defaultValue = "30") int bins) {
        return distribution.histogram(filters, bins);
    }

    @GetMapping("/lease-effect")
    public LeaseEffect leaseEffect(Filters filters, @RequestParam(defaultValue = "10") int binYears) {
        return lease.leaseEffect(filters, binYears);
    }

    @GetMapping("/storey-premium")
    public List<StoreyStat> storeyPremium(Filters filters) {
        return lease.storeyPremium(filters);
    }

    @GetMapping("/transactions")
    public PageResult transactions(
            Filters filters,
            @RequestParam(required = false) String sort,
            @RequestParam(required = false) String order,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "50") int size) {
        return transactions.page(filters, sort, order, page, size);
    }

    /** Every matching sale as a download. The rows are written as they are read, so the file is never held in memory. */
    @GetMapping(value = "/transactions.csv", produces = "text/csv")
    public ResponseEntity<StreamingResponseBody> transactionsCsv(Filters filters) {
        StreamingResponseBody body = out -> transactions.writeCsv(filters, out);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"hdb-resale.csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(body);
    }
}
