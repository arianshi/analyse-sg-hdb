import type { AskEvent } from "@/lib/types";

/** The stages of a run, in order, with what each one found. */
export function StageTimeline({ events }: { events: AskEvent[] }) {
  if (events.length === 0) return <p className="muted small">Waiting for the first stage…</p>;
  return (
    <ol className="timeline" aria-label="Stages">
      {events.map((e) => (
        <li key={e.seq}>
          <span className="stage-name">{e.stage}</span> {e.message}
        </li>
      ))}
    </ol>
  );
}
