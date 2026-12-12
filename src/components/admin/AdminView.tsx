"use client";

import { useState, type ReactNode } from "react";
import Link from "next/link";
import { BarList, ColumnChart, LineChart, SegmentedBar, VIZ, compact, fmt, seqCell } from "@/components/admin/Charts";

export interface Stats {
  generated_at: string;
  today: string;
  range_days: number;
  tracking_since: string | null;
  totals: { users: number; new_today: number; new_7d: number; new_30d: number; new_range: number };
  active: { today: number; d7: number; d30: number };
  returning: { eligible: number; returned: number; never_returned: number; never_tracked: number };
  retention: Record<string, { eligible: number; retained: number }> | null;
  cohorts: { week: string; signups: number; w1: number; w2: number; w4: number }[];
  daily: { day: string; signups: number; active: number }[];
  pages: { path: string; views: number; users: number; anon_views: number }[];
  platforms: { platform: string; views: number; users: number }[];
  features: Record<string, number | Record<string, number>>;
  recent_users: { email: string; created_at: string; last_active: string | null; active_days: number; episodes: number; titles: number }[];
  top_users: { email: string; active_days: number; episodes: number }[];
}

export const RANGES = [7, 30, 90];

const PAGE_NAMES: Record<string, string> = {
  "/": "Home (landing)",
  "/dashboard/shows": "Shows tab",
  "/dashboard/movies": "Movies tab",
  "/dashboard/explore": "Explore tab",
  "/calendar": "Upcoming",
  "/profile": "Profile",
  "/show": "Show page",
  "/movie": "Movie page",
  "/welcome": "Onboarding (pick shows)",
  "/login": "Log in",
  "/signup": "Sign up",
  "/share": "Shared recap",
  "/admin": "Admin console",
  "/forgot-password": "Forgot password",
  "/update-password": "Update password",
  "/about": "About",
  "/privacy": "Privacy",
  "/terms": "Terms",
  "/contact": "Contact",
  "/account-deletion": "Account deletion",
};
const pageName = (p: string) => PAGE_NAMES[p] || (p.startsWith("/dashboard/") ? `${p.slice(11)} tab` : p);

const PLATFORM_NAMES: Record<string, string> = { web: "Web", android: "Android phone", tv: "Android TV", ios: "iOS" };
const PLATFORM_ORDER = ["web", "android", "tv", "ios"];

const FEATURE_ROWS: [string, string][] = [
  ["episodes_marked", "Episodes and movies marked watched"],
  ["users_marking", "People who marked something"],
  ["ratings", "Ratings"],
  ["comments", "Comments"],
  ["reactions", "Comment reactions"],
  ["emotions", "Emotion reactions"],
  ["favorites", "Favorites added"],
  ["badges", "Badges earned"],
  ["lists_created", "Custom lists created"],
  ["trivia_games", "Trivia Party games played"],
  ["trivia_players", "Trivia Party players (total)"],
  ["feedback", "Feedback messages"],
  ["deletions", "Accounts deleted"],
];

const pct = (part: number, whole: number) => (whole > 0 ? `${Math.round((part / whole) * 100)}%` : "–");
const dateLabel = (iso: string | null) =>
  iso ? new Date(iso.length === 10 ? `${iso}T00:00:00Z` : iso).toLocaleDateString("en-US", { month: "short", day: "numeric", year: "numeric", timeZone: "UTC" }) : "–";

function Card({ title, subtitle, children, action }: { title: string; subtitle?: string; children: ReactNode; action?: ReactNode }) {
  return (
    <section className="min-w-0 rounded-2xl bg-card-surface p-5">
      <div className="mb-4 flex items-start justify-between gap-3">
        <div>
          <h2 className="text-base font-bold text-text-primary">{title}</h2>
          {subtitle && <p className="mt-0.5 text-xs text-text-muted">{subtitle}</p>}
        </div>
        {action}
      </div>
      {children}
    </section>
  );
}

function Tile({ label, value, note, inset }: { label: string; value: string; note?: string; inset?: boolean }) {
  return (
    <div className={`rounded-2xl p-4 ${inset ? "bg-white/[0.04]" : "bg-card-surface"}`}>
      <div className="text-xs text-text-muted">{label}</div>
      <div className="mt-1 text-2xl font-semibold text-text-primary">{value}</div>
      {note && <div className="mt-0.5 text-xs text-text-muted">{note}</div>}
    </div>
  );
}

function TableToggle({ on, set }: { on: boolean; set: (v: boolean) => void }) {
  return (
    <button onClick={() => set(!on)} className="rounded-lg border border-white/10 px-2.5 py-1 text-xs text-text-muted hover:text-text-primary">
      {on ? "Chart" : "Table"}
    </button>
  );
}

export default function AdminView({
  stats,
  days,
  setDays,
  refreshing,
}: {
  stats: Stats;
  days: number;
  setDays: (d: number) => void;
  refreshing: boolean;
}) {
  const [dailyTable, setDailyTable] = useState(false);
  const s = stats;
  const ret = s.returning;
  const f = s.features;
  const num = (k: string) => (typeof f[k] === "number" ? (f[k] as number) : 0);
  const pushDevices = (f.push_devices || {}) as Record<string, number>;
  const stickiness = s.active.d30 > 0 ? Math.round((s.active.today / s.active.d30) * 100) : 0;
  const platforms = PLATFORM_ORDER.map((k, i) => {
    const p = s.platforms.find((x) => x.platform === k);
    return { label: PLATFORM_NAMES[k], value: p?.views ?? 0, color: VIZ.series[i], detail: p ? `${fmt(p.views)} views · ${fmt(p.users)} signed-in` : "" };
  });
  const weekReached = (week: string, offset: number) => Date.parse(`${week}T00:00:00Z`) + (offset + 7) * 86_400_000 <= Date.parse(`${s.today}T00:00:00Z`) + 86_400_000;

  return (
    <main className="min-h-screen overflow-x-hidden bg-bg-primary pb-16">
      <div className="mx-auto max-w-5xl space-y-5 px-4 pt-6">
        <header className="flex flex-wrap items-end justify-between gap-3">
          <div>
            <Link href="/profile" className="text-xs text-text-muted hover:text-text-primary">← Profile</Link>
            <h1 className="mt-1 text-2xl font-bold text-text-primary">Admin console</h1>
            <p className="text-xs text-text-muted">Updated {new Date(s.generated_at).toLocaleString()}</p>
          </div>
          {/* One filter row; it scopes everything below. */}
          <div className="flex gap-1 rounded-xl bg-card-surface p-1" role="group" aria-label="Date range">
            {RANGES.map((r) => (
              <button
                key={r}
                onClick={() => setDays(r)}
                className={`rounded-lg px-3 py-1.5 text-sm ${days === r ? "bg-accent-yellow font-semibold text-black" : "text-text-muted hover:text-text-primary"}`}
              >
                {r} days
              </button>
            ))}
          </div>
        </header>

        <div className={`space-y-5 transition-opacity ${refreshing ? "opacity-60" : ""}`}>
          {/* Hero + tiles */}
          <div className="grid gap-3 md:grid-cols-[1.3fr_2fr]">
            <div className="rounded-2xl bg-card-surface p-5">
              <div className="text-sm text-text-muted">Total accounts</div>
              <div className="mt-1 text-5xl font-semibold text-text-primary">{fmt(s.totals.users)}</div>
              <div className="mt-2 text-sm text-text-muted">
                +{fmt(s.totals.new_today)} today · +{fmt(s.totals.new_7d)} this week · +{fmt(s.totals.new_30d)} in 30 days
              </div>
            </div>
            <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
              <Tile label="Active today" value={compact(s.active.today)} />
              <Tile label="Active, 7 days" value={compact(s.active.d7)} />
              <Tile label="Active, 30 days" value={compact(s.active.d30)} />
              <Tile label="Daily / monthly" value={`${stickiness}%`} note="Share of monthly users who came today" />
            </div>
          </div>

          {/* Returning users */}
          <Card title="Do people come back?" subtitle="Users who signed up before today. 'Came back' = any activity on a later day than sign-up.">
            <div className="grid grid-cols-2 gap-3 md:grid-cols-4">
              <Tile inset label="Came back" value={pct(ret.returned, ret.eligible)} note={`${fmt(ret.returned)} of ${fmt(ret.eligible)}`} />
              <Tile inset label="Never came back" value={pct(ret.never_returned, ret.eligible)} note={`${fmt(ret.never_returned)} people, only on sign-up day`} />
              <Tile inset label="Never tracked anything" value={pct(ret.never_tracked, ret.eligible)} note={`${fmt(ret.never_tracked)} empty accounts`} />
              <Tile inset label="New in this range" value={fmt(s.totals.new_range)} note={`Last ${s.range_days} days`} />
            </div>
            <div className="mt-4 grid gap-3 sm:grid-cols-3">
              {(["d1", "d7", "d30"] as const).map((k) => {
                const r = s.retention?.[k];
                return (
                  <Tile
                    inset
                    key={k}
                    label={`Still active after ${k.slice(1)} day${k === "d1" ? "" : "s"}`}
                    value={r ? pct(r.retained, r.eligible) : "–"}
                    note={r ? `${fmt(r.retained)} of ${fmt(r.eligible)} eligible` : "Not enough history yet"}
                  />
                );
              })}
            </div>
          </Card>

          {/* Daily charts: two charts, one measure each (never a dual axis) */}
          <Card
            title="Daily activity"
            subtitle={`Last ${s.range_days} days, UTC`}
            action={<TableToggle on={dailyTable} set={setDailyTable} />}
          >
            {dailyTable ? (
              <div className="max-h-80 overflow-auto">
                <table className="w-full text-sm" style={{ fontVariantNumeric: "tabular-nums" }}>
                  <thead className="sticky top-0 bg-card-surface text-left text-xs text-text-muted">
                    <tr><th className="py-1.5">Day</th><th className="text-right">Active users</th><th className="text-right">Sign-ups</th></tr>
                  </thead>
                  <tbody>
                    {[...s.daily].reverse().map((d) => (
                      <tr key={d.day} className="border-t border-white/5 text-text-primary">
                        <td className="py-1.5">{dateLabel(d.day)}</td><td className="text-right">{fmt(d.active)}</td><td className="text-right">{fmt(d.signups)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ) : (
              <div className="grid gap-6 md:grid-cols-2">
                <div className="min-w-0">
                  <div className="mb-2 text-sm font-semibold text-text-primary">Active users</div>
                  <LineChart data={s.daily.map((d) => ({ day: d.day, value: d.active }))} color={VIZ.series[0]} label="Active users" />
                </div>
                <div className="min-w-0">
                  <div className="mb-2 text-sm font-semibold text-text-primary">Sign-ups</div>
                  <ColumnChart data={s.daily.map((d) => ({ day: d.day, value: d.signups }))} color={VIZ.series[1]} label="Sign-ups" />
                </div>
              </div>
            )}
          </Card>

          {/* Cohorts */}
          <Card title="Weekly cohorts" subtitle="Of the people who signed up in a week, the share active 1, 2 and 4 weeks later.">
            {s.cohorts.length === 0 ? (
              <p className="text-sm text-text-muted">No sign-ups in the last 8 weeks.</p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-sm" style={{ fontVariantNumeric: "tabular-nums" }}>
                  <thead className="text-left text-xs text-text-muted">
                    <tr>
                      <th className="py-1.5 font-normal">Sign-up week</th>
                      <th className="text-right font-normal">People</th>
                      <th className="text-center font-normal">Week 1</th>
                      <th className="text-center font-normal">Week 2</th>
                      <th className="text-center font-normal">Week 4</th>
                    </tr>
                  </thead>
                  <tbody>
                    {s.cohorts.map((c) => (
                      <tr key={c.week} className="text-text-primary">
                        <td className="py-1">{dateLabel(c.week)}</td>
                        <td className="pr-3 text-right">{fmt(c.signups)}</td>
                        {([["w1", 7], ["w2", 14], ["w4", 28]] as const).map(([k, off]) => {
                          const reached = weekReached(c.week, off);
                          const share = reached && c.signups > 0 ? c[k] / c.signups : null;
                          const { bg, fg } = seqCell(share);
                          return (
                            <td key={k} className="p-0.5">
                              <div
                                className="rounded py-1.5 text-center text-xs font-semibold"
                                style={{ background: bg, color: fg }}
                                title={reached ? `${fmt(c[k])} of ${fmt(c.signups)} active` : "Not reached yet"}
                              >
                                {share === null ? "–" : `${Math.round(share * 100)}%`}
                              </div>
                            </td>
                          );
                        })}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </Card>

          {/* Pages and platforms */}
          <div className="grid gap-5 md:grid-cols-[3fr_2fr]">
            <Card
              title="Most used screens"
              subtitle={
                s.tracking_since
                  ? `Screen views, last ${s.range_days} days. Recording since ${dateLabel(s.tracking_since)}.`
                  : "Screen views start recording from this release."
              }
            >
              {s.pages.length === 0 ? (
                <p className="text-sm text-text-muted">No screen views recorded yet.</p>
              ) : (
                <BarList
                  color={VIZ.series[0]}
                  rows={s.pages.slice(0, 12).map((p) => ({
                    key: p.path,
                    label: pageName(p.path),
                    value: p.views,
                    detail: `${fmt(p.users)} signed-in · ${fmt(p.anon_views)} signed-out views`,
                  }))}
                />
              )}
            </Card>
            <Card title="Platforms" subtitle={`Screen views, last ${s.range_days} days`}>
              <SegmentedBar parts={platforms} />
              <div className="mt-5 space-y-1.5 text-sm">
                <div className="flex justify-between text-text-muted"><span>Push devices</span><span className="text-text-primary">{Object.entries(pushDevices).map(([k, v]) => `${PLATFORM_NAMES[k] || k} ${fmt(v)}`).join(" · ") || "–"}</span></div>
                <div className="flex justify-between text-text-muted"><span>Email alerts on</span><span className="text-text-primary">{fmt(num("email_alerts_on"))}</span></div>
                <div className="flex justify-between text-text-muted"><span>Push alerts on</span><span className="text-text-primary">{fmt(num("push_alerts_on"))}</span></div>
              </div>
            </Card>
          </div>

          {/* Features */}
          <Card title="What people do" subtitle={`Last ${s.range_days} days`}>
            <div className="grid gap-x-8 sm:grid-cols-2">
              {FEATURE_ROWS.map(([k, label]) => (
                <div key={k} className="flex justify-between border-b border-white/5 py-2 text-sm">
                  <span className="text-text-muted">{label}</span>
                  <span className="font-semibold text-text-primary" style={{ fontVariantNumeric: "tabular-nums" }}>{fmt(num(k))}</span>
                </div>
              ))}
              <div className="flex justify-between border-b border-white/5 py-2 text-sm">
                <span className="text-text-muted">Titles tracked (all time)</span>
                <span className="font-semibold text-text-primary">{fmt(num("titles_tracked"))} by {fmt(num("users_tracking"))} people</span>
              </div>
            </div>
          </Card>

          {/* People */}
          <Card title="Newest accounts" subtitle="Last 25 sign-ups">
            <div className="overflow-x-auto">
              <table className="w-full text-sm" style={{ fontVariantNumeric: "tabular-nums" }}>
                <thead className="text-left text-xs text-text-muted">
                  <tr>
                    <th className="py-1.5 font-normal">Email</th>
                    <th className="font-normal">Joined</th>
                    <th className="font-normal">Last active</th>
                    <th className="text-right font-normal">Active days</th>
                    <th className="text-right font-normal">Watched</th>
                    <th className="text-right font-normal">Titles</th>
                  </tr>
                </thead>
                <tbody>
                  {s.recent_users.map((u) => {
                    const joined = u.created_at.slice(0, 10);
                    const returned = !!u.last_active && u.last_active > joined;
                    return (
                      <tr key={u.email + u.created_at} className="border-t border-white/5 text-text-primary">
                        <td className="max-w-[220px] truncate py-1.5 pr-3">{u.email}</td>
                        <td className="whitespace-nowrap pr-3">{dateLabel(u.created_at)}</td>
                        <td className="whitespace-nowrap pr-3">
                          {dateLabel(u.last_active)}
                          {!returned && joined < s.today && <span className="ml-2 text-xs text-text-muted">· never came back</span>}
                        </td>
                        <td className="text-right">{fmt(u.active_days)}</td>
                        <td className="text-right">{fmt(u.episodes)}</td>
                        <td className="text-right">{fmt(u.titles)}</td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </Card>

          <Card title="Most active people" subtitle={`By active days, last ${s.range_days} days`}>
            {s.top_users.length === 0 ? (
              <p className="text-sm text-text-muted">No activity in this range.</p>
            ) : (
              <table className="w-full text-sm" style={{ fontVariantNumeric: "tabular-nums" }}>
                <thead className="text-left text-xs text-text-muted">
                  <tr><th className="py-1.5 font-normal">Email</th><th className="text-right font-normal">Active days</th><th className="text-right font-normal">Watched</th></tr>
                </thead>
                <tbody>
                  {s.top_users.map((u) => (
                    <tr key={u.email} className="border-t border-white/5 text-text-primary">
                      <td className="max-w-[260px] truncate py-1.5">{u.email}</td>
                      <td className="text-right">{fmt(u.active_days)}</td>
                      <td className="text-right">{fmt(u.episodes)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </Card>

          <p className="text-xs text-text-muted">
            Activity counts screen views (recorded from this release on), sign-ins, and anything marked watched, rated, commented,
            favorited or reacted to. Imported history only counts on or after the sign-up day.
          </p>
        </div>
      </div>
    </main>
  );
}
