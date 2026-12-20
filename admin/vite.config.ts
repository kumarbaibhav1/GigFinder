import { defineConfig, type Plugin } from 'vite'
import react from '@vitejs/plugin-react'

// Content Security Policy for the built app: the main defence against cross-site scripting,
// since only the app's own scripts may run. Added to index.html at build time only, because
// Vite's dev server injects inline scripts. nginx.conf sends the same policy as a header,
// together with frame-ancestors, which browsers ignore in a <meta> tag. Inline styles are
// allowed: React and its animation library set them, and they can't run code.
// blob: lets admins view uploaded documents, which are fetched with their login.
const CONTENT_SECURITY_POLICY = [
  "default-src 'self'",
  "script-src 'self'",
  "style-src 'self' 'unsafe-inline'",
  "img-src 'self' data: blob:",
  "font-src 'self' data:",
  "connect-src 'self'",
  "object-src 'none'",
  "base-uri 'self'",
  "form-action 'self'",
].join('; ')

const cspMetaTag = (): Plugin => ({
  name: 'csp-meta-tag',
  apply: 'build',
  transformIndexHtml: () => [
    { tag: 'meta', attrs: { 'http-equiv': 'Content-Security-Policy', content: CONTENT_SECURITY_POLICY }, injectTo: 'head-prepend' },
  ],
})

export default defineConfig({
  plugins: [react(), cspMetaTag()],
  server: {
    host: true,
    port: Number(process.env.ADMIN_PORT) || 5174,
    strictPort: false,
    proxy: {
      '/api': {
        target: process.env.BACKEND_URL || 'http://localhost:8081',
        changeOrigin: true
      }
    }
  }
})
