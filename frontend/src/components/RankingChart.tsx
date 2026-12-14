import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { AXIS_TICK, GRID_STROKE, TOOLTIP_STYLE, formatMetric, metricLabel, rankingSummary, rankingTable } from "@/lib/charts";
import { compactSgd, titleCase } from "@/lib/format";
import type { RankMetric, Ranking } from "@/lib/types";
import { ChartCard, ChartSelect } from "./ChartCard";

const MEASURES: readonly { value: RankMetric; label: string }[] = [
  { value: "MEDIAN_PRICE", label: metricLabel("MEDIAN_PRICE") },
  { value: "MEDIAN_PSM", label: metricLabel("MEDIAN_PSM") },
];

type Props = {
  ranking: Ranking;
  metric: RankMetric;
  onMetricChange: (m: RankMetric) => void;
};

/** Towns from highest to lowest on one measure. Towns with too few sales are left out, and the note says so. */
export function RankingChart({ ranking, metric, onMetricChange }: Props) {
  const towns = [...ranking.towns].sort((a, b) => a.rank - b.rank).map((t) => ({ name: titleCase(t.town), value: t.value }));
  const axis = (v: number) => compactSgd(v);

  return (
    <ChartCard
      title={`${metricLabel(metric)} by town`}
      summary={rankingSummary(ranking, metric)}
      table={rankingTable(ranking, metric)}
      note={`Towns with fewer than ${ranking.minSample} sales are not ranked.`}
      actions={<ChartSelect label="Ranking measure" value={metric} options={MEASURES} onChange={onMetricChange} />}
    >
      <ResponsiveContainer width="100%" height={Math.max(220, towns.length * 28 + 40)}>
        <BarChart data={towns} layout="vertical" margin={{ top: 4, right: 16, bottom: 0, left: 8 }}>
          <CartesianGrid stroke={GRID_STROKE} horizontal={false} />
          <XAxis type="number" tick={AXIS_TICK} tickFormatter={axis} />
          <YAxis type="category" dataKey="name" tick={AXIS_TICK} width={150} />
          <Tooltip {...TOOLTIP_STYLE} formatter={(v) => formatMetric(metric, Number(v))} />
          <Bar dataKey="value" name={metricLabel(metric)} fill="var(--c1)" isAnimationActive={false} />
        </BarChart>
      </ResponsiveContainer>
    </ChartCard>
  );
}
