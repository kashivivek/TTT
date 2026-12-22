// Native Android mirror: native/android/.../data/Trivia.kt (keep messages and field names in step).
export type PackId = "custom" | "trending" | "doomsday" | "dune" | "bollywood" | "sitcoms" | "marvel" | "watchlist";

export interface Pack {
  id: PackId;
  name: string;
  description: string;
  emoji: string;
  needsAccount?: boolean;
}

export const PACKS: Pack[] = [
  { id: "trending", name: "Trending now", description: "This week's biggest movies and shows", emoji: "🔥" },
  { id: "doomsday", name: "Avengers: Doomsday", description: "Doomsday and the Avengers films before it", emoji: "🛡️" },
  { id: "dune", name: "Dune", description: "Arrakis on film and TV, 1984 to Part Three", emoji: "🏜️" },
  { id: "bollywood", name: "Bollywood", description: "Popular Hindi movies", emoji: "🎬" },
  { id: "sitcoms", name: "Sitcoms", description: "The comedies everyone has seen", emoji: "😂" },
  { id: "marvel", name: "Marvel", description: "The Marvel movies", emoji: "🦸" },
  { id: "watchlist", name: "Our watchlist", description: "Built from the shows you track", emoji: "⭐", needsAccount: true },
];

export type QuestionKind = "still" | "cast" | "character" | "year" | "rating" | "network" | "seasons";

export const CUSTOM_EXAMPLES = ["90s sitcoms", "Shah Rukh Khan movies", "Christopher Nolan", "Anime everyone knows", "Pixar", "Crime shows on Netflix"];
export const MAX_PROMPT = 120;

export interface Question {
  kind: QuestionKind;
  prompt: string;
  image: string | null; // full TMDB image URL
  blur: boolean; // "guess from the still": the host reveals the image gradually
  options: string[]; // always 4
  answer: number; // index into options (kept on the host, never sent to phones before the reveal)
}

export type PublicQuestion = Omit<Question, "answer">;

// Realtime messages (channel "trivia:<CODE>")
export type Phase = "lobby" | "question" | "reveal" | "final";

export interface Standing {
  id: string;
  name: string;
  color: string;
  score: number;
  delta: number;
  choice: number | null;
}

export interface HostState {
  phase: Phase;
  pack: PackId;
  title: string; // pack name, or the custom prompt
  index: number;
  total: number;
  question: PublicQuestion | null;
  durationMs: number;
  remainingMs: number;
  answered: number;
  reveal: { answer: number; counts: number[] } | null;
  standings: Standing[];
}

export interface AnswerMsg {
  id: string;
  index: number;
  choice: number;
}

export const QUESTION_MS = 20_000;
export const CODE_CHARS = "ABCDEFGHJKMNPQRSTUVWXYZ"; // no I, L, O: easy to read out loud

// Answer buttons: validated categorical colors + shapes, so colour is never the only cue.
export const OPTION_STYLES = [
  { color: "#338ced", shape: "▲" },
  { color: "#e76624", shape: "◆" },
  { color: "#00a888", shape: "●" },
  { color: "#d28e05", shape: "■" },
];

export function points(remainingMs: number, durationMs: number): number {
  const speed = Math.max(0, Math.min(1, remainingMs / durationMs));
  return Math.round((500 + 500 * speed) / 10) * 10;
}
