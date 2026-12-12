"use client";

import { Suspense, useEffect } from "react";
import { usePathname, useSearchParams } from "next/navigation";
import { useAuth } from "@/components/AuthProvider";
import { identify, trackPageview } from "@/lib/analytics";
import { logPageView } from "@/lib/page-activity";

export default function AnalyticsTracker() {
  const { user, loading } = useAuth();
  const pathname = usePathname();

  useEffect(() => {
    if (loading) return;
    identify(user?.id ?? null, user ? { created_at: user.created_at } : {});
  }, [user, loading]);

  useEffect(() => {
    if (loading) return;
    trackPageview();
  }, [pathname, loading]);

  return (
    <Suspense fallback={null}>
      <PageActivity ready={!loading} />
    </Suspense>
  );
}

/** Logs each screen (including dashboard tabs) for the admin console. Waits for auth so views are attributed to the right user. */
function PageActivity({ ready }: { ready: boolean }) {
  const pathname = usePathname();
  const tab = useSearchParams().get("tab");
  useEffect(() => {
    if (ready) logPageView(pathname, tab);
  }, [pathname, tab, ready]);
  return null;
}
