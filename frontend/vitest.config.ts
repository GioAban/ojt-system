import { fileURLToPath, URL } from "node:url";
import { defineConfig } from "vitest/config";

// Mga unit test (walang browser): parehong "@/" alias ng app, walang PWA o React plugin
export default defineConfig({
  resolve: { alias: { "@": fileURLToPath(new URL("./src", import.meta.url)) } },
  test: { include: ["src/**/*.test.ts"], environment: "node" },
});
