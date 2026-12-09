// Turns a short Graph API Explorer token into the 4 values the social job needs.
// Run in your own terminal:  node scripts/meta-tokens.mjs
// Writes .env.social.local (git-ignored). Tokens are never printed.
import readline from "node:readline/promises";
import fs from "node:fs";

const G = "https://graph.facebook.com/v21.0";
const rl = readline.createInterface({ input: process.stdin, output: process.stdout });

async function get(path, params) {
  const res = await fetch(`${G}${path}?${new URLSearchParams(params)}`);
  const json = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(json?.error?.message || `HTTP ${res.status}`);
  return json;
}

try {
  console.log("Paste three values from Meta (they stay on this computer).\n");
  const appId = (await rl.question("1/3 App ID (App settings > Basic): ")).trim();
  const appSecret = (await rl.question("2/3 App Secret (same page, click Show): ")).trim();
  const shortToken = (await rl.question("3/3 Short token from Graph API Explorer: ")).trim();

  const longUser = await get("/oauth/access_token", {
    grant_type: "fb_exchange_token", client_id: appId, client_secret: appSecret, fb_exchange_token: shortToken,
  });

  const pages = (await get("/me/accounts", {
    fields: "id,name,access_token,instagram_business_account", access_token: longUser.access_token,
  })).data || [];
  if (!pages.length) throw new Error("No Facebook Pages found. Make sure you ticked your Page in the permissions dialog and have pages_show_list.");

  let page = pages[0];
  if (pages.length > 1) {
    pages.forEach((p, i) => console.log(`  ${i + 1}. ${p.name}${p.instagram_business_account ? " (Instagram linked)" : ""}`));
    page = pages[Number(await rl.question("Which Page number? ")) - 1] || pages[0];
  }
  if (!page.instagram_business_account) {
    throw new Error(`Page "${page.name}" has no Instagram account linked. Link it in the Page settings (Linked accounts), then run this again.`);
  }

  const dbg = (await get("/debug_token", { input_token: page.access_token, access_token: `${appId}|${appSecret}` })).data || {};
  const scopes = dbg.scopes || [];
  const need = ["pages_manage_posts", "instagram_content_publish"];
  const missing = need.filter((s) => !scopes.includes(s));

  fs.writeFileSync(
    ".env.social.local",
    [`IG_USER_ID=${page.instagram_business_account.id}`, `IG_ACCESS_TOKEN=${page.access_token}`, `FB_PAGE_ID=${page.id}`, `FB_PAGE_ACCESS_TOKEN=${page.access_token}`, ""].join("\n"),
    { mode: 0o600 }
  );

  console.log(`\nPage: ${page.name}  (id ${page.id})`);
  console.log(`Instagram account id: ${page.instagram_business_account.id}`);
  console.log(`Token expires: ${dbg.expires_at ? new Date(dbg.expires_at * 1000).toISOString() : "never (good)"}`);
  console.log(missing.length ? `WARNING: token is missing permissions: ${missing.join(", ")}. Add them in the app and redo the short token.` : "Permissions: OK");
  console.log("\nSaved to .env.social.local. Copy those 4 lines into Vercel > Settings > Environment Variables.");
} catch (e) {
  console.error("\nFailed:", e.message);
  process.exitCode = 1;
} finally {
  rl.close();
}
