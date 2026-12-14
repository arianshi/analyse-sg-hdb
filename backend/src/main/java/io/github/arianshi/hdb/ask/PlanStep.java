package io.github.arianshi.hdb.ask;

import io.github.arianshi.hdb.analytics.Window;
import io.github.arianshi.hdb.data.Filters;

/**
 * One analysis to run.
 *
 * @param kind the analysis
 * @param filters the sales it covers
 * @param window the months it covers
 * @param measure the price or the price per sqm
 */
public record PlanStep(AnalysisKind kind, Filters filters, Window window, Measure measure) {}
