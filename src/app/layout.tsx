import type { Metadata, Viewport } from "next";
import { Analytics } from "@vercel/analytics/next";
import { SpeedInsights } from "@vercel/speed-insights/next";
import "./globals.css";
import AuthProvider from "@/components/AuthProvider";
import AdBanner from "@/components/AdBanner";
import AdSenseScript from "@/components/AdSenseScript";
import AnalyticsTracker from "@/components/AnalyticsTracker";
import NativeBridge from "@/components/NativeBridge";
import FocusNavigation from "@/components/FocusNavigation";
import TermsGate from "@/components/TermsGate";
import GetAppBanner from "@/components/GetAppBanner";
import { IS_APP_BUNDLE } from "@/lib/app-routes";
import { APP_STORE_ID } from "@/lib/site";

const SITE_URL = process.env.NEXT_PUBLIC_SITE_URL || "https://tvtime.online";
const ADSENSE_CLIENT = process.env.NEXT_PUBLIC_ADSENSE_PUB_ID || "ca-pub-9050370531125390";
const DESCRIPTION =
  "Track TV shows and movies, get alerts when new episodes air, and jump straight into Netflix, Hulu, Disney+ and more. Free on the web, Android and Google TV.";

export const metadata: Metadata = {
  metadataBase: new URL(SITE_URL),
  title: {
    default: "TV Time Tracker – Track TV Shows & Movies",
    template: "%s | TV Time Tracker",
  },
  description: DESCRIPTION,
  manifest: "/manifest.json",
  applicationName: "TV Time Tracker",
  appleWebApp: { capable: true, title: "TTT", statusBarStyle: "black-translucent" },
  openGraph: {
    type: "website",
    siteName: "TV Time Tracker",
    title: "TV Time Tracker – Track TV Shows & Movies",
    description: DESCRIPTION,
    url: SITE_URL,
    images: ["/icons/icon-512.png"],
  },
  twitter: { card: "summary", title: "TV Time Tracker", description: DESCRIPTION },
  other: {
    "google-adsense-account": ADSENSE_CLIENT,
    // iPhone Safari's Smart App Banner (Get / Open). Apple only shows it once the app is live in the user's store.
    ...(IS_APP_BUNDLE ? {} : { "apple-itunes-app": `app-id=${APP_STORE_ID}` }),
  },
  icons: {
    icon: "/logo.png",
    shortcut: "/logo.png",
    apple: "/icons/icon-192.png",
  },
};

export const viewport: Viewport = {
  themeColor: "#141414",
  width: "device-width",
  initialScale: 1,
};

export default function RootLayout({
  children,
}: {
  children: React.ReactNode;
}) {
  return (
    <html lang="en">
      <body className="bg-bg-primary text-text-primary min-h-screen">
        {IS_APP_BUNDLE && (
          // The app's local server answers every page URL with index.html; remember the path and let HomePage route to it.
          <script
            dangerouslySetInnerHTML={{
              __html: `if (location.pathname !== '/' && !/\\.[a-z0-9]+$/i.test(location.pathname)) { sessionStorage.setItem('ttt-path', location.pathname + location.search); history.replaceState(null, '', '/'); }`,
            }}
          />
        )}
        <AuthProvider>
          <AnalyticsTracker />
          <NativeBridge />
          <FocusNavigation />
          <TermsGate />
          {!IS_APP_BUNDLE && <GetAppBanner />}
          <div className="flex justify-center w-full min-h-screen">
            {/* Left Ad Banner */}
            <div className="hidden xl:block w-[160px] 2xl:w-[200px] flex-shrink-0 pt-24 sticky top-0 h-screen mx-4">
              <AdBanner adSlot={process.env.NEXT_PUBLIC_ADSENSE_LEFT_SLOT} className="h-[600px]" format="vertical" />
            </div>

            {/* Main Content */}
            <div className="flex-1 min-w-0 max-w-5xl">
              {children}
            </div>

            {/* Right Ad Banner */}
            <div className="hidden xl:block w-[160px] 2xl:w-[200px] flex-shrink-0 pt-24 sticky top-0 h-screen mx-4">
              <AdBanner adSlot={process.env.NEXT_PUBLIC_ADSENSE_RIGHT_SLOT} className="h-[600px]" format="vertical" />
            </div>
          </div>
        </AuthProvider>
        {!IS_APP_BUNDLE && (
          <>
            <AdSenseScript client={ADSENSE_CLIENT} />
            <script
              dangerouslySetInnerHTML={{
                __html:
                  process.env.NODE_ENV === "production"
                    ? `
                  if ('serviceWorker' in navigator && !(window.Capacitor && window.Capacitor.isNativePlatform && window.Capacitor.isNativePlatform())) {
                    window.addEventListener('load', () => {
                      navigator.serviceWorker.register('/sw.js');
                    });
                  }
                `
                    : // Dev chunk names never change, so a cached service worker would serve stale code forever
                      `
                  if ('serviceWorker' in navigator) {
                    navigator.serviceWorker.getRegistrations().then((rs) => rs.forEach((r) => r.unregister()));
                    if (window.caches) caches.keys().then((ks) => ks.forEach((k) => caches.delete(k)));
                  }
                `,
              }}
            />
            <Analytics />
            <SpeedInsights />
          </>
        )}
      </body>
    </html>
  );
}
