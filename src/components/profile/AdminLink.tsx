"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { authFetch } from "@/lib/auth-fetch";

/** Shows a link to the admin console, only for accounts the server confirms are admins. */
export default function AdminLink() {
  const [admin, setAdmin] = useState(false);
  useEffect(() => {
    let alive = true;
    authFetch("/api/admin/me")
      .then((r) => (r.ok ? r.json() : { admin: false }))
      .then((j) => alive && setAdmin(!!j.admin))
      .catch(() => undefined);
    return () => {
      alive = false;
    };
  }, []);
  if (!admin) return null;
  return (
    <Link href="/admin" className="mt-6 flex items-center justify-between rounded-xl bg-card-surface p-5 hover:bg-white/5">
      <div>
        <h2 className="text-lg font-bold text-text-primary">Admin console</h2>
        <p className="text-sm text-text-muted">Users, retention and what people use</p>
      </div>
      <span className="text-accent-yellow">→</span>
    </Link>
  );
}
