"use client";

import { useEffect, useState } from "react";
import { AskForm } from "@/components/AskForm";
import { CannotAnswer } from "@/components/CannotAnswer";
import { ErrorBanner } from "@/components/ErrorBanner";
import { Nav } from "@/components/Nav";
import { ReportView } from "@/components/ReportView";
import { StageTimeline } from "@/components/StageTimeline";
import { askQuestion, getSamples } from "@/lib/api";
import { useAskStream } from "@/hooks/useAskStream";

/** Ask a question; watch the stages; read the verified answer. */
export default function AskPage() {
  const [samples, setSamples] = useState<string[]>([]);
  const [id, setId] = useState<string | null>(null);
  const [submitError, setSubmitError] = useState<string | null>(null);
  const stream = useAskStream(id);

  useEffect(() => {
    getSamples()
      .then(setSamples)
      .catch(() => setSamples([]));
  }, []);

  const submit = (question: string) => {
    setSubmitError(null);
    askQuestion(question)
      .then((r) => setId(r.id))
      .catch((e: Error) => setSubmitError(e.message));
  };

  const busy = id !== null && !stream.done && stream.error === null;
  const result = stream.result;

  return (
    <>
      <Nav current="ask" />
      <div className="shell shell-single">
        <main className="content">
          <AskForm samples={samples} busy={busy} onSubmit={submit} />
          {submitError && <ErrorBanner message={submitError} />}
          {stream.error && <ErrorBanner message={stream.error} />}
          {id && <StageTimeline events={stream.events} />}
          {result && result.status === "CANNOT_ANSWER" && <CannotAnswer reason={result.reason} />}
          {result && result.status !== "CANNOT_ANSWER" && result.report && <ReportView result={result} />}
          {result && result.status === "FAILED" && !result.report && (
            <ErrorBanner message={result.reason ?? "The answer could not be produced."} />
          )}
        </main>
      </div>
    </>
  );
}
