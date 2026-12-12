import { NextRequest, NextResponse } from "next/server";
import { getUserFromRequest } from "@/lib/server-auth";
import { rateLimit } from "@/lib/rate-limit";
import { askGroqForTitles, resolveTitles } from "@/lib/groq";

const MAX_QUERY_LENGTH = 2000;

export async function POST(request: NextRequest) {
  const user = await getUserFromRequest(request);
  if (!user) {
    return NextResponse.json({ error: "Sign in to get suggestions" }, { status: 401 });
  }
  if (!rateLimit(`groq:${user.id}`, 20, 60 * 60 * 1000)) {
    return NextResponse.json({ error: "Too many requests" }, { status: 429 });
  }

  const body = await request.json().catch(() => null);
  const query = typeof body?.query === "string" ? body.query.trim().slice(0, MAX_QUERY_LENGTH) : "";
  if (!query) {
    return NextResponse.json({ error: "Missing query" }, { status: 400 });
  }

  if (!process.env.TMDB_API_KEY) {
    return NextResponse.json({ error: "TMDB_API_KEY is not configured" }, { status: 500 });
  }

  try {
    // Step 1: Ask LLM for movie/show titles based on user query
    const prompt = `You are a movie and TV show recommendation expert.

User request: "${query}"

Your task:
1. Understand what the user is looking for (genre, mood, franchise, actors, etc.)
2. Provide a list of 12 specific movie or TV show titles that match their request
3. Focus on popular, well-known titles
4. Use exact, official titles

CRITICAL RULES:
1. Match the user's intent EXACTLY
2. Return ONLY a JSON array of title strings
3. No explanations, no markdown

JSON Response (array of title strings):
["Title 1", "Title 2", "Title 3", "Title 4", "Title 5", "Title 6", "Title 7", "Title 8", "Title 9", "Title 10", "Title 11", "Title 12"]
`;

    const ai = await askGroqForTitles(prompt);
    if ("error" in ai) return NextResponse.json({ error: ai.error === "AI returned no titles" ? "AI returned no suggestions" : ai.error }, { status: ai.status });

    // Step 2: Search TMDB for each title and keep the #1 most popular result
    const suggestions = await resolveTitles(ai.titles, 12);

    return NextResponse.json({ suggestions });
  } catch (error) {
    console.error("Groq suggestions error", error);
    return NextResponse.json({ error: "Failed to generate suggestions" }, { status: 500 });
  }
}