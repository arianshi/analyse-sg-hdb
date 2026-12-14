package io.github.arianshi.hdb.insights;

import io.github.arianshi.hdb.analytics.Window;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * One computed, cited statement. Every number in {@code statement} is one of {@code values}, and the statement is only
 * ever built from them, so a report can be checked against the facts it cites.
 *
 * @param id a stable name such as {@code yoy}
 * @param kind what the fact says
 * @param statement the sentence, in plain English
 * @param values the numbers the statement prints, by name. Keys {@code town:NAME} hold a town's number.
 * @param scope what the fact is about
 * @param period the months the numbers come from
 * @param sources where the data came from
 * @param caveats what the reader should know about the numbers
 * @param importance how much the fact matters, from 0 to 1, for ordering
 */
public record Fact(
        String id,
        FactKind kind,
        String statement,
        Map<String, FactValue> values,
        Scope scope,
        Window period,
        List<String> sources,
        List<String> caveats,
        double importance) {

    /** The key prefix for a value that belongs to one town. */
    public static final String TOWN_KEY = "town:";

    public Fact {
        values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
        sources = List.copyOf(sources);
        caveats = List.copyOf(caveats);
    }

    /** Every town the fact mentions: its scope's town, and the towns it has values for. */
    public Set<String> towns() {
        Set<String> out = new LinkedHashSet<>();
        if (scope != null && scope.town() != null) {
            out.add(scope.town());
        }
        for (String key : values.keySet()) {
            if (key.startsWith(TOWN_KEY)) {
                out.add(key.substring(TOWN_KEY.length()));
            }
        }
        return out;
    }
}
