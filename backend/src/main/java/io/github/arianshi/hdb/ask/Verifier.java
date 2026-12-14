package io.github.arianshi.hdb.ask;

import io.github.arianshi.hdb.analytics.Window;
import io.github.arianshi.hdb.insights.Fact;
import io.github.arianshi.hdb.insights.FactValue;
import io.github.arianshi.hdb.insights.Unit;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Checks that every number, year, town and direction word in a draft is backed by the facts the sentence cites. A
 * sentence that fails is never published; the answer is then rewritten or the question is declined.
 */
public final class Verifier {

    private static final Pattern STOREY = Pattern.compile("\\b\\d{2} TO \\d{2}\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern FLAT_TYPE = Pattern.compile("\\b\\d[- ]?ROOM\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern RISE = Pattern.compile("\\b(rose|grew|increased|up|higher|climbed|more)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern FALL = Pattern.compile("\\b(fell|declined|decreased|dropped|down|lower|less)\\b", Pattern.CASE_INSENSITIVE);

    /**
     * What a number in a sentence can be: S$ money, a month, a year, a percentage, or any other plain number.
     * Groups: money 1 to 3 (amount, decimals, M), month 4 and 5, year 6, percentage 7 and 8, plain 9 and 10.
     */
    private static final Pattern NUMBER = Pattern.compile(
            "S\\$(\\d{1,3}(?:,\\d{3})+|\\d+)(\\.\\d+)?(M)?"
                    + "|\\b(\\d{4})-(\\d{2})\\b"
                    + "|\\b(199\\d|20\\d{2})\\b"
                    + "|([+-]?)(\\d+(?:\\.\\d+)?)%"
                    + "|(?<![\\w.])(\\d{1,3}(?:,\\d{3})+|\\d+)(\\.\\d+)?(?![\\w])");

    private final Set<String> knownTowns;

    /** @param knownTowns every town the data has, in the data's upper-case form */
    public Verifier(Set<String> knownTowns) {
        this.knownTowns = Set.copyOf(knownTowns);
    }

    public Verification verify(Draft draft, List<Fact> facts) {
        Map<String, Fact> byId = new HashMap<>();
        for (Fact f : facts) {
            byId.putIfAbsent(f.id(), f);
        }
        List<VerificationIssue> issues = new ArrayList<>();
        for (int i = 0; i < draft.claims().size(); i++) {
            checkClaim(i, draft.claims().get(i), byId, issues);
        }
        return new Verification(issues.isEmpty(), issues);
    }

    private void checkClaim(int index, Claim claim, Map<String, Fact> byId, List<VerificationIssue> issues) {
        if (claim.factIds().isEmpty()) {
            issues.add(new VerificationIssue(index, IssueType.NO_CITATION, "the sentence cites no fact"));
            return;
        }
        List<Fact> cited = new ArrayList<>();
        for (String id : claim.factIds()) {
            Fact f = byId.get(id);
            if (f == null) {
                issues.add(new VerificationIssue(index, IssueType.UNKNOWN_FACT, "no fact is named " + id));
            } else {
                cited.add(f);
            }
        }
        if (cited.isEmpty()) {
            return;
        }
        String text = stripLabels(claim.text());
        checkTowns(index, text, cited, issues);
        checkNumbers(index, text, cited, issues);
    }

    /** Storey ranges and flat types contain digits that are not figures, so they are taken out first. */
    static String stripLabels(String text) {
        return FLAT_TYPE.matcher(STOREY.matcher(text).replaceAll(" ")).replaceAll(" ");
    }

    private void checkTowns(int index, String text, List<Fact> cited, List<VerificationIssue> issues) {
        Set<String> covered = new HashSet<>();
        for (Fact f : cited) {
            for (String t : f.towns()) {
                covered.add(t.toUpperCase(Locale.ROOT));
            }
        }
        String upper = text.toUpperCase(Locale.ROOT);
        for (String town : knownTowns) {
            if (Pattern.compile("(?<![A-Z])" + Pattern.quote(town) + "(?![A-Z])").matcher(upper).find() && !covered.contains(town)) {
                issues.add(new VerificationIssue(index, IssueType.TOWN_NOT_IN_FACTS, "the facts do not cover " + town));
            }
        }
    }

    private void checkNumbers(int index, String text, List<Fact> cited, List<VerificationIssue> issues) {
        Window span = span(cited);
        Matcher m = NUMBER.matcher(text);
        while (m.find()) {
            if (m.group(1) != null) {
                checkMoney(index, m, cited, issues);
            } else if (m.group(4) != null) {
                YearMonth month = YearMonth.of(Integer.parseInt(m.group(4)), Integer.parseInt(m.group(5)));
                if (month.isBefore(span.from()) || month.isAfter(span.to())) {
                    issues.add(outside(index, m.group(), span));
                }
            } else if (m.group(6) != null) {
                int year = Integer.parseInt(m.group(6));
                if (year < span.from().getYear() || year > span.to().getYear()) {
                    issues.add(outside(index, m.group(), span));
                }
            } else if (m.group(8) != null) {
                checkPercent(index, m, text, cited, issues);
            } else if (m.group(9) != null) {
                checkPlain(index, m, cited, issues);
            }
        }
    }

    private static VerificationIssue outside(int index, String what, Window span) {
        return new VerificationIssue(
                index,
                IssueType.YEAR_OUT_OF_RANGE,
                what + " is outside the period the facts cover (" + span.from() + " to " + span.to() + ")");
    }

    private static void checkMoney(int index, Matcher m, List<Fact> cited, List<VerificationIssue> issues) {
        String digits = m.group(1).replace(",", "");
        double printed = Double.parseDouble(digits + (m.group(2) == null ? "" : m.group(2)));
        double tolerance;
        double value;
        if (m.group(3) != null) {
            int decimals = m.group(2) == null ? 0 : m.group(2).length() - 1;
            value = printed * 1_000_000;
            tolerance = 0.5 * Math.pow(10, 6 - decimals);
        } else {
            value = printed;
            tolerance = printed >= 10_000 ? 500 : 0.5;
        }
        for (Fact f : cited) {
            for (FactValue v : f.values().values()) {
                if ((v.unit() == Unit.SGD || v.unit() == Unit.SGD_PER_SQM) && Math.abs(v.value() - value) <= tolerance) {
                    return;
                }
            }
        }
        issues.add(new VerificationIssue(index, IssueType.NUMBER_MISMATCH, m.group() + " matches no cited value"));
    }

    private static void checkPercent(int index, Matcher m, String text, List<Fact> cited, List<VerificationIssue> issues) {
        String sign = m.group(7);
        String number = m.group(8);
        double p = Double.parseDouble(number);
        double tolerance = tolerance(number.contains(".") ? number.substring(number.indexOf('.') + 1) : "");
        List<Double> percents = new ArrayList<>();
        for (Fact f : cited) {
            for (FactValue v : f.values().values()) {
                if (v.unit() == Unit.PCT) {
                    percents.add(v.value());
                }
            }
        }
        if (!sign.isEmpty()) {
            double signed = sign.equals("-") ? -p : p;
            if (percents.stream().anyMatch(c -> Math.abs(c - signed) <= tolerance)) {
                return;
            }
            if (percents.stream().anyMatch(c -> Math.abs(Math.abs(c) - p) <= tolerance)) {
                issues.add(new VerificationIssue(index, IssueType.DIRECTION_MISMATCH, m.group() + " has the wrong sign"));
                return;
            }
            issues.add(new VerificationIssue(index, IssueType.NUMBER_MISMATCH, m.group() + " matches no cited change"));
            return;
        }
        List<Double> sameSize = percents.stream().filter(c -> Math.abs(Math.abs(c) - p) <= tolerance).toList();
        if (sameSize.isEmpty()) {
            issues.add(new VerificationIssue(index, IssueType.NUMBER_MISMATCH, m.group() + " matches no cited change"));
            return;
        }
        String clause = clauseAround(text, m.start(), m.end());
        boolean rise = RISE.matcher(clause).find();
        boolean fall = FALL.matcher(clause).find();
        if (rise == fall) {
            return;
        }
        boolean agrees = sameSize.stream().anyMatch(c -> rise ? c > 0 : c < 0);
        if (!agrees) {
            issues.add(new VerificationIssue(
                    index, IssueType.DIRECTION_MISMATCH, "the text says " + (rise ? "up" : "down") + " but the fact says otherwise for " + m.group()));
        }
    }

    private static void checkPlain(int index, Matcher m, List<Fact> cited, List<VerificationIssue> issues) {
        String number = m.group(9) + (m.group(10) == null ? "" : m.group(10));
        if (m.group(10) == null && number.replace(",", "").length() < 2) {
            return; // a single digit is a word-like count ("1 room"), not a figure
        }
        double p = Double.parseDouble(number.replace(",", ""));
        double tolerance = tolerance(m.group(10) == null ? "" : m.group(10).substring(1));
        for (Fact f : cited) {
            for (FactValue v : f.values().values()) {
                if (Math.abs(v.value() - p) <= tolerance) {
                    return;
                }
            }
        }
        issues.add(new VerificationIssue(index, IssueType.NUMBER_MISMATCH, m.group() + " matches no cited value"));
    }

    /** Half a unit of the last digit shown: 0.05 for "6.8", 0.5 for "530", 0.005 for "0.46". */
    private static double tolerance(String decimals) {
        return decimals.isEmpty() ? 0.5 : 0.5 * Math.pow(10, -decimals.length());
    }

    private static String clauseAround(String text, int start, int end) {
        int from = 0;
        for (int i = start - 1; i >= 0; i--) {
            if (".;!?".indexOf(text.charAt(i)) >= 0) {
                from = i + 1;
                break;
            }
        }
        int to = text.length();
        for (int i = end; i < text.length(); i++) {
            if (".;!?".indexOf(text.charAt(i)) >= 0) {
                to = i;
                break;
            }
        }
        return text.substring(from, to);
    }

    private static Window span(List<Fact> cited) {
        YearMonth from = cited.stream().map(f -> f.period().from()).min(YearMonth::compareTo).orElseThrow();
        YearMonth to = cited.stream().map(f -> f.period().to()).max(YearMonth::compareTo).orElseThrow();
        return new Window(from, to);
    }
}
