import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { AXIS_TICK, GRID_STROKE, TOOLTIP_STYLE, storeySummary, storeyTable } from "@/lib/charts";
import { compactSgd, sgd, storeyLabel } from "@/lib/format";
import type { StoreyStat } from "@/lib/types";
import { ChartCard } from "./ChartCard";

/** Median price per sqm for each storey range, from low to high. */
export function StoreyChart({ storey }: { storey: StoreyStat[] }) {
  const bars = [...storey]
    .sort((a, b) => a.storeyMid - b.storeyMid)
    .map((s) => ({ range: storeyLabel(s.storeyRange), psm: s.medianPsm }));

  return (
    <ChartCard title="Price per sqm by storey" summary={storeySummary(storey)} table={storeyTable(storey)}>
      <ResponsiveContainer width="100%" height={260}>
        <BarChart data={bars} margin={{ top: 8, right: 16, bottom: 0, left: 0 }}>
          <CartesianGrid stroke={GRID_STROKE} vertical={false} />
          <XAxis dataKey="range" tick={AXIS_TICK} />
          <YAxis tick={AXIS_TICK} width={64} tickFormatter={compactSgd} />
          <Tooltip {...TOOLTIP_STYLE} formatter={(v) => sgd(Number(v))} />
          <Bar dataKey="psm" name="Median price per sqm" fill="var(--c3)" isAnimationActive={false} />
        </BarChart>
      </ResponsiveContainer>
    </ChartCard>
  );
}
