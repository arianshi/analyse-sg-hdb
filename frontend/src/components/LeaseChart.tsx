import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { AXIS_TICK, GRID_STROKE, TOOLTIP_STYLE, leaseRange, leaseSummary, leaseTable } from "@/lib/charts";
import { compactSgd, sgd } from "@/lib/format";
import type { LeaseEffect } from "@/lib/types";
import { ChartCard } from "./ChartCard";

/** Median price per sqm for each band of years of lease left. */
export function LeaseChart({ lease }: { lease: LeaseEffect }) {
  const bars = lease.bins.map((b) => ({ band: `${leaseRange(b)} yrs`, psm: b.medianPsm }));

  return (
    <ChartCard
      title="Price per sqm by remaining lease"
      summary={leaseSummary(lease)}
      table={leaseTable(lease)}
      note="Each bar is the median price per sqm of the sales in that band of remaining lease."
    >
      <ResponsiveContainer width="100%" height={260}>
        <BarChart data={bars} margin={{ top: 8, right: 16, bottom: 0, left: 0 }}>
          <CartesianGrid stroke={GRID_STROKE} vertical={false} />
          <XAxis dataKey="band" tick={AXIS_TICK} />
          <YAxis tick={AXIS_TICK} width={64} tickFormatter={compactSgd} />
          <Tooltip {...TOOLTIP_STYLE} formatter={(v) => sgd(Number(v))} />
          <Bar dataKey="psm" name="Median price per sqm" fill="var(--c2)" isAnimationActive={false} />
        </BarChart>
      </ResponsiveContainer>
    </ChartCard>
  );
}
