import { act, render, renderHook, screen, waitFor, within } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { afterEach, describe, expect, it, vi } from "vitest";
import { AskForm } from "@/components/AskForm";
import { CannotAnswer } from "@/components/CannotAnswer";
import { ReportView } from "@/components/ReportView";
import { POLL_MS, useAskStream } from "@/hooks/useAskStream";
import type { AskEvent, AskResult, AskRun, Fact } from "@/lib/types";
import { mockApi } from "./fixtures";

/** A stand-in for the browser's EventSource: the test decides what arrives and when the connection drops. */
class FakeEventSource {
  static last: FakeEventSource | null = null;
  url: string;
  onerror: (() => void) | null = null;
  closed = false;
  private listeners = new Map<string, ((e: MessageEvent) => void)[]>();
  constructor(url: string) {
    this.url = url;
    FakeEventSource.last = this;
  }
  addEventListener(type: string, fn: (e: MessageEvent) => void) {
    this.listeners.set(type, [...(this.listeners.get(type) ?? []), fn]);
  }
  emit(type: string, data: unknown) {
    for (const fn of this.listeners.get(type) ?? []) fn({ data: JSON.stringify(data) } as MessageEvent);
  }
  close() {
    this.closed = true;
  }
}

const EVENT = (seq: number, stage: AskEvent["stage"]): AskEvent => ({
  seq,
  stage,
  message: `${stage} done`,
  data: {},
  at: "2026-12-14T00:00:00Z",
});

const FACT: Fact = {
  id: "F1",
  kind: "GROWTH",
  statement: "Median resale price rose 1.9% from S$618,000 in 2023 to S$630,000 in 2024.",
  values: {},
  scope: { town: null, flatType: null },
  period: { from: "2023-01", to: "2024-12" },
  sources: ["data.gov.sg:d_8b84c4ee58e3cfc0ece0d773c8ca6abc"],
  caveats: ["Latest month (2026-12) is partial and excluded"],
  importance: 0.9,
};

const RESULT: AskResult = {
  status: "COMPLETED",
  question: "Which towns rose most?",
  intent: null,
  facts: [FACT],
  report: { claims: [{ text: FACT.statement, factIds: ["F1"] }], source: "offline-template" },
  verification: { passed: true, issues: [] },
  charts: [],
  data: { mode: "SNAPSHOT", degraded: false, retrievedAt: "2026-12-13T16:03:37Z", rowsIn: 246901, rowsOut: 246582 },
  provider: "offline",
  model: null,
  inputTokens: null,
  outputTokens: null,
  warnings: [],
  reason: null,
};

afterEach(() => {
  vi.unstubAllGlobals();
  FakeEventSource.last = null;
});

describe("useAskStream", () => {
  it("streamCollectsStagesAndResult", () => {
    vi.stubGlobal("EventSource", FakeEventSource);
    const { result } = renderHook(() => useAskStream("run-1"));
    const source = FakeEventSource.last!;
    expect(source.url).toBe("http://localhost:8080/api/ask/run-1/events");

    act(() => {
      source.emit("stage", EVENT(1, "understand"));
      source.emit("stage", EVENT(2, "plan"));
      source.emit("result", RESULT);
    });

    expect(result.current.events).toHaveLength(2);
    expect(result.current.done).toBe(true);
    expect(result.current.result?.status).toBe("COMPLETED");
    expect(source.closed).toBe(true);
  });

  it("streamFallsBackToPolling", async () => {
    vi.stubGlobal("EventSource", FakeEventSource);
    mockApi({
      "/api/ask/run-2": { id: "run-2", question: "q", status: "COMPLETED", result: RESULT, events: [] } satisfies AskRun,
    });
    const { result } = renderHook(() => useAskStream("run-2"));

    act(() => FakeEventSource.last!.onerror?.());
    expect(result.current.error).toBe("Connection lost");

    await waitFor(() => expect(result.current.done).toBe(true), { timeout: POLL_MS + 1500 });
    expect(result.current.result?.status).toBe("COMPLETED");
  });
});

describe("answer views", () => {
  it("reportShowsClaimsWithCitations", () => {
    render(<ReportView result={RESULT} />);
    expect(screen.getAllByText(/Median resale price rose 1.9%/)).toHaveLength(2); // the claim and the fact list
    const cite = screen.getByRole("link", { name: "F1" });
    expect(cite).toHaveAttribute("href", "#fact-F1");
    expect(screen.getByRole("heading", { level: 3, name: "Facts" })).toBeInTheDocument();
    expect(screen.getByText("Every number matches its facts")).toBeInTheDocument();
  });

  it("cannotAnswerShowsReason", () => {
    render(<CannotAnswer reason="The data has no place called Sentosa, so I cannot answer about it." />);
    expect(screen.getByRole("status")).toHaveTextContent("Sentosa");
    expect(screen.queryByRole("link")).not.toBeInTheDocument();
  });

  it("a failed verification is shown as an alert", () => {
    render(
      <ReportView
        result={{ ...RESULT, verification: { passed: false, issues: [{ claim: 0, type: "NUMBER_MISMATCH", detail: "x" }] } }}
      />,
    );
    expect(screen.getByRole("alert")).toHaveTextContent("Verification failed: 1 problem(s)");
  });
});

describe("AskForm", () => {
  it("samplesFillQuestion", async () => {
    const onSubmit = vi.fn();
    render(<AskForm samples={["Punggol prices over time"]} busy={false} onSubmit={onSubmit} />);
    await userEvent.click(screen.getByRole("button", { name: "Punggol prices over time" }));
    expect(screen.getByRole("textbox")).toHaveValue("Punggol prices over time");
    await userEvent.click(screen.getByRole("button", { name: "Ask" }));
    expect(onSubmit).toHaveBeenCalledWith("Punggol prices over time");
  });

  it("will not submit a question shorter than three characters", () => {
    render(<AskForm samples={[]} busy={false} onSubmit={vi.fn()} />);
    expect(within(screen.getByRole("form", { name: "Ask a question" })).getByRole("button", { name: "Ask" })).toBeDisabled();
  });
});
