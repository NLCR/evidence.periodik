/// <reference types="vite/client" />
import path from 'node:path'
import { fileURLToPath } from 'node:url'
import { defineConfig, loadEnv } from 'vite'
import checker from 'vite-plugin-checker'
import { sentryVitePlugin } from '@sentry/vite-plugin'
import react, { reactCompilerPreset } from '@vitejs/plugin-react'
import babel from '@rolldown/plugin-babel'
// import { visualizer } from 'rollup-plugin-visualizer'

// https://vite.dev/config/
export default defineConfig(({ mode }) => {
  const __dirname = path.dirname(fileURLToPath(import.meta.url))
  const env = loadEnv(mode, process.cwd(), '')

  process.env = { ...process.env, ...env }

  return {
    resolve: {
      alias: {
        '@': path.resolve(__dirname, 'src'),
      },
    },
    plugins: [
      react({
        // jsxImportSource: '@welldone-software/why-did-you-render',
      }),
      babel({
        presets: [reactCompilerPreset()],
      }),
      checker({
        eslint: {
          lintCommand: 'eslint "./src/**/*.{ts,tsx}"',
        },
        overlay: {
          initialIsOpen: false,
        },
      }),
      sentryVitePlugin({
        url: process.env.SENTRY_URL,
        authToken: process.env.SENTRY_AUTH_TOKEN,
        org: 'inqool',
        project: 'permonik-frontend',
        release: {
          name: process.env.SENTRY_RELEASE,
          create: !!process.env.SENTRY_ENVIRONMENT,
          deploy: {
            env: process.env.SENTRY_ENVIRONMENT || 'Not specified',
          },
          setCommits: {
            auto: true,
            ignoreMissing: true,
          },
        },
        // telemetry: false,
        // debug: true,
      }),
      // visualizer({
      //   template: 'treemap', // or sunburst
      //   open: false,
      //   gzipSize: true,
      //   brotliSize: true,
      //   filename: 'analyse.html', // will be saved in project's root
      // }),
    ],
    build: {
      // required for sentry: tells vite to create source maps
      sourcemap: true,
    },
    server: {
      port: 3000,
      host: true,
      allowedHosts: ['permonik-web'],
      proxy: {
        '/api/ws': {
          target: env.VITE_API_PROXY_TARGET || 'http://localhost:8081/',
          ws: true,
        },
        '/api': {
          target: env.VITE_API_PROXY_TARGET || 'http://localhost:8081/',
          changeOrigin: true,
          secure: false,
        },
      },
    },
  }
})
