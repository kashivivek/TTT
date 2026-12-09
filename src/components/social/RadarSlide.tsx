import type { RadarPayload } from "@/lib/social/types";

// Rendered with next/og (Satori): inline styles, flex layout only.
const BG = "#141414";
const YELLOW = "#FFD200";
const W = 1080;
const H = 1350;
const poster = (p: string, size = "w780") => `https://image.tmdb.org/t/p/${size}${p}`;

const HEADING: Record<RadarPayload["format"], string> = {
  "out-this-week": "OUT THIS WEEK",
  "coming-next-week": "COMING NEXT WEEK",
  "just-dropped": "JUST DROPPED",
  "trending-now": "TRENDING NOW",
};

const when = (iso: string) =>
  new Date(`${iso}T00:00:00Z`).toLocaleDateString("en-US", { weekday: "long", month: "long", day: "numeric", timeZone: "UTC" });

function Logo({ siteUrl }: { siteUrl: string }) {
  return <img src={`${siteUrl}/logo.png`} width={84} height={84} style={{ position: "absolute", top: 40, right: 48, borderRadius: 20 }} />;
}

function Credit() {
  return (
    <div style={{ display: "flex", position: "absolute", bottom: 36, left: 0, width: W, justifyContent: "center", color: "#8a8a8a", fontSize: 24 }}>
      Posters and data: TMDB
    </div>
  );
}

export default function RadarSlide({ p, slide, siteUrl }: { p: RadarPayload; slide: number; siteUrl: string }) {
  const n = p.titles.length;
  const base = { width: W, height: H, display: "flex", flexDirection: "column", background: BG, color: "#fff", position: "relative" } as const;
  const region = p.region === "IN" ? "INDIA" : "US";

  if (slide <= 0) {
    const covers = p.titles.slice(0, 4);
    return (
      <div style={{ ...base, padding: 64 }}>
        <Logo siteUrl={siteUrl} />
        <div style={{ display: "flex", color: YELLOW, fontSize: 36, fontWeight: 700, letterSpacing: 4 }}>TTT  ·  {region}</div>
        <div style={{ display: "flex", fontSize: 112, fontWeight: 900, lineHeight: 1.0, marginTop: 28 }}>{HEADING[p.format]}</div>
        <div style={{ display: "flex", fontSize: 44, color: "#d4d4d4", marginTop: 20 }}>{p.format === "trending-now" ? `Top ${n} ${p.media === "tv" ? "shows" : "movies"} · ${p.rangeLabel}` : p.rangeLabel}</div>
        <div style={{ display: "flex", flexWrap: "wrap", width: 952, height: 800, marginTop: 36, gap: 20, justifyContent: "center", overflow: "hidden" }}>
          {covers.map((t) => (
            <img key={t.id} src={poster(t.poster, "w500")} width={466} height={390} style={{ borderRadius: 20, objectFit: "cover", objectPosition: "top" }} />
          ))}
        </div>
        <div style={{ display: "flex", marginTop: 28, color: YELLOW, fontSize: 38, fontWeight: 700 }}>Swipe to see all {n} →</div>
        <Credit />
      </div>
    );
  }

  if (slide <= n) {
    const t = p.titles[slide - 1];
    return (
      <div style={{ ...base, alignItems: "center", padding: 56 }}>
        <Logo siteUrl={siteUrl} />
        <div style={{ display: "flex", alignSelf: "flex-start", color: YELLOW, fontSize: 32, fontWeight: 700, letterSpacing: 3 }}>
          {p.format === "trending-now" ? `#${t.rank} TRENDING` : HEADING[p.format]}  ·  {slide}/{n}
        </div>
        <img src={poster(t.poster)} width={600} height={900} style={{ borderRadius: 24, marginTop: 28, objectFit: "cover" }} />
        <div style={{ display: "flex", fontSize: 56, fontWeight: 900, marginTop: 28, textAlign: "center", maxWidth: 960, justifyContent: "center" }}>{t.title}</div>
        <div style={{ display: "flex", fontSize: 34, color: "#d4d4d4", marginTop: 10 }}>
          {t.date ? `${t.service}  ·  ${when(t.date)}` : t.service === "Trending" ? "Trending this week" : `${t.service}  ·  Trending this week`}
        </div>
        <div style={{ display: "flex", marginTop: 22, background: YELLOW, color: "#111", fontSize: 32, fontWeight: 800, padding: "12px 30px", borderRadius: 999 }}>
          + Track it in TTT
        </div>
        <Credit />
      </div>
    );
  }

  return (
    <div style={{ ...base, alignItems: "center", justifyContent: "center", padding: 64 }}>
      <img src={`${siteUrl}/logo.png`} width={220} height={220} style={{ borderRadius: 48 }} />
      <div style={{ display: "flex", fontSize: 84, fontWeight: 900, marginTop: 48, textAlign: "center" }}>Never miss a release</div>
      <div style={{ display: "flex", fontSize: 42, color: "#d4d4d4", marginTop: 20, textAlign: "center" }}>Track shows and movies. Free.</div>
      <div style={{ display: "flex", marginTop: 56, background: YELLOW, color: "#111", fontSize: 44, fontWeight: 800, padding: "22px 48px", borderRadius: 999 }}>
        Download TTT · link in bio
      </div>
      <Credit />
    </div>
  );
}
