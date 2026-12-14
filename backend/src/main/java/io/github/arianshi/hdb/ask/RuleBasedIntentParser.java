package io.github.arianshi.hdb.ask;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Works out a question from keywords and patterns, with no model. It answers the common questions about towns, flat
 * types, years and measures, and says plainly when a question is outside the data.
 */
public final class RuleBasedIntentParser implements IntentParser {

    private static final Pattern YEAR = Pattern.compile("\\b(19\\d{2}|20\\d{2})\\b");
    private static final Pattern YEAR_RANGE =
            Pattern.compile("\\b(19\\d{2}|20\\d{2})\\s*(?:-|\\u2013|to|and)\\s*(19\\d{2}|20\\d{2})\\b");
    private static final Pattern LAST_YEARS =
            Pattern.compile("\\blast\\s+(\\d+|one|two|three|four|five|six|seven|eight|nine|ten)\\s+years?\\b");
    private static final Pattern ROOMS = Pattern.compile("\\b(\\d)[- ]?room\\b");
    private static final Pattern CAPITALISED_PLACE =
            Pattern.compile("\\b(?:in|at|around|near|for)\\s+((?:[A-Z][A-Za-z'/-]+)(?:\\s+[A-Z][A-Za-z'/-]+)*)");

    private static final Set<String> OUT_OF_SCOPE_WORDS = Set.of(
            "RENT", "RENTAL", "RENTS", "BTO", "CONDO", "CONDOMINIUM", "PRIVATE", "COE", "MORTGAGE", "LOAN", "PREDICT",
            "FORECAST");
    private static final Set<String> NOT_PLACES = Set.of(
            "SINGAPORE", "HDB", "WHICH", "WHAT", "HOW", "WHEN", "WHERE", "COMPARE", "PRICES", "PRICE", "THE", "ALL");

    /** Each analysis with the words that ask for it. The first word that matches is enough. */
    private static final List<AnalysisWords> ANALYSES = List.of(
            new AnalysisWords(AnalysisKind.COMPARE, "compare", "vs", "versus"),
            new AnalysisWords(AnalysisKind.TOP_TOWNS, "most expensive", "highest", "priciest", "dearest"),
            new AnalysisWords(AnalysisKind.CHEAPEST_TOWNS, "cheapest", "lowest", "most affordable", "least expensive"),
            new AnalysisWords(AnalysisKind.RISERS, "rose most", "fastest", "biggest increase", "grew most", "risen most", "rising"),
            new AnalysisWords(AnalysisKind.LEASE, "lease"),
            new AnalysisWords(AnalysisKind.STOREY, "storey", "floor"),
            new AnalysisWords(AnalysisKind.ANOMALIES, "unusual", "spike", "anomal"),
            new AnalysisWords(AnalysisKind.RECORD, "record", "ever"),
            new AnalysisWords(AnalysisKind.TREND, "trend", "over time", "history"));

    private record AnalysisWords(AnalysisKind kind, String... words) {}

    private record TownHit(int at, String town) {}

    private record Years(Integer from, Integer to, String outOfRange) {}

    private final Supplier<Vocabulary> vocabulary;

    /** @param vocabulary the names the data has; read at each question, so a refresh is picked up */
    public RuleBasedIntentParser(Supplier<Vocabulary> vocabulary) {
        this.vocabulary = vocabulary;
    }

    @Override
    public Intent parse(String question) {
        Vocabulary vocab = vocabulary.get();
        String lower = question.toLowerCase(Locale.ROOT);

        String outOfScope = outOfScope(lower);
        if (outOfScope != null) {
            return unanswerable(outOfScope);
        }
        String unknownPlace = unknownPlace(question, vocab);
        if (unknownPlace != null) {
            return unanswerable("The data has no place called " + unknownPlace + ", so I cannot answer about it.");
        }
        Years years = years(lower, vocab);
        if (years.outOfRange() != null) {
            return unanswerable(years.outOfRange());
        }

        List<String> towns = towns(question.toUpperCase(Locale.ROOT), vocab);
        List<String> flatTypes = flatTypes(lower, vocab);
        Measure measure = lower.contains("per sqm") || lower.contains("psm") || lower.contains("per square metre")
                        || lower.contains("per square meter")
                ? Measure.PRICE_PER_SQM
                : Measure.PRICE;
        List<AnalysisKind> analyses = analyses(lower);
        analyses.removeIf(k -> k == AnalysisKind.COMPARE && towns.size() < 2);
        if (analyses.isEmpty()) {
            analyses.add(AnalysisKind.TREND);
        }
        return new Intent(true, null, towns, flatTypes, years.from(), years.to(), measure, analyses);
    }

    private static Intent unanswerable(String reason) {
        return new Intent(false, reason, List.of(), List.of(), null, null, Measure.PRICE, List.of());
    }

    private static String outOfScope(String lower) {
        for (String word : lower.split("[^a-z]+")) {
            if (OUT_OF_SCOPE_WORDS.contains(word.toUpperCase(Locale.ROOT))) {
                return "The data covers HDB resale flat prices only, so I cannot answer about " + word + ".";
            }
        }
        if (lower.contains("will be") || lower.contains("in the future") || lower.contains("next year")) {
            return "I cannot forecast future prices; the data covers past sales only.";
        }
        return null;
    }

    /** Known towns and their short names, in the order they appear in the question, without repeats. */
    private static List<String> towns(String upper, Vocabulary vocab) {
        List<TownHit> hits = new ArrayList<>();
        for (String town : vocab.towns()) {
            addHits(upper, town, town, hits);
        }
        for (var alias : vocab.aliases().entrySet()) {
            addHits(upper, alias.getKey(), alias.getValue(), hits);
        }
        hits.sort(Comparator.comparingInt(TownHit::at));
        List<String> found = new ArrayList<>();
        for (TownHit h : hits) {
            if (!found.contains(h.town())) {
                found.add(h.town());
            }
        }
        return found;
    }

    private static void addHits(String upper, String name, String town, List<TownHit> out) {
        Matcher m = Pattern.compile("(?<![A-Z])" + Pattern.quote(name) + "(?![A-Z])").matcher(upper);
        while (m.find()) {
            out.add(new TownHit(m.start(), town));
        }
    }

    /** The first place named after "in", "at" and the like that the data does not have, or null. */
    private static String unknownPlace(String question, Vocabulary vocab) {
        Matcher m = CAPITALISED_PLACE.matcher(question);
        while (m.find()) {
            String phrase = m.group(1).trim();
            String upper = phrase.toUpperCase(Locale.ROOT);
            if (NOT_PLACES.contains(upper) || isMonth(phrase)) {
                continue;
            }
            boolean known = vocab.towns().contains(upper) || vocab.aliases().containsKey(upper);
            if (!known) {
                return phrase;
            }
        }
        return null;
    }

    private static boolean isMonth(String phrase) {
        return phrase.matches("(?i)(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*(\\s+\\d{4})?");
    }

    /** The years a question asks about, and a message when one falls outside what the data covers. */
    private static Years years(String lower, Vocabulary vocab) {
        Integer from = null;
        Integer to = null;
        Matcher range = YEAR_RANGE.matcher(lower);
        Matcher last = LAST_YEARS.matcher(lower);
        if (range.find()) {
            from = Integer.parseInt(range.group(1));
            to = Integer.parseInt(range.group(2));
        } else if (last.find()) {
            from = vocab.lastCompleteMonth().getYear() - countWord(last.group(1)) + 1;
        } else {
            Matcher y = YEAR.matcher(lower);
            if (y.find()) {
                from = Integer.parseInt(y.group(1));
                boolean open = lower.matches(".*\\b(since|from|after)\\s+" + from + ".*");
                to = open ? null : from;
            }
        }
        int firstYear = vocab.firstMonth().getYear();
        int lastYear = vocab.lastCompleteMonth().getYear();
        boolean outside = (from != null && (from < firstYear || from > lastYear))
                || (to != null && (to < firstYear || to > lastYear));
        String message = outside
                ? "The data covers " + vocab.firstMonth() + " to " + vocab.lastCompleteMonth()
                        + ", so that year is outside what I can answer."
                : null;
        return new Years(from, to, message);
    }

    private static int countWord(String n) {
        return switch (n) {
            case "one" -> 1;
            case "two" -> 2;
            case "three" -> 3;
            case "four" -> 4;
            case "five" -> 5;
            case "six" -> 6;
            case "seven" -> 7;
            case "eight" -> 8;
            case "nine" -> 9;
            case "ten" -> 10;
            default -> Integer.parseInt(n);
        };
    }

    private static List<String> flatTypes(String lower, Vocabulary vocab) {
        List<String> out = new ArrayList<>();
        Matcher m = ROOMS.matcher(lower);
        while (m.find()) {
            String type = m.group(1) + " ROOM";
            if (vocab.flatTypes().contains(type) && !out.contains(type)) {
                out.add(type);
            }
        }
        if (lower.contains("exec") && vocab.flatTypes().contains("EXECUTIVE")) {
            out.add("EXECUTIVE");
        }
        return out;
    }

    private static List<AnalysisKind> analyses(String lower) {
        List<AnalysisKind> out = new ArrayList<>();
        for (AnalysisWords a : ANALYSES) {
            for (String word : a.words()) {
                if (lower.contains(word)) {
                    out.add(a.kind());
                    break;
                }
            }
        }
        return out;
    }
}
