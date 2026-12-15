import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { InsightCard } from "@/components/InsightCard";
import type { Fact } from "@/lib/types";

const FACT: Fact = {
  id: "yoy",
  kind: "GROWTH",
  statement: "Median resale price rose 1.9% from S$618,000 in 2023 to S$630,000 in 2024.",
  values: {},
  scope: { town: null, flatType: null },
  period: { from: "2023-01", to: "2024-12" },
  sources: ["data.gov.sg:d_8b84c4ee58e3cfc0ece0d773c8ca6abc"],
  caveats: ["Latest month (2026-12) is partial and excluded"],
  importance: 0.9,
};

describe("InsightCard", () => {
  it("insightCardShowsCaveat", () => {
    render(<InsightCard fact={FACT} />);
    expect(screen.getByRole("article", { name: FACT.statement })).toBeInTheDocument();
    expect(screen.getByText("Latest month (2026-12) is partial and excluded.")).toBeInTheDocument();
    expect(screen.getByText(/Period 2023-01 to 2024-12/)).toBeInTheDocument();
  });
});
