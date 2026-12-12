"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useAuth } from "@/components/AuthProvider";
import { authFetch } from "@/lib/auth-fetch";
import AdminView, { type Stats } from "@/components/admin/AdminView";

// Admin console. The API returns 404 unless the signed-in user is in app_admins.
export default function AdminPage() {
  const { user, loading } = useAuth();
  const router = useRouter();
  const [days, setDays] = useState(30);
  const [stats, setStats] = useState<Stats | null>(null);
  const [state, setState] = useState<"loading" | "ready" | "denied" | "error">("loading");
  const [error, setError] = useState("");
  const [refreshing, setRefreshing] = useState(false);
  const load = useCallback(async (range: number) => {
    setRefreshing(true);
    try {
      const res = await authFetch(`/api/admin/stats?days=${range}`);
      if (res.status === 404 || res.status === 401) return setState("denied");
      const json = await res.json();
      if (!res.ok) throw new Error(json?.error || `HTTP ${res.status}`);
      setStats(json);
      setState("ready");
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
      setState("error");
    } finally {
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    if (loading) return;
    if (!user) {
      router.replace("/login");
      return;
    }
    load(days);
  }, [user, loading, days, load, router]);

  if (state === "denied") {
    return (
      <main className="min-h-screen bg-bg-primary px-4 pt-16 text-center">
        <h1 className="text-xl font-bold text-text-primary">Not available</h1>
        <p className="mt-2 text-sm text-text-muted">This page is only for admins.</p>
        <Link href="/profile" className="mt-6 inline-block text-accent-yellow">Back to profile</Link>
      </main>
    );
  }
  if (state === "error" && !stats) {
    return (
      <main className="min-h-screen bg-bg-primary px-4 pt-16 text-center">
        <h1 className="text-xl font-bold text-text-primary">Could not load stats</h1>
        <p className="mt-2 text-sm text-text-muted">{error}</p>
        <button onClick={() => load(days)} className="mt-6 rounded-lg bg-accent-yellow px-4 py-2 font-semibold text-black">Try again</button>
      </main>
    );
  }
  if (!stats) {
    return (
      <main className="flex min-h-screen items-center justify-center bg-bg-primary">
        <div className="h-8 w-8 animate-spin rounded-full border-2 border-accent-yellow border-t-transparent" />
      </main>
    );
  }

  return <AdminView stats={stats} days={days} setDays={setDays} refreshing={refreshing} />;
}
