import { fileURLToPath, URL } from "node:url";
import { defineConfig } from "vite";
import react from "@vitejs/plugin-react";
import tailwindcss from "@tailwindcss/vite";
import { VitePWA } from "vite-plugin-pwa";

export default defineConfig({
  plugins: [
    react(),
    tailwindcss(),
    // Offline: nakatabi ang app (hindi ang datos ng API). VITE_PWA_DISABLED=true sa build = service worker
    // na nag-aalis sa sarili (pangalawang kill switch, bukod sa APP_SW_ENABLED sa server).
    VitePWA({
      registerType: "prompt",
      injectRegister: false,
      selfDestroying: process.env.VITE_PWA_DISABLED === "true",
      includeAssets: ["favicon.svg", "icons/*.png"],
      manifest: {
        name: "CITE OJT System",
        short_name: "CITE OJT",
        description: "OJT and practicum management for students and coordinators.",
        start_url: "/",
        scope: "/",
        display: "standalone",
        background_color: "#ffffff",
        theme_color: "#ffffff",
        icons: [
          { src: "/favicon.svg", sizes: "any", type: "image/svg+xml", purpose: "any" },
          { src: "/icons/icon-192.png", sizes: "192x192", type: "image/png", purpose: "any" },
          { src: "/icons/icon-512.png", sizes: "512x512", type: "image/png", purpose: "any" },
          { src: "/icons/icon-maskable-512.png", sizes: "512x512", type: "image/png", purpose: "maskable" },
        ],
      },
      workbox: {
        // Batch 20: sa mga footer ng report, ang kopyang pang-screen lang (1800 px) ang naka-save para sa offline
        globPatterns: ["**/*.{js,css,html,svg,png,ico,woff2,webmanifest}", "logos/report-footer-screen.jpg"],
        // Batch 11: ang pdf.js (FilePreview sa phone) ay kinukuha lang kapag kailangan; hindi kasama sa offline install
        globIgnores: ["**/PdfPages-*.js", "**/pdf.worker*"],
        maximumFileSizeToCacheInBytes: 5 * 1024 * 1024,
        navigateFallback: "/index.html",
        // Hindi kailanman sinasagot ng service worker ang API (maliban sa logo ng college sa ibaba)
        navigateFallbackDenylist: [/^\/api\//],
        cleanupOutdatedCaches: true,
        // Sa unang pag-install, agad hawakan ang bukas na page; kung hindi, hindi makukuha offline
        // ang mga file na nilo-load lang kapag kailangan (hal. ang PDF library)
        clientsClaim: true,
        runtimeCaching: [
          {
            urlPattern: ({ url, sameOrigin }) => sameOrigin && /^\/api\/public\/colleges\/\d+\/logo$/.test(url.pathname),
            handler: "StaleWhileRevalidate",
            options: { cacheName: "college-logos", expiration: { maxEntries: 50 } },
          },
          {
            // Batch 20: ang kopyang pang-print ng footer (3000 px), naka-save mula sa unang print, PDF o Excel
            urlPattern: ({ url, sameOrigin }) => sameOrigin && url.pathname === "/logos/report-footer-print.jpg",
            handler: "CacheFirst",
            options: { cacheName: "report-footer", expiration: { maxEntries: 1 } },
          },
        ],
      },
      devOptions: { enabled: false },
    }),
  ],
  resolve: {
    alias: {
      "@": fileURLToPath(new URL("./src", import.meta.url)),
    },
  },
});
