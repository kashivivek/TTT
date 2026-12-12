"use client";

import { Suspense, useEffect, useRef, useState } from "react";
import { useSearchParams } from "next/navigation";
import type { RealtimeChannel } from "@supabase/supabase-js";
import { useAuth } from "@/components/AuthProvider";
import Options from "@/components/trivia/Options";
import { isNativeApp } from "@/lib/native";
import { PLAY_STORE_URL } from "@/lib/site";
import { cleanCode, colorFor, joinRoom, playerId } from "@/lib/trivia/room";
import type { AnswerMsg, HostState } from "@/lib/trivia/types";

// Phone controller: join with a code, then answer on the phone while the TV shows the game.
export default function PlayPage() {
  return (
    <Suspense fallback={<main className="min-h-screen bg-bg-primary" />}>
      <Controller />
    </Suspense>
  );
}

function Controller() {
  const { user } = useAuth();
  const params = useSearchParams();
  const [code, setCode] = useState(cleanCode(params.get("code") || ""));
  const [name, setName] = useState("");
  const [status, setStatus] = useState<"form" | "joining" | "in" | "notfound">("form");
  const [state, setState] = useState<HostState | null>(null);
  const [picked, setPicked] = useState<{ index: number; choice: number } | null>(null);
  const [deadline, setDeadline] = useState(0);
  const [now, setNow] = useState(Date.now());
  const channel = useRef<RealtimeChannel | null>(null);
  const me = useRef("");

  useEffect(() => {
    me.current = playerId();
    const saved = localStorage.getItem("ttt-trivia-name");
    const fromAccount = (user?.user_metadata?.full_name as string | undefined) || user?.email?.split("@")[0];
    setName((typed) => typed || (saved || fromAccount || "").slice(0, 16)); // never overwrite what the player typed
  }, [user]);

  useEffect(() => {
    if (state?.phase !== "question") return;
    const t = setInterval(() => setNow(Date.now()), 250);
    return () => clearInterval(t);
  }, [state?.phase, state?.index]);

  useEffect(() => () => void channel.current?.unsubscribe(), []);

  async function join(e: React.FormEvent) {
    e.preventDefault();
    const c = cleanCode(code);
    const n = name.trim().slice(0, 16);
    if (c.length !== 4 || !n) return;
    localStorage.setItem("ttt-trivia-name", n);
    setStatus("joining");
    channel.current?.unsubscribe();
    const ch = joinRoom(c, me.current);
    let gotState = false;
    ch.on("broadcast", { event: "state" }, ({ payload }) => {
      const s = payload as HostState;
      gotState = true;
      setStatus("in");
      setState(s);
      if (s.phase === "question") {
        setDeadline(Date.now() + s.remainingMs);
        setNow(Date.now());
      }
    });
    ch.subscribe(async (st) => {
      if (st === "SUBSCRIBED") {
        await ch.track({ name: n });
        ch.send({ type: "broadcast", event: "hello", payload: { id: me.current } });
        setTimeout(() => {
          if (!gotState) {
            setStatus("notfound");
            ch.unsubscribe();
          }
        }, 6000);
      }
    });
    channel.current = ch;
  }

  function answer(choice: number) {
    if (!state || state.phase !== "question" || picked?.index === state.index) return;
    setPicked({ index: state.index, choice });
    const msg: AnswerMsg = { id: me.current, index: state.index, choice };
    channel.current?.send({ type: "broadcast", event: "answer", payload: msg });
    if (navigator.vibrate) navigator.vibrate(30);
  }

  const color = colorFor(me.current || "x");

  // ---------- Join form ----------
  if (status !== "in" || !state) {
    return (
      <main className="flex min-h-screen flex-col bg-bg-primary px-5 pt-12 text-text-primary">
        <div className="mx-auto w-full max-w-sm">
          <p className="text-sm font-semibold uppercase tracking-wide text-accent-yellow">TTT Trivia Party</p>
          <h1 className="mt-1 text-3xl font-extrabold">Join the game</h1>
          <form onSubmit={join} className="mt-8 space-y-4">
            <label className="block">
              <span className="text-sm text-text-muted">Room code (on the TV)</span>
              <input
                value={code}
                onChange={(e) => setCode(cleanCode(e.target.value))}
                inputMode="text"
                autoCapitalize="characters"
                autoComplete="off"
                placeholder="ABCD"
                className="mt-1 w-full rounded-2xl border border-white/15 bg-card-surface px-4 py-4 text-center text-3xl font-black tracking-[0.4em] outline-none focus:border-accent-yellow"
              />
            </label>
            <label className="block">
              <span className="text-sm text-text-muted">Your name</span>
              <input
                value={name}
                onChange={(e) => setName(e.target.value.slice(0, 16))}
                maxLength={16}
                placeholder="Name"
                className="mt-1 w-full rounded-2xl border border-white/15 bg-card-surface px-4 py-4 text-xl outline-none focus:border-accent-yellow"
              />
            </label>
            {status === "notfound" && <p className="rounded-xl bg-red-500/10 p-3 text-sm text-red-300">No game found with that code. Check the code on the TV.</p>}
            <button
              type="submit"
              disabled={code.length !== 4 || !name.trim() || status === "joining"}
              className="w-full rounded-full bg-accent-yellow py-4 text-lg font-extrabold text-black disabled:opacity-40"
            >
              {status === "joining" ? "Joining…" : "Join"}
            </button>
          </form>
        </div>
      </main>
    );
  }

  const myIndex = state.standings.findIndex((s) => s.id === me.current);
  const mine = myIndex >= 0 ? state.standings[myIndex] : null;
  const header = (
    <div className="flex items-center justify-between">
      <span className="flex items-center gap-2 font-bold">
        <span className="h-3 w-3 rounded-full" style={{ background: color }} />
        {name}
      </span>
      <span className="text-sm text-text-muted">{mine ? `${mine.score.toLocaleString()} pts` : ""}</span>
    </div>
  );

  // ---------- Lobby ----------
  if (state.phase === "lobby") {
    return (
      <main className="min-h-screen bg-bg-primary px-5 pt-6 text-text-primary">
        <div className="mx-auto max-w-sm">
          {header}
          <div className="mt-24 text-center">
            <div className="text-6xl">🎬</div>
            <h1 className="mt-4 text-2xl font-extrabold">You&apos;re in!</h1>
            <p className="mt-2 text-text-muted">Look at the TV. The game starts when the host is ready.</p>
          </div>
        </div>
      </main>
    );
  }

  // ---------- Question ----------
  if (state.phase === "question" && state.question) {
    const done = picked?.index === state.index;
    const left = Math.max(0, Math.ceil((deadline - now) / 1000));
    return (
      <main className="min-h-screen bg-bg-primary px-4 pt-5 text-text-primary">
        <div className="mx-auto max-w-md">
          {header}
          <div className="mt-3 flex items-center justify-between text-sm text-text-muted">
            <span>Question {state.index + 1} of {state.total}</span>
            <span className="text-lg font-bold text-text-primary">{left}s</span>
          </div>
          <p className="mt-3 text-lg font-bold">{state.question.prompt}</p>
          <div className="mt-4">
            {done ? (
              <div className="rounded-3xl bg-card-surface py-16 text-center">
                <div className="text-4xl">🔒</div>
                <p className="mt-3 text-xl font-bold">Locked in</p>
                <p className="text-text-muted">Waiting for everyone…</p>
              </div>
            ) : (
              <Options options={state.question.options} size="phone" onPick={answer} />
            )}
          </div>
        </div>
      </main>
    );
  }

  // ---------- Reveal ----------
  if (state.phase === "reveal" && state.reveal) {
    const myChoice = picked?.index === state.index ? picked.choice : null;
    const right = myChoice !== null && myChoice === state.reveal.answer;
    return (
      <main className={`min-h-screen px-5 pt-6 text-white ${right ? "bg-[#0a5c1a]" : "bg-[#5c1616]"}`}>
        <div className="mx-auto max-w-sm">
          {header}
          <div className="mt-20 text-center">
            <div className="text-6xl">{right ? "✓" : myChoice === null ? "⏱" : "✗"}</div>
            <h1 className="mt-3 text-3xl font-extrabold">{right ? "Correct!" : myChoice === null ? "Too slow" : "Not this time"}</h1>
            {right && mine && <p className="mt-2 text-xl font-bold">+{mine.delta} points</p>}
            {!right && state.question && <p className="mt-2 text-white/80">Answer: {state.question.options[state.reveal.answer]}</p>}
            {mine && <p className="mt-6 text-lg">You&apos;re #{myIndex + 1} of {state.standings.length}</p>}
          </div>
        </div>
      </main>
    );
  }

  // ---------- Final ----------
  return (
    <main className="min-h-screen bg-bg-primary px-5 pt-6 text-text-primary">
      <div className="mx-auto max-w-sm">
        {header}
        <div className="mt-16 text-center">
          <div className="text-6xl">{myIndex === 0 ? "🏆" : myIndex > 0 && myIndex < 3 ? "🎉" : "🎬"}</div>
          <h1 className="mt-3 text-3xl font-extrabold">{myIndex >= 0 ? `You finished #${myIndex + 1}` : "Game over"}</h1>
          {mine && <p className="mt-1 text-text-muted">{mine.score.toLocaleString()} points</p>}
        </div>
        {!isNativeApp() && (
          <div className="mt-10 rounded-3xl border border-accent-yellow/30 bg-card-surface p-5 text-center">
            <p className="font-bold">Track every show you watch</p>
            <p className="mt-1 text-sm text-text-muted">Get TTT for alerts, Upcoming and your own Trivia Party.</p>
            <a href={PLAY_STORE_URL} className="mt-4 inline-block rounded-full bg-accent-yellow px-6 py-3 font-extrabold text-black">
              Get TTT
            </a>
          </div>
        )}
        <p className="mt-6 text-center text-sm text-text-muted">The host can start another round. Stay on this screen.</p>
      </div>
    </main>
  );
}
