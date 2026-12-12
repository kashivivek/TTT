// ESLint flat config: Next.js recommended rules (core web vitals + TypeScript).
import { dirname } from "node:path";
import { fileURLToPath } from "node:url";
import { FlatCompat } from "@eslint/eslintrc";

const compat = new FlatCompat({ baseDirectory: dirname(fileURLToPath(import.meta.url)) });

export default [
  {
    ignores: [
      "node_modules/**", ".next/**", ".next-dev/**", "out/**", "public/**", "android/**", "ios/**",
      "mobile-shell/**", "node-v*/**", "store-assets/**", "next-env.d.ts",
    ],
  },
  ...compat.extends("next/core-web-vitals", "next/typescript"),
  {
    // Lint fails only on real problems. These existing patterns are warnings, not blockers:
    rules: {
      "@typescript-eslint/no-explicit-any": "warn",
      "@typescript-eslint/ban-ts-comment": "warn",
      "@next/next/no-html-link-for-pages": "warn",
      "react/no-unescaped-entities": "off", // quotes in JSX text render fine
      "@next/next/no-img-element": "off", // the app bundle is a static export without next/image optimisation
    },
  },
  {
    // Node scripts (CommonJS).
    files: ["scripts/**/*.js"],
    rules: { "@typescript-eslint/no-require-imports": "off" },
  },
];
