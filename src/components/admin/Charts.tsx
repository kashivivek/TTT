"use client";

import { useEffect, useRef, useState, type ReactNode } from "react";

// Chart tokens for the dark app surface (#1F1F1F cards). Categorical order validated with the dataviz
// validator against #1F1F1F: blue, orange, aqua, yellow (all checks pass).
export const VIZ = {
  surface: "#1F1F1F",
  ink: "#EFEFEF",
  muted: "#9C9C9C",
  grid: "#303030",
  axis: "#474747",
  series: ["#338ced", "#e76624", "#00a888", "#d28e05"],
  // Sequential blue for the dark surface: dark = low, light = high (low values recede into the surface).
  seq: ["#0e3d7e", "#1757ac", "#2370cd", "#338ced", "#6aabf1"],
};

export const fmt = (n: number) => new Intl.NumberFormat("en-US").format(n);
export const compact = (n: number) =>
  n >= 10_000 ? new Intl.NumberFormat("en-US", { notation: "compact", maximumFractionDigits: 1 }).format(n) : fmt(n);
const shortDay = (iso: string) =>
  new Date(`${iso}T00:00:00Z`).toLocaleDateString("en-US", { month: "short", day: "numeric", timeZone: "UTC" });

function niceMax(v: number) {
  if (v <= 4) return 4;
  const pow = 10 ** Math.floor(Math.log10(v));
  const step = [1, 2, 2.5, 5, 10].map((m) => m * pow).find((s) => v / s <= 4) ?? 10 * pow;
  return Math.ceil(v / step) * step;
}

function Tooltip({ x, y, children }: { x: number; y: number; children: ReactNode }) {
  return (
    <div
      className="pointer-events-none absolute z-10 rounded-lg border border-white/10 bg-[#0b0b0b] px-3 py-2 text-xs shadow-lg"
      style={{ left: x, top: y, transform: "translate(-50%, calc(-100% - 10px))", whiteSpace: "nowrap" }}
    >
      {children}
    </div>
  );
}

export interface Point {
  day: string;
  value: number;
}

const H = 180; // total SVG height, including the x-axis band
const PAD = { l: 36, r: 12, t: 12, b: 26 };

/** Real pixel width of the chart box, so the SVG draws 1:1 and text keeps its size. */
function useWidth() {
  const ref = useRef<HTMLDivElement>(null);
  const [w, setW] = useState(0); // 0 until measured: never force the layout wider than its box
  useEffect(() => {
    const el = ref.current;
    if (!el) return;
    const ro = new ResizeObserver(([e]) => setW(Math.round(e.contentRect.width)));
    ro.observe(el);
    return () => ro.disconnect();
  }, []);
  return [ref, w] as const;
}

function Axes({ max, n, days, W }: { max: number; n: number; days: string[]; W: number }) {
  const ticks = [0, max / 2, max];
  const plotH = H - PAD.t - PAD.b;
  const xAt = (i: number) => PAD.l + (n <= 1 ? 0 : (i / (n - 1)) * (W - PAD.l - PAD.r));
  const labelIdx = n <= 1 ? [0] : [0, Math.floor((n - 1) / 2), n - 1];
  return (
    <g fontSize="11" fill={VIZ.muted} style={{ fontVariantNumeric: "tabular-nums" }}>
      {ticks.map((t) => {
        const y = PAD.t + plotH - (t / max) * plotH;
        return (
          <g key={t}>
            <line x1={PAD.l} x2={W - PAD.r} y1={y} y2={y} stroke={t === 0 ? VIZ.axis : VIZ.grid} strokeWidth={1} />
            <text x={PAD.l - 6} y={y + 4} textAnchor="end">{compact(Math.round(t))}</text>
          </g>
        );
      })}
      {labelIdx.map((i) => (
        <text key={i} x={xAt(i)} y={H - 6} textAnchor={i === 0 ? "start" : i === n - 1 ? "end" : "middle"}>
          {days[i] ? shortDay(days[i]) : ""}
        </text>
      ))}
    </g>
  );
}

/** Single-series line with a 10% area wash and a crosshair tooltip that snaps to the nearest day. */
export function LineChart({ data, color, label }: { data: Point[]; color: string; label: string }) {
  const [box, W] = useWidth();
  const ref = useRef<SVGSVGElement>(null);
  const [hover, setHover] = useState<number | null>(null);
  const n = data.length;
  const max = niceMax(Math.max(0, ...data.map((d) => d.value)));
  const plotH = H - PAD.t - PAD.b;
  const xAt = (i: number) => PAD.l + (n <= 1 ? 0 : (i / (n - 1)) * (W - PAD.l - PAD.r));
  const yAt = (v: number) => PAD.t + plotH - (v / max) * plotH;
  const line = data.map((d, i) => `${i ? "L" : "M"}${xAt(i)},${yAt(d.value)}`).join(" ");
  const area = n ? `${line} L${xAt(n - 1)},${yAt(0)} L${xAt(0)},${yAt(0)} Z` : "";

  const onMove = (e: React.PointerEvent) => {
    const rect = ref.current?.getBoundingClientRect();
    if (!rect || n === 0) return;
    const x = e.clientX - rect.left;
    const i = Math.round(((x - PAD.l) / (W - PAD.l - PAD.r)) * (n - 1));
    setHover(Math.max(0, Math.min(n - 1, i)));
  };
  const h = hover !== null ? data[hover] : null;

  return (
    <div className="relative w-full min-w-0" ref={box} style={{ minHeight: H }}>
      {W > 0 && (
      <svg
        ref={ref}
        width={W}
        height={H}
        viewBox={`0 0 ${W} ${H}`}
        className="block touch-none"
        role="img"
        aria-label={`${label}, daily`}
        onPointerMove={onMove}
        onPointerLeave={() => setHover(null)}
      >
        <Axes max={max} n={n} days={data.map((d) => d.day)} W={W} />
        <path d={area} fill={color} opacity={0.1} />
        <path d={line} fill="none" stroke={color} strokeWidth={2} strokeLinejoin="round" strokeLinecap="round" />
        {n > 0 && (
          <circle cx={xAt(n - 1)} cy={yAt(data[n - 1].value)} r={4} fill={color} stroke={VIZ.surface} strokeWidth={2} />
        )}
        {h && hover !== null && (
          <g>
            <line x1={xAt(hover)} x2={xAt(hover)} y1={PAD.t} y2={H - PAD.b} stroke={VIZ.muted} strokeWidth={1} />
            <circle cx={xAt(hover)} cy={yAt(h.value)} r={4} fill={color} stroke={VIZ.surface} strokeWidth={2} />
          </g>
        )}
      </svg>
      )}
      {h && hover !== null && (
        <Tooltip x={xAt(hover)} y={yAt(h.value)}>
          <div className="text-sm font-semibold text-white">{fmt(h.value)}</div>
          <div className="flex items-center gap-1.5 text-[#9C9C9C]">
            <span className="inline-block h-0.5 w-3" style={{ background: color }} />
            {label} · {shortDay(h.day)}
          </div>
        </Tooltip>
      )}
    </div>
  );
}

/** Single-series columns (<= 24px, rounded data end, square at the baseline) with a per-column tooltip. */
export function ColumnChart({ data, color, label }: { data: Point[]; color: string; label: string }) {
  const [box, W] = useWidth();
  const [hover, setHover] = useState<number | null>(null);
  const n = data.length;
  const max = niceMax(Math.max(0, ...data.map((d) => d.value)));
  const plotH = H - PAD.t - PAD.b;
  const slot = (W - PAD.l - PAD.r) / Math.max(1, n);
  const bw = Math.min(24, Math.max(2, slot - 2));
  const xAt = (i: number) => PAD.l + i * slot + slot / 2;
  const yAt = (v: number) => PAD.t + plotH - (v / max) * plotH;
  const base = yAt(0);
  const r = Math.min(4, bw / 2);
  const h = hover !== null ? data[hover] : null;

  return (
    <div className="relative w-full min-w-0" ref={box} style={{ minHeight: H }}>
      {W > 0 && (
      <svg width={W} height={H} viewBox={`0 0 ${W} ${H}`} className="block" role="img" aria-label={`${label}, daily`} onPointerLeave={() => setHover(null)}>
        <g fontSize="11" fill={VIZ.muted} style={{ fontVariantNumeric: "tabular-nums" }}>
          {[0, max / 2, max].map((t) => (
            <g key={t}>
              <line x1={PAD.l} x2={W - PAD.r} y1={yAt(t)} y2={yAt(t)} stroke={t === 0 ? VIZ.axis : VIZ.grid} strokeWidth={1} />
              <text x={PAD.l - 6} y={yAt(t) + 4} textAnchor="end">{compact(Math.round(t))}</text>
            </g>
          ))}
          {(n <= 1 ? [0] : [0, Math.floor((n - 1) / 2), n - 1]).map((i) => (
            <text key={i} x={xAt(i)} y={H - 6} textAnchor="middle">{data[i] ? shortDay(data[i].day) : ""}</text>
          ))}
        </g>
        {data.map((d, i) => {
          const top = yAt(d.value);
          const x0 = xAt(i) - bw / 2;
          const hgt = base - top;
          const path =
            hgt <= 0
              ? ""
              : hgt < r
                ? `M${x0},${base} V${top} H${x0 + bw} V${base} Z`
                : `M${x0},${base} V${top + r} Q${x0},${top} ${x0 + r},${top} H${x0 + bw - r} Q${x0 + bw},${top} ${x0 + bw},${top + r} V${base} Z`;
          return (
            <g key={d.day}>
              {path && <path d={path} fill={color} opacity={hover === null || hover === i ? 1 : 0.55} />}
              <rect
                x={PAD.l + i * slot}
                y={PAD.t}
                width={slot}
                height={plotH}
                fill="transparent"
                tabIndex={0}
                aria-label={`${shortDay(d.day)}: ${d.value} ${label.toLowerCase()}`}
                onPointerEnter={() => setHover(i)}
                onFocus={() => setHover(i)}
                onBlur={() => setHover(null)}
              />
            </g>
          );
        })}
      </svg>
      )}
      {h && hover !== null && (
        <Tooltip x={xAt(hover)} y={yAt(h.value)}>
          <div className="text-sm font-semibold text-white">{fmt(h.value)}</div>
          <div className="flex items-center gap-1.5 text-[#9C9C9C]">
            <span className="inline-block h-2 w-2 rounded-sm" style={{ background: color }} />
            {label} · {shortDay(h.day)}
          </div>
        </Tooltip>
      )}
    </div>
  );
}

/** Horizontal bars, one series: label row, bar, value at the tip; tooltip carries the extra numbers. */
export function BarList({
  rows,
  color,
}: {
  rows: { key: string; label: string; value: number; detail: string }[];
  color: string;
}) {
  const [hover, setHover] = useState<string | null>(null);
  const max = Math.max(1, ...rows.map((r) => r.value));
  return (
    <ul className="space-y-2.5">
      {rows.map((r) => (
        <li
          key={r.key}
          className="relative"
          tabIndex={0}
          onPointerEnter={() => setHover(r.key)}
          onPointerLeave={() => setHover(null)}
          onFocus={() => setHover(r.key)}
          onBlur={() => setHover(null)}
        >
          <div className="mb-1 flex flex-wrap justify-between gap-x-3 text-xs">
            <span className="text-text-primary">{r.label}</span>
            <span className="text-text-muted">{r.detail}</span>
          </div>
          <div className="flex items-center gap-2">
            <div className="h-3 flex-1">
              <div
                className="h-3 rounded-r"
                style={{ width: `${Math.max(1, (r.value / max) * 100)}%`, background: color, opacity: hover && hover !== r.key ? 0.55 : 1 }}
              />
            </div>
            <span className="w-14 text-right text-xs font-semibold text-text-primary" style={{ fontVariantNumeric: "tabular-nums" }}>
              {compact(r.value)}
            </span>
          </div>
        </li>
      ))}
    </ul>
  );
}

/** Tall segmented bar: one whole split into parts, with a legend in block order. */
export function SegmentedBar({ parts }: { parts: { label: string; value: number; color: string; detail: string }[] }) {
  const [hover, setHover] = useState<string | null>(null);
  const total = parts.reduce((s, p) => s + p.value, 0);
  if (total === 0) return <p className="text-sm text-text-muted">No data yet.</p>;
  return (
    <div>
      <div className="flex h-7 gap-[2px]" role="img" aria-label={parts.map((p) => `${p.label} ${Math.round((p.value / total) * 100)}%`).join(", ")}>
        {parts.filter((p) => p.value > 0).map((p) => {
          const share = p.value / total;
          return (
            <div
              key={p.label}
              className="relative flex items-center overflow-visible rounded px-2 text-xs font-semibold text-white"
              style={{ width: `${share * 100}%`, background: p.color, opacity: hover && hover !== p.label ? 0.55 : 1 }}
              onPointerEnter={() => setHover(p.label)}
              onPointerLeave={() => setHover(null)}
              title={`${p.label}: ${p.detail}`}
            >
              {share >= 0.12 ? `${Math.round(share * 100)}%` : ""}
            </div>
          );
        })}
      </div>
      <ul className="mt-3 flex flex-wrap gap-x-5 gap-y-1 text-xs text-text-muted">
        {parts.filter((p) => p.value > 0).map((p) => (
          <li key={p.label} className="flex items-center gap-1.5">
            <span className="inline-block h-2.5 w-2.5 rounded-sm" style={{ background: p.color }} />
            <span className="text-text-primary">{p.label}</span> {p.detail}
          </li>
        ))}
      </ul>
    </div>
  );
}

/** Sequential cell color for a 0..1 share; null = not reached yet. */
export function seqCell(share: number | null): { bg: string; fg: string } {
  if (share === null) return { bg: "transparent", fg: VIZ.muted };
  if (share <= 0) return { bg: "#262626", fg: VIZ.muted };
  const i = share < 0.1 ? 0 : share < 0.25 ? 1 : share < 0.4 ? 2 : share < 0.6 ? 3 : 4;
  return { bg: VIZ.seq[i], fg: i === 4 ? "#0b0b0b" : "#ffffff" };
}
