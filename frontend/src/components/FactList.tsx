import type { Fact } from "@/lib/types";

/** The computed facts an answer is built from, each with its id so a sentence can point at it. */
export function FactList({ facts }: { facts: Fact[] }) {
  if (facts.length === 0) return null;
  return (
    <section aria-label="Facts">
      <h3>Facts</h3>
      <ol className="facts">
        {facts.map((f) => (
          <li key={f.id} id={`fact-${f.id}`}>
            <span className="chip">{f.id}</span> {f.statement}
            {f.caveats.map((c) => (
              <span key={c} className="muted small">
                {" "}
                {c}.
              </span>
            ))}
          </li>
        ))}
      </ol>
    </section>
  );
}
