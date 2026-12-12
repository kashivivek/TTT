"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import Link from "next/link";
import QRCode from "qrcode";
import type { RealtimeChannel } from "@supabase/supabase-js";
import { useAuth } from "@/components/AuthProvider";
import PlusBadge from "@/components/plus/PlusBadge";
import Options from "@/components/trivia/Options";
import { apiUrl } from "@/lib/app-routes";
import { authFetch } from "@/lib/auth-fetch";
import { getSupabase } from "@/lib/supabase";
import { isNativeApp, appPlatform } from "@/lib/native";
import { isTvMode } from "@/lib/tv";
import { SITE_URL } from "@/lib/site";
import { joinRoom, newCode, colorFor } from "@/lib/trivia/room";
import { CUSTOM_EXAMPLES, MAX_PROMPT, PACKS, QUESTION_MS, points, type AnswerMsg, type HostState, type PackId, type Question, type Standing } from "@/lib/trivia/types";

const REVEAL_MS = 8000;

type Player = { name: string; color: string };

// Host screen (TV, laptop or tablet). Runs the game: questions, timer, scoring. Phones join at /play.
export default function PartyHost() {
  const { user } = useAuth();
  const [stage, setStage] = useState<"setup" | "loading" | "game">("setup");
  const [pack, setPack] = useState<PackId>("trending");
  const [count, setCount] = useState(10);
  const [idea, setIdea] = useState("");
  const [quizTitle, setQuizTitleState] = useState("");
  const titleRef = useRef("");
  const setQuizTitle = (t: string) => {
    titleRef.current = t;
    setQuizTitleState(t);
  };
  const [error, setError] = useState("");
  const [code, setCode] = useState("");
  const [qr, setQr] = useState("");
  const [joinUrl, setJoinUrl] = useState("");
  const [players, setPlayers] = useState<Record<string, Player>>({});
  const [view, setView] = useState<HostState | null>(null);
  const [now, setNow] = useState(Date.now());

  const channel = useRef<RealtimeChannel | null>(null);
  const questions = useRef<Question[]>([]);
  const scores = useRef(new Map<string, { score: number; delta: number; choice: number | null }>());
  const answers = useRef(new Map<string, { choice: number; remaining: number }>());
  const game = useRef<HostState | null>(null);
  const startedAt = useRef(0);
  const playersRef = useRef<Record<string, Player>>({});
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);

  const send = useCallback((s: HostState) => {
    game.current = s;
    setView(s);
    channel.current?.send({ type: "broadcast", event: "state", payload: s });
  }, []);

  const standings = useCallback((): Standing[] => {
    const ids = new Set([...Object.keys(playersRef.current), ...scores.current.keys()]);
    return Array.from(ids)
      .map((id) => {
        const p = playersRef.current[id];
        const s = scores.current.get(id) || { score: 0, delta: 0, choice: null };
        return { id, name: p?.name || "Player", color: p?.color || colorFor(id), score: s.score, delta: s.delta, choice: s.choice };
      })
      .sort((a, b) => b.score - a.score || a.name.localeCompare(b.name));
  }, []);

  const base = useCallback(
    (phase: HostState["phase"], index: number): HostState => ({
      phase,
      pack,
      title: titleRef.current,
      index,
      total: questions.current.length,
      question: null,
      durationMs: QUESTION_MS,
      remainingMs: QUESTION_MS,
      answered: 0,
      reveal: null,
      standings: standings(),
    }),
    [pack, standings]
  );

  const reveal = useCallback(() => {
    const g = game.current;
    if (!g || g.phase !== "question") return;
    const q = questions.current[g.index];
    const counts = [0, 0, 0, 0];
    for (const id of new Set([...Object.keys(playersRef.current), ...scores.current.keys()])) {
      const s = scores.current.get(id) || { score: 0, delta: 0, choice: null };
      const a = answers.current.get(id);
      if (a) counts[a.choice]++;
      const delta = a && a.choice === q.answer ? points(a.remaining, QUESTION_MS) : 0;
      scores.current.set(id, { score: s.score + delta, delta, choice: a ? a.choice : null });
    }
    send({ ...base("reveal", g.index), question: g.question, remainingMs: 0, answered: answers.current.size, reveal: { answer: q.answer, counts } });
  }, [base, send]);

  const ask = useCallback(
    (index: number) => {
      const q = questions.current[index];
      answers.current.clear();
      for (const [id, s] of scores.current) scores.current.set(id, { ...s, delta: 0, choice: null });
      startedAt.current = Date.now();
      setNow(startedAt.current);
      const { answer: _answer, ...pub } = q; // never send the answer before the reveal
      void _answer;
      send({ ...base("question", index), question: pub });
    },
    [base, send]
  );

  const finish = useCallback(() => {
    send({ ...base("final", questions.current.length - 1) });
    const n = Object.keys(playersRef.current).length;
    if (n > 0) {
      getSupabase()
        .rpc("log_trivia_game", { p_pack: pack, p_players: n, p_questions: questions.current.length, p_platform: isTvMode() ? "tv" : appPlatform() })
        .then(() => undefined, () => undefined);
    }
  }, [base, pack, send]);

  const next = useCallback(() => {
    const g = game.current;
    if (!g) return;
    if (timer.current) clearTimeout(timer.current);
    if (g.phase === "lobby") return ask(0);
    if (g.phase === "question") return reveal();
    if (g.phase === "reveal") return g.index + 1 < questions.current.length ? ask(g.index + 1) : finish();
  }, [ask, reveal, finish]);

  // Question timer: reveal when time is up or everyone in the room has answered.
  useEffect(() => {
    if (view?.phase !== "question") return;
    const t = setInterval(() => {
      setNow(Date.now());
      const left = QUESTION_MS - (Date.now() - startedAt.current);
      const inRoom = Object.keys(playersRef.current).length;
      if (left <= 0 || (inRoom > 0 && answers.current.size >= inRoom)) reveal();
    }, 250);
    return () => clearInterval(t);
  }, [view?.phase, view?.index, reveal]);

  // After a reveal, move on by itself (the host can also press Next).
  useEffect(() => {
    if (view?.phase !== "reveal") return;
    timer.current = setTimeout(next, REVEAL_MS);
    return () => {
      if (timer.current) clearTimeout(timer.current);
    };
  }, [view?.phase, view?.index, next]);

  useEffect(() => () => void channel.current?.unsubscribe(), []);

  async function fetchQuestions(): Promise<Question[]> {
    if (pack === "custom") {
      const res = await authFetch("/api/trivia/questions", { method: "POST", body: JSON.stringify({ prompt: idea, count }) });
      const json = await res.json().catch(() => ({}));
      if (!res.ok) throw new Error(json?.error || "Could not make that quiz");
      setQuizTitle(json.title || idea);
      return json.questions;
    }
    setQuizTitle(PACKS.find((p) => p.id === pack)?.name || "");
    let ids = "";
    if (pack === "watchlist" && user) {
      const { data } = await getSupabase().from("tracked_shows").select("tmdb_id, media_type").eq("user_id", user.id).limit(60);
      ids = (data || []).map((r) => `${r.media_type === "movie" || r.media_type === "completed_movie" ? "movie" : "tv"}:${r.tmdb_id}`).join(",");
    }
    const res = await fetch(apiUrl(`/api/trivia/questions?pack=${pack}&count=${count}${ids ? `&ids=${ids}` : ""}`));
    const json = await res.json();
    if (!res.ok) throw new Error(json?.error || "Could not load questions");
    return json.questions;
  }

  async function createRoom() {
    setError("");
    setStage("loading");
    try {
      questions.current = await fetchQuestions();
      scores.current.clear();
      const c = newCode();
      const url = `${isNativeApp() ? SITE_URL : window.location.origin}/play?code=${c}`;
      setJoinUrl(url);
      setQr(await QRCode.toString(url, { type: "svg", margin: 1, color: { dark: "#000000", light: "#ffffff" } }));
      const ch = joinRoom(c, "host");
      ch.on("presence", { event: "sync" }, () => {
        const state = ch.presenceState<{ name?: string; role?: string }>();
        const next: Record<string, Player> = {};
        for (const [key, metas] of Object.entries(state)) {
          const m = metas[0];
          if (key === "host" || m?.role === "host") continue;
          next[key] = { name: String(m?.name || "Player").slice(0, 16), color: colorFor(key) };
        }
        playersRef.current = next;
        setPlayers(next);
        if (game.current?.phase === "lobby") send({ ...game.current, standings: standings() });
      });
      ch.on("broadcast", { event: "answer" }, ({ payload }) => {
        const a = payload as AnswerMsg;
        const g = game.current;
        if (!g || g.phase !== "question" || a.index !== g.index || a.choice < 0 || a.choice > 3) return;
        if (answers.current.has(a.id)) return;
        answers.current.set(a.id, { choice: a.choice, remaining: Math.max(0, QUESTION_MS - (Date.now() - startedAt.current)) });
        const s = { ...g, answered: answers.current.size, remainingMs: Math.max(0, QUESTION_MS - (Date.now() - startedAt.current)) };
        game.current = s;
        setView(s);
      });
      ch.on("broadcast", { event: "hello" }, () => {
        const g = game.current;
        if (g) ch.send({ type: "broadcast", event: "state", payload: { ...g, remainingMs: Math.max(0, QUESTION_MS - (Date.now() - startedAt.current)) } });
      });
      await new Promise<void>((resolve, reject) => {
        ch.subscribe(async (status) => {
          if (status === "SUBSCRIBED") {
            await ch.track({ role: "host" });
            resolve();
          } else if (status === "CHANNEL_ERROR" || status === "TIMED_OUT") reject(new Error("Could not open the room. Check your connection."));
        });
      });
      channel.current = ch;
      setCode(c);
      setStage("game");
      send(base("lobby", 0));
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
      setStage("setup");
    }
  }

  async function playAgain() {
    setStage("loading");
    try {
      questions.current = await fetchQuestions();
      scores.current.clear();
      setStage("game");
      send(base("lobby", 0));
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
      setStage("game");
    }
  }

  const playerList = Object.entries(players);
  const remaining = view?.phase === "question" ? Math.max(0, QUESTION_MS - (now - startedAt.current)) : 0;

  // ---------- Setup ----------
  if (stage !== "game") {
    return (
      <main className="min-h-screen bg-bg-primary px-4 pb-16 pt-8 text-text-primary">
        <div className="mx-auto max-w-4xl">
          <Link href="/dashboard?tab=explore" className="text-sm text-text-muted hover:text-text-primary">← Explore</Link>
          <div className="mt-3 flex flex-wrap items-center gap-3">
            <h1 className="text-3xl font-extrabold lg:text-4xl">Trivia Party</h1>
            <PlusBadge />
          </div>
          <p className="mt-2 text-text-muted lg:text-lg">Open this on your TV or laptop. Friends join with their phones by scanning a code. No app needed to play.</p>

          <section
            className={`mt-8 rounded-3xl border p-5 transition ${pack === "custom" ? "border-accent-yellow bg-accent-yellow/10" : "border-accent-yellow/30 bg-gradient-to-br from-accent-yellow/10 to-card-surface"}`}
          >
            <div className="flex flex-wrap items-center gap-2">
              <span className="text-xl" aria-hidden>✨</span>
              <h2 className="text-lg font-bold">Create your own quiz</h2>
              <span className="rounded-full bg-accent-yellow/20 px-2 py-0.5 text-[11px] font-bold text-accent-yellow">AI</span>
            </div>
            <p className="mt-1 text-sm text-text-muted">Type any idea. AI picks the movies and shows, and every answer is checked against real movie data.</p>
            {user ? (
              <>
                <input
                  value={idea}
                  onChange={(e) => {
                    setIdea(e.target.value.slice(0, MAX_PROMPT));
                    setPack("custom");
                  }}
                  onFocus={() => idea && setPack("custom")}
                  maxLength={MAX_PROMPT}
                  placeholder="e.g. 90s sitcoms, Shah Rukh Khan movies, Pixar"
                  className="mt-4 w-full rounded-2xl border border-white/15 bg-bg-primary px-4 py-3.5 text-lg outline-none focus:border-accent-yellow"
                />
                <div className="mt-3 flex flex-wrap gap-2">
                  {CUSTOM_EXAMPLES.map((ex) => (
                    <button
                      key={ex}
                      type="button"
                      onClick={() => {
                        setIdea(ex);
                        setPack("custom");
                      }}
                      className={`rounded-full border px-3 py-1.5 text-sm ${idea === ex ? "border-accent-yellow text-accent-yellow" : "border-white/15 text-text-muted hover:text-text-primary"}`}
                    >
                      {ex}
                    </button>
                  ))}
                </div>
              </>
            ) : (
              <Link href="/login" className="mt-4 inline-block rounded-full border border-accent-yellow/50 px-5 py-2.5 text-sm font-bold text-accent-yellow">
                Sign in to create your own quiz
              </Link>
            )}
          </section>

          <h2 className="mt-8 text-sm font-semibold uppercase tracking-wide text-text-muted">Or pick a pack</h2>
          <div className="mt-3 grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {PACKS.filter((p) => p.id !== "custom").map((p) => {
              const locked = p.needsAccount && !user;
              return (
                <button
                  key={p.id}
                  type="button"
                  disabled={locked}
                  onClick={() => setPack(p.id)}
                  className={`rounded-2xl border p-4 text-left transition ${
                    pack === p.id ? "border-accent-yellow bg-accent-yellow/10" : "border-white/10 bg-card-surface hover:border-white/30"
                  } ${locked ? "opacity-40" : ""}`}
                >
                  <div className="text-2xl">{p.emoji}</div>
                  <div className="mt-1 font-bold">{p.name}</div>
                  <div className="text-sm text-text-muted">{locked ? "Sign in to use your watchlist" : p.description}</div>
                </button>
              );
            })}
          </div>

          <h2 className="mt-8 text-sm font-semibold uppercase tracking-wide text-text-muted">Questions</h2>
          <div className="mt-3 flex gap-2">
            {[5, 10, 15].map((n) => (
              <button
                key={n}
                type="button"
                onClick={() => setCount(n)}
                className={`rounded-xl px-5 py-2.5 font-semibold ${count === n ? "bg-accent-yellow text-black" : "bg-card-surface text-text-muted"}`}
              >
                {n}
              </button>
            ))}
          </div>

          {error && <p className="mt-6 rounded-xl bg-red-500/10 p-3 text-sm text-red-300">{error}</p>}
          <button
            type="button"
            onClick={createRoom}
            disabled={stage === "loading" || (pack === "custom" && idea.trim().length < 2)}
            className="mt-8 w-full rounded-full bg-accent-yellow py-4 text-lg font-extrabold text-black hover:brightness-110 disabled:opacity-60 sm:w-auto sm:px-12"
          >
            {stage === "loading" ? (pack === "custom" ? "AI is making your quiz…" : "Getting questions ready…") : "Create game"}
          </button>
        </div>
      </main>
    );
  }

  const v = view;
  if (!v) return null;

  // ---------- Lobby ----------
  if (v.phase === "lobby") {
    return (
      <main className="min-h-screen bg-bg-primary p-6 text-text-primary lg:p-10">
        <div className="mx-auto grid max-w-6xl gap-8 lg:grid-cols-[1fr_1.2fr]">
          <div className="rounded-3xl bg-card-surface p-6 text-center lg:p-8">
            <p className="text-text-muted lg:text-lg">Scan to join, or go to</p>
            <p className="mt-1 break-all font-semibold text-accent-yellow lg:text-lg">{joinUrl.replace(/^https?:\/\//, "").replace(/\?code=.*/, "")}</p>
            <div className="mx-auto mt-5 w-56 rounded-2xl bg-white p-3 lg:w-64" dangerouslySetInnerHTML={{ __html: qr }} />
            <p className="mt-5 text-text-muted">Room code</p>
            <p className="text-6xl font-black tracking-[0.3em] lg:text-7xl">{code}</p>
          </div>
          <div className="flex flex-col">
            <div className="flex items-center gap-3">
              <h1 className="text-3xl font-extrabold">Trivia Party</h1>
              <PlusBadge compact />
            </div>
            <p className="text-text-muted">{pack === "custom" ? `✨ Your quiz: ${quizTitle}` : quizTitle} · {questions.current.length} questions</p>
            <h2 className="mt-6 text-lg font-bold">Players ({playerList.length})</h2>
            <div className="mt-3 flex min-h-[120px] flex-wrap content-start gap-3">
              {playerList.length === 0 && <p className="text-text-muted">Waiting for players to join…</p>}
              {playerList.map(([id, p]) => (
                <span key={id} className="rounded-full px-4 py-2 text-lg font-bold text-white" style={{ background: p.color }}>
                  {p.name}
                </span>
              ))}
            </div>
            <button
              type="button"
              onClick={next}
              disabled={playerList.length === 0}
              autoFocus
              className="mt-auto rounded-full bg-accent-yellow py-4 text-xl font-extrabold text-black hover:brightness-110 disabled:opacity-40"
            >
              {playerList.length === 0 ? "Waiting for players" : `Start with ${playerList.length} player${playerList.length === 1 ? "" : "s"}`}
            </button>
          </div>
        </div>
      </main>
    );
  }

  // ---------- Final ----------
  if (v.phase === "final") {
    const podium = v.standings.slice(0, 3);
    return (
      <main className="min-h-screen bg-bg-primary p-6 text-text-primary lg:p-10">
        <div className="mx-auto max-w-4xl text-center">
          <p className="text-text-muted">Trivia Party · {code}</p>
          <h1 className="mt-1 text-4xl font-black lg:text-5xl">{podium[0] ? `${podium[0].name} wins!` : "Game over"}</h1>
          <div className="mt-8 flex items-end justify-center gap-4">
            {[1, 0, 2].map((i) => {
              const p = podium[i];
              if (!p) return <div key={i} className="w-28" />;
              const h = i === 0 ? "h-44" : i === 1 ? "h-32" : "h-24";
              return (
                <div key={p.id} className="w-28 lg:w-36">
                  <div className="truncate text-lg font-bold">{p.name}</div>
                  <div className="text-sm text-text-muted">{p.score.toLocaleString()}</div>
                  <div className={`mt-2 flex ${h} items-start justify-center rounded-t-2xl pt-3 text-3xl font-black text-white`} style={{ background: p.color }}>
                    {i + 1}
                  </div>
                </div>
              );
            })}
          </div>
          <ol className="mx-auto mt-8 max-w-md space-y-2 text-left">
            {v.standings.slice(3).map((p, i) => (
              <li key={p.id} className="flex justify-between rounded-xl bg-card-surface px-4 py-2">
                <span>{i + 4}. {p.name}</span>
                <span className="font-semibold">{p.score.toLocaleString()}</span>
              </li>
            ))}
          </ol>
          <div className="mt-10 flex flex-wrap justify-center gap-3">
            <button type="button" onClick={playAgain} autoFocus className="rounded-full bg-accent-yellow px-8 py-3.5 text-lg font-extrabold text-black hover:brightness-110">
              Play again
            </button>
            <button
              type="button"
              onClick={() => {
                channel.current?.unsubscribe();
                channel.current = null;
                setStage("setup");
                setView(null);
              }}
              className="rounded-full border border-white/20 px-8 py-3.5 text-lg font-bold"
            >
              New game
            </button>
          </div>
        </div>
      </main>
    );
  }

  // ---------- Question / reveal ----------
  const q = v.question;
  const revealed = v.phase === "reveal";
  const blurPx = q?.blur && !revealed ? Math.round(28 * (remaining / QUESTION_MS)) : 0;
  return (
    <main className="min-h-screen bg-bg-primary p-5 text-text-primary lg:p-8">
      <div className="mx-auto flex max-w-6xl flex-col gap-5">
        <div className="flex items-center justify-between text-text-muted lg:text-lg">
          <span>Question {v.index + 1} of {v.total}</span>
          <span>{code} · {revealed ? `${v.reveal?.counts.reduce((a, b) => a + b, 0) ?? 0} answered` : `${v.answered} of ${playerList.length} answered`}</span>
        </div>
        <div className="h-2 overflow-hidden rounded-full bg-white/10">
          <div className="h-full rounded-full bg-accent-yellow transition-[width] duration-200" style={{ width: `${revealed ? 0 : (remaining / QUESTION_MS) * 100}%` }} />
        </div>

        <div className="grid gap-6 lg:grid-cols-[1.4fr_1fr]">
          <div className="space-y-5">
            <h1 className="text-3xl font-extrabold leading-tight lg:text-4xl">{q?.prompt}</h1>
            {q?.image && (
              <div className="overflow-hidden rounded-3xl bg-black">
                {/* eslint-disable-next-line @next/next/no-img-element */}
                <img src={q.image} alt="" className="aspect-video w-full object-cover transition-[filter] duration-300" style={{ filter: blurPx ? `blur(${blurPx}px)` : undefined }} />
              </div>
            )}
            {q && <Options options={q.options} answer={revealed ? v.reveal!.answer : null} counts={revealed ? v.reveal!.counts : null} />}
          </div>

          <aside className="rounded-3xl bg-card-surface p-5">
            <h2 className="text-lg font-bold">{revealed ? "Leaderboard" : "Players"}</h2>
            <ol className="mt-3 space-y-2">
              {v.standings.slice(0, 8).map((p, i) => (
                <li key={p.id} className="flex items-center gap-3">
                  <span className="w-5 text-right text-text-muted">{i + 1}</span>
                  <span className="h-3 w-3 rounded-full" style={{ background: p.color }} />
                  <span className="flex-1 truncate font-semibold">{p.name}</span>
                  {revealed && p.delta > 0 && <span className="text-sm font-bold text-[#53c556]">+{p.delta}</span>}
                  <span className="w-16 text-right font-bold">{p.score.toLocaleString()}</span>
                </li>
              ))}
            </ol>
            <button type="button" onClick={next} autoFocus className="mt-6 w-full rounded-full bg-accent-yellow py-3 font-extrabold text-black hover:brightness-110">
              {revealed ? (v.index + 1 < v.total ? "Next question" : "Final results") : "Reveal answer"}
            </button>
          </aside>
        </div>
      </div>
    </main>
  );
}
