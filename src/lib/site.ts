export const SITE_NAME = "TV Time Tracker";
export const SITE_URL = process.env.NEXT_PUBLIC_SITE_URL || "https://tvtime.online";
export const CONTACT_EMAIL = process.env.NEXT_PUBLIC_CONTACT_EMAIL || "tvtimetracker@zohomail.com";
export const POLICY_UPDATED = "October 24, 2026";
// Bump when Terms/Privacy change materially: every signed-in user must accept again.
export const TERMS_VERSION = "2026-10-24";
export const MIN_AGE = 16;
export const PLAY_STORE_URL = "https://play.google.com/store/apps/details?id=online.tvtime.app";
// App Store Connect app id of the native iPhone app.
export const APP_STORE_ID = "6850987463";
export const APP_STORE_URL = `https://apps.apple.com/app/id${APP_STORE_ID}`;
// Flip to true once the iPhone app is approved and live, so the web banner also points iPhone users to it.
export const APP_STORE_LIVE = false;
