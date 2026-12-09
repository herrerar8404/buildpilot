import type { Config } from "tailwindcss";

export default {
  content: ["./index.html", "./src/**/*.{ts,tsx}"],
  theme: {
    extend: {
      colors: {
        brand: {
          600: "#116B73",
          700: "#0D555C"
        }
      }
    }
  },
  plugins: []
} satisfies Config;

