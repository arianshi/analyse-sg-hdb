import { CartesianGrid, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import {
  AXIS_TICK,
  GRID_STROKE,
  TOOLTIP_STYLE,
  colorFor,
  formatMetric,
  metricLabel,
  trendSummary,
  trendTable,
  trendToChartData,
} from "@/lib/charts";
import { compactSgd, count, monthLabel, titleCase } from "@/lib/format";
import type { GroupBy, Metric, Series } from "@/lib/types";
import { ChartCard, ChartSelect } from "./ChartCard";

const METRICS: readonly { value: Metric; label: string }[] = (["MEDIAN_PRICE", "MEDIAN_PSM", "COUNT"] as const).map((m) => ({
  value: m,
  label: metricLabel(m),
}));

const GROUPS: readonly { value: GroupBy; label: string }[] = [
  { value: "NONE", label: "None" },
  { value: "TOWN", label: "Town" },
  { value: "FLAT_TYPE", label: "Flat type" },
];

const GROUP_SUFFIX: Record<GroupBy, string> = { NONE: "", TOWN: ", by town", FLAT_TYPE: ", by flat type" };

type Props = {
  series: Series[];
  metric: Metric;
  groupBy: GroupBy;
  onMetricChange: (m: Metric) => void;
  onGroupByChange: (g: GroupBy) => void;
};

/** Monthly values over time, for one measure, optionally one line per town or flat type. */
export function TrendChart({ series, metric, groupBy, onMetricChange, onGroupByChange }: Props) {
  const data = trendToChartData(series);
  const tick = (v: number) => (metric === "COUNT" ? count(v) : compactSgd(v));

  return (
    <ChartCard
      title={`${metricLabel(metric)} over time${GROUP_SUFFIX[groupBy]}`}
      summary={trendSummary(series, metric)}
      table={trendTable(series, metric)}
      actions={
        <>
          <ChartSelect label="Measure" value={metric} options={METRICS} onChange={onMetricChange} />
          <ChartSelect label="Group by" value={groupBy} options={GROUPS} onChange={onGroupByChange} />
        </>
      }
    >
      <ResponsiveContainer width="100%" height={300}>
        <LineChart data={data.rows} margin={{ top: 8, right: 16, bottom: 0, left: 0 }}>
          <CartesianGrid stroke={GRID_STROKE} vertical={false} />
          <XAxis dataKey="month" tick={AXIS_TICK} tickFormatter={(m: string) => monthLabel(m)} minTickGap={24} />
          <YAxis tick={AXIS_TICK} tickFormatter={tick} width={72} />
          <Tooltip
            {...TOOLTIP_STYLE}
            labelFormatter={(m) => monthLabel(String(m))}
            formatter={(v) => formatMetric(metric, Number(v))}
          />
          {data.names.length > 1 && <Legend />}
          {data.names.map((name, i) => (
            <Line
              key={name}
              type="monotone"
              dataKey={name}
              name={titleCase(name)}
              stroke={colorFor(i)}
              dot={false}
              connectNulls={false}
              isAnimationActive={false}
            />
          ))}
        </LineChart>
      </ResponsiveContainer>
    </ChartCard>
  );
}
