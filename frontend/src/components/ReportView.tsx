import type { AskResult } from "@/lib/types";
import { FactList } from "./FactList";
import { ProviderBar } from "./ProviderBar";
import { VerificationBadge } from "./VerificationBadge";

/** A published answer: each sentence, the facts it cites as links, the verification, and who wrote it. */
export function ReportView({ result }: { result: AskResult }) {
  return (
    <article className="card report">
      <VerificationBadge verification={result.verification} />
      {result.report?.claims.map((c, i) => (
        <p key={i} className="claim">
          {c.text}{" "}
          {c.factIds.map((id) => (
            <a key={id} className="chip" href={`#fact-${id}`}>
              {id}
            </a>
          ))}
        </p>
      ))}
      {result.warnings.map((w) => (
        <p key={w} className="muted small">
          {w}
        </p>
      ))}
      <ProviderBar result={result} />
      <FactList facts={result.facts} />
    </article>
  );
}
