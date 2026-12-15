import type { Fact } from "@/lib/types";

/** One computed insight: its statement, its period, its sources and any caveat that goes with it. */
export function InsightCard({ fact }: { fact: Fact }) {
  return (
    <article className="card insight" aria-labelledby={`insight-${fact.id}`}>
      <h3 id={`insight-${fact.id}`}>{fact.statement}</h3>
      <p className="muted small">
        Period {fact.period.from} to {fact.period.to} · {fact.sources.join(", ")}
      </p>
      {fact.caveats.map((c) => (
        <p key={c} className="caveat small">
          {c}.
        </p>
      ))}
    </article>
  );
}
