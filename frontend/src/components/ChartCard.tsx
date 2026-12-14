"use client";

import { useId, useState, type ReactNode } from "react";
import type { DataTable } from "@/lib/charts";

type Props = {
  title: string;
  /** One line of text that says what the chart shows. It is the chart's text alternative, together with the table. */
  summary: string;
  /** The numbers behind the chart, shown on request. */
  table: DataTable;
  /** Controls for the chart (a select or two), shown next to the title. */
  actions?: ReactNode;
  note?: ReactNode;
  /** The chart itself. It is hidden from assistive technology: the summary and the table say the same in words. */
  children: ReactNode;
};

/** A titled card around a chart, with a text summary and a "Show table" toggle so the chart is never the only way in. */
export function ChartCard({ title, summary, table, actions, note, children }: Props) {
  const id = useId();
  const [showTable, setShowTable] = useState(false);
  return (
    <figure className="card chart" aria-labelledby={`${id}-title`}>
      <div className="chart-head">
        <figcaption id={`${id}-title`}>{title}</figcaption>
        {actions && <div className="chart-actions">{actions}</div>}
      </div>
      <p className="chart-summary">{summary}</p>
      <div className="chart-body" aria-hidden="true">
        {children}
      </div>
      {note && <p className="chart-note muted small">{note}</p>}
      <button
        type="button"
        className="btn small table-toggle"
        aria-expanded={showTable}
        aria-controls={`${id}-table`}
        onClick={() => setShowTable((s) => !s)}
      >
        {showTable ? "Hide table" : "Show table"}
      </button>
      <div id={`${id}-table`} className="scroll">
        {showTable && (
          <table className="data small" aria-labelledby={`${id}-title`}>
            <thead>
              <tr>
                {table.head.map((h) => (
                  <th key={h} scope="col">
                    {h}
                  </th>
                ))}
              </tr>
            </thead>
            <tbody>
              {table.rows.map((row, i) => (
                <tr key={i}>
                  {row.map((cell, j) => (
                    <td key={j}>{cell}</td>
                  ))}
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </figure>
  );
}

/** A labelled select for a chart card's header. */
export function ChartSelect<T extends string>({
  label,
  value,
  options,
  onChange,
}: {
  label: string;
  value: T;
  options: readonly { value: T; label: string }[];
  onChange: (value: T) => void;
}) {
  const id = useId();
  return (
    <span className="ctl">
      <label htmlFor={id}>{label}</label>
      <select id={id} value={value} onChange={(e) => onChange(e.target.value as T)}>
        {options.map((o) => (
          <option key={o.value} value={o.value}>
            {o.label}
          </option>
        ))}
      </select>
    </span>
  );
}
