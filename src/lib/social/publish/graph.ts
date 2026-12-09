export const GRAPH = "https://graph.facebook.com/v21.0";

export interface PublishInput {
  caption: string;
  imageUrls: string[];
}
export interface PublishResult {
  id: string;
  url?: string;
}
export interface Publisher {
  id: "instagram" | "facebook";
  enabled(): boolean;
  publish(input: PublishInput): Promise<PublishResult>;
}

export async function graph<T = Record<string, unknown>>(
  method: "GET" | "POST",
  path: string,
  token: string,
  params: Record<string, string> = {}
): Promise<T> {
  const body = new URLSearchParams({ ...params, access_token: token });
  const res = await fetch(method === "GET" ? `${GRAPH}${path}?${body}` : `${GRAPH}${path}`, {
    method,
    body: method === "POST" ? body : undefined,
    cache: "no-store",
  });
  const json = await res.json().catch(() => ({}));
  if (!res.ok) throw new Error(`Graph ${path}: ${json?.error?.message || res.status}`);
  return json as T;
}

export const sleep = (ms: number) => new Promise((r) => setTimeout(r, ms));
