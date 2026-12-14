"use client";

import { useId, useState, type KeyboardEvent } from "react";
import { EMPTY_FILTERS, activeFilterCount, monthRange, type Filters } from "@/lib/filters";
import { monthLabel, storeyLabel, titleCase } from "@/lib/format";
import type { Meta } from "@/lib/types";

type ListField = "towns" | "flatTypes" | "flatModels" | "storeyRanges";

type Props = {
  meta: Meta;
  filters: Filters;
  onChange: (next: Filters) => void;
  /** The CSV of the sales that match, linked as a download. */
  csvUrl: string;
};

/**
 * A text field for a price bound. The draft is what the user has typed; it becomes the filter only on Enter or when the
 * field loses focus. When the committed value changes from outside, the draft follows it.
 */
function useDraft(committed: number | undefined) {
  const [text, setText] = useState(committed?.toString() ?? "");
  const [seen, setSeen] = useState(committed);
  if (seen !== committed) {
    setSeen(committed);
    setText(committed?.toString() ?? "");
  }
  return [text, setText] as const;
}

function CheckGroup({
  legend,
  options,
  selected,
  onToggle,
}: {
  legend: string;
  options: { value: string; label: string }[];
  selected: string[];
  onToggle: (value: string) => void;
}) {
  const shown = selected.length > 0 ? `${legend} (${selected.length} selected)` : legend;
  return (
    <fieldset>
      <legend>{shown}</legend>
      <div className="checks">
        {options.map((o) => (
          <label key={o.value}>
            <input type="checkbox" checked={selected.includes(o.value)} onChange={() => onToggle(o.value)} />
            {o.label}
          </label>
        ))}
      </div>
    </fieldset>
  );
}

/** The narrowing controls: towns, flat types, models, storeys, the sales period and the price range. */
export function FilterPanel({ meta, filters, onChange, csvUrl }: Props) {
  const id = useId();
  const [open, setOpen] = useState(false);
  const [priceError, setPriceError] = useState<string | null>(null);
  const [minText, setMinText] = useDraft(filters.priceMin);
  const [maxText, setMaxText] = useDraft(filters.priceMax);

  const months = monthRange(meta.firstMonth, meta.latestMonth);
  const monthText = (m: string) =>
    m === meta.latestMonth && meta.latestMonthPartial ? `${monthLabel(m)} (partial)` : monthLabel(m);
  // From can be no later than the To, and To no earlier than the From: the list never offers an empty period.
  const fromOptions = months.filter((m) => !filters.to || m <= filters.to);
  const toOptions = months.filter((m) => !filters.from || m >= filters.from);

  const toggle = (field: ListField, value: string) => {
    const current = filters[field];
    const next = current.includes(value) ? current.filter((v) => v !== value) : [...current, value];
    onChange({ ...filters, [field]: next });
  };

  const setPeriod = (field: "from" | "to", value: string) => {
    const next: Filters = { ...filters };
    if (value) next[field] = value;
    else delete next[field];
    onChange(next);
  };

  const commitPrice = (kind: "min" | "max", text: string, committed: number | undefined) => {
    const value = text.trim() === "" ? undefined : Number(text);
    if (value !== undefined && (!Number.isFinite(value) || value < 0)) {
      setPriceError("Enter a price in S$, or leave the box empty");
      return;
    }
    if (value === committed) {
      setPriceError(null);
      return;
    }
    const min = kind === "min" ? value : filters.priceMin;
    const max = kind === "max" ? value : filters.priceMax;
    if (min !== undefined && max !== undefined && min > max) {
      setPriceError(
        kind === "min" ? "Minimum price must not be above the maximum" : "Maximum price must not be below the minimum",
      );
      return;
    }
    setPriceError(null);
    const next: Filters = { ...filters };
    delete next.priceMin;
    delete next.priceMax;
    if (min !== undefined) next.priceMin = min;
    if (max !== undefined) next.priceMax = max;
    onChange(next);
  };

  const onPriceKey = (kind: "min" | "max", committed: number | undefined, text: string) => (e: KeyboardEvent) => {
    if (e.key === "Enter") commitPrice(kind, text, committed);
  };

  return (
    <aside className="card filters" aria-label="Filters">
      <button
        type="button"
        className="btn small filters-toggle"
        aria-expanded={open}
        aria-controls={`${id}-body`}
        onClick={() => setOpen((o) => !o)}
      >
        {open ? "Hide filters" : "Show filters"}
      </button>
      <div id={`${id}-body`} className="filters-body" data-open={open ? "true" : "false"}>
        <div className="filters-body-inner">
          <CheckGroup
            legend="Town"
            options={meta.towns.map((t) => ({ value: t, label: titleCase(t) }))}
            selected={filters.towns}
            onToggle={(v) => toggle("towns", v)}
          />
          <CheckGroup
            legend="Flat type"
            options={meta.flatTypes.map((t) => ({ value: t, label: titleCase(t) }))}
            selected={filters.flatTypes}
            onToggle={(v) => toggle("flatTypes", v)}
          />
          <CheckGroup
            legend="Flat model"
            options={meta.flatModels.map((t) => ({ value: t, label: titleCase(t) }))}
            selected={filters.flatModels}
            onToggle={(v) => toggle("flatModels", v)}
          />
          <CheckGroup
            legend="Storey range"
            options={meta.storeyRanges.map((s) => ({ value: s, label: storeyLabel(s) }))}
            selected={filters.storeyRanges}
            onToggle={(v) => toggle("storeyRanges", v)}
          />

          <fieldset>
            <legend>Sales period</legend>
            <div className="field-row">
              <span className="ctl">
                <label htmlFor={`${id}-from`}>From</label>
                <select id={`${id}-from`} value={filters.from ?? ""} onChange={(e) => setPeriod("from", e.target.value)}>
                  <option value="">Earliest</option>
                  {fromOptions.map((m) => (
                    <option key={m} value={m}>
                      {monthText(m)}
                    </option>
                  ))}
                </select>
              </span>
              <span className="ctl">
                <label htmlFor={`${id}-to`}>To</label>
                <select id={`${id}-to`} value={filters.to ?? ""} onChange={(e) => setPeriod("to", e.target.value)}>
                  <option value="">Latest</option>
                  {toOptions.map((m) => (
                    <option key={m} value={m}>
                      {monthText(m)}
                    </option>
                  ))}
                </select>
              </span>
            </div>
          </fieldset>

          <fieldset>
            <legend>Price (S$)</legend>
            <div className="field-row">
              <span className="ctl">
                <label htmlFor={`${id}-min`}>Minimum price</label>
                <input
                  id={`${id}-min`}
                  type="number"
                  inputMode="numeric"
                  min="0"
                  step="1000"
                  value={minText}
                  onChange={(e) => setMinText(e.target.value)}
                  onBlur={() => commitPrice("min", minText, filters.priceMin)}
                  onKeyDown={onPriceKey("min", filters.priceMin, minText)}
                />
              </span>
              <span className="ctl">
                <label htmlFor={`${id}-max`}>Maximum price</label>
                <input
                  id={`${id}-max`}
                  type="number"
                  inputMode="numeric"
                  min="0"
                  step="1000"
                  value={maxText}
                  onChange={(e) => setMaxText(e.target.value)}
                  onBlur={() => commitPrice("max", maxText, filters.priceMax)}
                  onKeyDown={onPriceKey("max", filters.priceMax, maxText)}
                />
              </span>
            </div>
            {priceError && (
              <p className="field-error" role="alert">
                {priceError}
              </p>
            )}
          </fieldset>

          <div className="field-row">
            <button
              type="button"
              className="btn"
              disabled={activeFilterCount(filters) === 0}
              onClick={() => onChange(EMPTY_FILTERS)}
            >
              Reset
            </button>
            <a className="btn" href={csvUrl} download>
              Export CSV
            </a>
          </div>
        </div>
      </div>
    </aside>
  );
}
