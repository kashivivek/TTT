export type RadarFormat = "out-this-week" | "just-dropped" | "coming-next-week" | "trending-now";

export interface RadarTitle {
  id: number;
  type: "movie" | "tv";
  title: string;
  date: string; // YYYY-MM-DD ("" for trending)
  rank?: number; // trending only
  service: string; // "Netflix", "In theaters", ...
  poster: string; // TMDB poster path, e.g. /abc.jpg
}

export interface RadarPayload {
  format: RadarFormat;
  region: string; // US | IN
  rangeLabel: string; // "Dec 8 - Dec 14"
  media?: "movie" | "tv"; // trending only
  titles: RadarTitle[];
}

export interface SocialPostRow {
  id: string;
  post_date: string;
  region: string;
  format: string;
  payload: RadarPayload;
  caption: string;
  hashtags: string[];
  status: string;
  results: Record<string, { id?: string; url?: string; error?: string }>;
}
