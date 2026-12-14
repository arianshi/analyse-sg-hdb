package io.github.arianshi.hdb.ask;

import java.util.List;

/**
 * What a question is asking, as far as the data can answer it.
 *
 * @param answerable {@code false} when the question is outside the data or names something it does not cover
 * @param reason why it is not answerable, shown to the user; null when it is
 * @param towns towns named in the question, in order
 * @param flatTypes flat types named in the question
 * @param yearFrom first year asked about, or null for the start of the data
 * @param yearTo last year asked about, or null for the end of the data
 * @param measure price or price per sqm
 * @param analyses the analyses the question needs, in order
 */
public record Intent(
        boolean answerable,
        String reason,
        List<String> towns,
        List<String> flatTypes,
        Integer yearFrom,
        Integer yearTo,
        Measure measure,
        List<AnalysisKind> analyses) {

    public Intent {
        towns = List.copyOf(towns);
        flatTypes = List.copyOf(flatTypes);
        analyses = List.copyOf(analyses);
    }
}
