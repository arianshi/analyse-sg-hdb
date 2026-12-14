package io.github.arianshi.hdb.ask;

import io.github.arianshi.hdb.data.MetaInfo;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The names a question can use: the towns and flat types the data has, the short names people use for some towns,
 * and the months the data covers.
 *
 * @param towns every town, in the data's upper-case form
 * @param flatTypes every flat type
 * @param aliases short or alternative names (upper case) mapped to the town they mean
 * @param firstMonth earliest month covered
 * @param lastCompleteMonth latest month covered whose sales are whole
 */
public record Vocabulary(
        List<String> towns,
        List<String> flatTypes,
        Map<String, String> aliases,
        YearMonth firstMonth,
        YearMonth lastCompleteMonth) {

    /** Short names for towns, kept only when the town they name is in the data. */
    private static final Map<String, String> KNOWN_ALIASES = Map.of(
            "AMK", "ANG MO KIO",
            "KALLANG", "KALLANG/WHAMPOA",
            "WHAMPOA", "KALLANG/WHAMPOA",
            "CENTRAL", "CENTRAL AREA");

    public Vocabulary {
        towns = List.copyOf(towns);
        flatTypes = List.copyOf(flatTypes);
        aliases = Map.copyOf(aliases);
    }

    public static Vocabulary from(MetaInfo meta, YearMonth lastCompleteMonth) {
        Map<String, String> aliases = new LinkedHashMap<>();
        for (Map.Entry<String, String> e : KNOWN_ALIASES.entrySet()) {
            if (meta.towns().contains(e.getValue())) {
                aliases.put(e.getKey(), e.getValue());
            }
        }
        return new Vocabulary(meta.towns(), meta.flatTypes(), aliases, meta.firstMonth(), lastCompleteMonth);
    }
}
