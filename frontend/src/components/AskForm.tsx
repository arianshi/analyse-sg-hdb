"use client";

import { useState, type FormEvent } from "react";

type Props = {
  samples: string[];
  busy: boolean;
  onSubmit: (question: string) => void;
};

/** The question box, with sample questions that fill it. */
export function AskForm({ samples, busy, onSubmit }: Props) {
  const [text, setText] = useState("");
  const submit = (e: FormEvent) => {
    e.preventDefault();
    const q = text.trim();
    if (q.length >= 3 && !busy) onSubmit(q);
  };
  return (
    <form onSubmit={submit} className="ask-form" aria-label="Ask a question">
      <label htmlFor="question">Ask a question about HDB resale prices</label>
      <div className="field-row">
        <input id="question" value={text} onChange={(e) => setText(e.target.value)} maxLength={300} />
        <button type="submit" className="btn" disabled={busy || text.trim().length < 3}>
          Ask
        </button>
      </div>
      <div className="samples">
        {samples.map((s) => (
          <button key={s} type="button" className="btn small" onClick={() => setText(s)}>
            {s}
          </button>
        ))}
      </div>
    </form>
  );
}
