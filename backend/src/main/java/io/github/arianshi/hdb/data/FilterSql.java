package io.github.arianshi.hdb.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Turns {@link Filters} into a SQL condition with named parameters. Empty lists and missing bounds add no clause. */
final class FilterSql {

    /**
     * A condition and the values for its named parameters.
     *
     * @param sql the condition, using {@code :name} placeholders; {@code TRUE} when nothing is filtered
     * @param params the value of each placeholder
     */
    record Clause(String sql, Map<String, Object> params) {}

    private FilterSql() {}

    static Clause where(Filters f) {
        List<String> parts = new ArrayList<>();
        Map<String, Object> params = new LinkedHashMap<>();
        if (!f.towns().isEmpty()) {
            parts.add("town IN (:towns)");
            params.put("towns", f.towns());
        }
        if (!f.flatTypes().isEmpty()) {
            parts.add("flat_type IN (:flatTypes)");
            params.put("flatTypes", f.flatTypes());
        }
        if (!f.flatModels().isEmpty()) {
            parts.add("flat_model IN (:flatModels)");
            params.put("flatModels", f.flatModels());
        }
        if (!f.storeyRanges().isEmpty()) {
            parts.add("storey_range IN (:storeyRanges)");
            params.put("storeyRanges", f.storeyRanges());
        }
        if (f.from() != null) {
            parts.add("sale_month >= :from");
            params.put("from", f.from().toString());
        }
        if (f.to() != null) {
            parts.add("sale_month <= :to");
            params.put("to", f.to().toString());
        }
        if (f.priceMin() != null) {
            parts.add("resale_price >= :priceMin");
            params.put("priceMin", f.priceMin());
        }
        if (f.priceMax() != null) {
            parts.add("resale_price <= :priceMax");
            params.put("priceMax", f.priceMax());
        }
        return new Clause(parts.isEmpty() ? "TRUE" : String.join(" AND ", parts), params);
    }
}
