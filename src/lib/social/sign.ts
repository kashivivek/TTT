// HMAC helpers (Web Crypto: works on Node and the edge runtime).
const enc = new TextEncoder();

function secret(): string {
  const s = process.env.SOCIAL_APPROVE_SECRET;
  if (!s) throw new Error("SOCIAL_APPROVE_SECRET is not configured");
  return s;
}

export function toB64Url(bytes: Uint8Array): string {
  let bin = "";
  bytes.forEach((b) => (bin += String.fromCharCode(b)));
  return btoa(bin).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export function fromB64Url(value: string): Uint8Array {
  const b64 = value.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (value.length % 4)) % 4);
  const bin = atob(b64);
  return Uint8Array.from(bin, (c) => c.charCodeAt(0));
}

export async function sign(message: string): Promise<string> {
  const key = await crypto.subtle.importKey("raw", enc.encode(secret()), { name: "HMAC", hash: "SHA-256" }, false, ["sign"]);
  const sig = await crypto.subtle.sign("HMAC", key, enc.encode(message));
  return toB64Url(new Uint8Array(sig)).slice(0, 32);
}

export async function verify(message: string, sig: string | null): Promise<boolean> {
  if (!sig) return false;
  const expected = await sign(message);
  if (expected.length !== sig.length) return false;
  let diff = 0;
  for (let i = 0; i < expected.length; i++) diff |= expected.charCodeAt(i) ^ sig.charCodeAt(i);
  return diff === 0;
}

export function encodeJson(value: unknown): string {
  return toB64Url(enc.encode(JSON.stringify(value)));
}

export function decodeJson<T>(value: string): T {
  return JSON.parse(new TextDecoder().decode(fromB64Url(value))) as T;
}
