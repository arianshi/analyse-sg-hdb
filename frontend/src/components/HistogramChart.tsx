import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { AXIS_TICK, GRID_STROKE, TOOLTIP_STYLE, histogramSummary, histogramTable } from "@/lib/charts";
import { compactSgd, count } from "@/lib/format";
import type { Histogram } from "@/lib/types";
import { ChartCard } from "./ChartCard";

/** How many sales fall in each band of price. */
export function HistogramChart({ histogram }: { histogram: Histogram }) {
  const bars = histogram.bins.map((b) => ({ band: compactSgd(b.lo), count: b.count }));

  return (
    <ChartCard title="Price distribution" summary={histogramSummary(histogram)} table={histogramTable(histogram)}>
      <ResponsiveContainer width="100%" height={260}>
        <BarChart data={bars} margin={{ top: 8, right: 16, bottom: 0, left: 0 }}>
          <CartesianGrid stroke={GRID_STROKE} vertical={false} />
          <XAxis dataKey="band" tick={AXIS_TICK} />
          <YAxis tick={AXIS_TICK} width={56} tickFormatter={(v: number) => count(v)} />
          <Tooltip {...TOOLTIP_STYLE} formatter={(v) => `${count(Number(v))} sales`} />
          <Bar dataKey="count" name="Sales" fill="var(--c1)" isAnimationActive={false} />
        </BarChart>
      </ResponsiveContainer>
    </ChartCard>
  );
}
