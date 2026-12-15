"use client";

import { useEffect, useState, type Dispatch, type SetStateAction } from "react";
import { askEventsUrl, getAskRun } from "@/lib/api";
import type { AskEvent, AskResult } from "@/lib/types";

/** How often a stream that dropped is checked by asking for the run again. */
export const POLL_MS = 2000;

type Run = { id: string | null; events: AskEvent[]; result: AskResult | null; error: string | null };

const NOTHING: Run = { id: null, events: [], result: null, error: null };

/** Changes the state of run {@code id}. A run that is no longer the current one starts from nothing. */
function patch(set: Dispatch<SetStateAction<Run>>, id: string, change: (r: Run) => Run) {
  set((prev) => change(prev.id === id ? prev : { ...NOTHING, id }));
}

/**
 * The stages of an Ask run as they happen. Stage events accumulate; the result closes the stream. If the connection
 * drops first, the run is asked for again every two seconds until it has finished.
 */
export function useAskStream(id: string | null) {
  const [run, setRun] = useState<Run>(NOTHING);

  useEffect(() => {
    if (!id) return;
    let source: EventSource | null = new EventSource(askEventsUrl(id));
    let timer: ReturnType<typeof setInterval> | null = null;
    let finished = false;

    const stop = () => {
      finished = true;
      source?.close();
      source = null;
      if (timer !== null) clearInterval(timer);
      timer = null;
    };

    source.addEventListener("stage", (e) => {
      const event = JSON.parse((e as MessageEvent).data) as AskEvent;
      patch(setRun, id, (r) => ({ ...r, events: [...r.events, event] }));
    });
    source.addEventListener("result", (e) => {
      const result = JSON.parse((e as MessageEvent).data) as AskResult;
      patch(setRun, id, (r) => ({ ...r, result }));
      stop();
    });
    source.onerror = () => {
      if (finished) return;
      source?.close();
      source = null;
      patch(setRun, id, (r) => ({ ...r, error: "Connection lost" }));
      timer = setInterval(async () => {
        try {
          const run = await getAskRun(id);
          if (run.result) {
            const result = run.result;
            patch(setRun, id, (r) => ({ ...r, result }));
            stop();
          }
        } catch {
          // still unreachable: try again on the next tick
        }
      }, POLL_MS);
    };

    return () => stop();
  }, [id]);

  const current = id !== null && run.id === id ? run : NOTHING;
  return { events: current.events, result: current.result, error: current.error, done: current.result !== null };
}
