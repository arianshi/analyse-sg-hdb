package io.github.arianshi.hdb.insights;

import java.time.YearMonth;
import java.util.List;
import java.util.Locale;

/**
 * How numbers read in a sentence: the same rules as the explorer, so a figure on a chart and in an insight match.
 * S$ amounts round to the nearest thousand from S$10,000 (S$1.25M from a million), percentages to one decimal.
 */
public final class Format {

    private static final String[] MONTHS = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

    private Format() {}

    /** 529500 becomes "S$530,000"; 5295 becomes "S$5,295"; 1254000 becomes "S$1.25M". */
    public static String sgd(double v) {
        String sign = v < 0 ? "-" : "";
        double a = Math.abs(v);
        if (a >= 1_000_000) {
            return sign + "S$" + String.format(Locale.ROOT, "%.2fM", Math.round(a / 10_000) / 100.0);
        }
        if (a >= 10_000) {
            return sign + "S$" + group(Math.round(a / 1000.0) * 1000);
        }
        return sign + "S$" + group(Math.round(a));
    }

    /** One decimal: pct(2.3188, true) is "+2.3%", pct(-6.8, false) is "-6.8%". A value that rounds to zero has no sign. */
    public static String pct(double v, boolean signed) {
        double r = Math.round(Math.abs(v) * 10) / 10.0;
        if (r == 0) {
            return "0.0%";
        }
        String sign = v < 0 ? "-" : signed ? "+" : "";
        return sign + String.format(Locale.ROOT, "%.1f", r) + "%";
    }

    /** A change in words: "rose 2.3%", "fell 6.8%", or "was unchanged" for a change that rounds to nothing. */
    public static String change(double pct) {
        if (Math.abs(pct) < 0.05) {
            return "was unchanged";
        }
        return (pct > 0 ? "rose " : "fell ") + pct(Math.abs(pct), false);
    }

    /** "2024-12" becomes "Dec 2024". */
    public static String month(YearMonth m) {
        return MONTHS[m.getMonthValue() - 1] + " " + m.getYear();
    }

    /** "ANG MO KIO" becomes "Ang Mo Kio"; "KALLANG/WHAMPOA" becomes "Kallang/Whampoa". */
    public static String town(String name) {
        StringBuilder out = new StringBuilder(name.length());
        boolean startOfWord = true;
        for (char c : name.toLowerCase(Locale.ROOT).toCharArray()) {
            out.append(startOfWord && Character.isLetter(c) ? Character.toUpperCase(c) : c);
            startOfWord = c == ' ' || c == '/' || c == '-' || Character.isDigit(c);
        }
        return out.toString();
    }

    /** A count with thousands separators. */
    public static String count(long n) {
        return group(n);
    }

    /** Joins items the way English lists them: "a", "a and b", "a, b and c". */
    public static String list(List<String> items) {
        if (items.isEmpty()) {
            return "";
        }
        if (items.size() == 1) {
            return items.get(0);
        }
        return String.join(", ", items.subList(0, items.size() - 1)) + " and " + items.get(items.size() - 1);
    }

    private static String group(long n) {
        return String.format(Locale.ROOT, "%,d", n);
    }
}
