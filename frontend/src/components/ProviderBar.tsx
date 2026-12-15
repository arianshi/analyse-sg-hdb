import type { AskResult } from "@/lib/types";

/** Who wrote the answer, and what it cost in tokens. */
export function ProviderBar({ result }: { result: AskResult }) {
  const model = result.model ? ` (${result.model})` : "";
  const tokens =
    result.inputTokens != null || result.outputTokens != null
      ? ` · ${result.inputTokens ?? 0} tokens in, ${result.outputTokens ?? 0} out`
      : "";
  return (
    <p className="muted small provider">
      Written by {result.provider}
      {model}
      {tokens}
    </p>
  );
}
