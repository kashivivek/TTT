// Native Android mirror: native/android/.../data/Extras.kt (Plus wording).
// TTT Plus: features we plan to charge for later. Everything is open to all users during launch.
// Change the wording here only; every Plus chip, sheet and card reads from this file.
export const PLUS = {
  name: "TTT Plus",
  offer: "Free for a limited time",
  sheetTitle: "TTT Plus is coming",
  sheetBody:
    "These features will be part of TTT Plus. While we launch, they are free for everyone, no payment needed. We will tell you well before anything changes.",
  features: [
    { id: "trivia-party", name: "Trivia Party", description: "Host a quiz on your TV; friends join with their phones.", soon: false },
    { id: "ai-picks", name: "AI picks", description: "Ask for a mood or vibe, or tap ✨ Suggest me.", soon: false },
    { id: "year-in-tv", name: "Your year in TV", description: "Your yearly recap and share card.", soon: false },
  ],
} as const;

export type PlusFeatureId = (typeof PLUS.features)[number]["id"];
