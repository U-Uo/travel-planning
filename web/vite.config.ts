import react from '@vitejs/plugin-react'
import tailwindcss from '@tailwindcss/vite'
import { defineConfig, type Plugin } from 'vite'

function tailwindEntry(): Plugin {
  const id = 'virtual:tailwind.css'
  const resolvedId = `\0${id}`

  return {
    name: 'looptrip-tailwind-entry',
    enforce: 'pre',
    resolveId(source) {
      if (source === id) return resolvedId
    },
    load(source) {
      if (source === resolvedId) return '@import "tailwindcss";'
    },
  }
}

export default defineConfig({
  plugins: [tailwindEntry(), react(), tailwindcss()],
  server: {
    port: 5173,
    strictPort: true,
    proxy: {
      '/api': 'http://localhost:8080',
    },
  },
})
