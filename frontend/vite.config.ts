import react from '@vitejs/plugin-react'
import { defineConfig } from 'vite'

const backend = `http://127.0.0.1:${process.env.SERVER_PORT ?? '8080'}`

export default defineConfig({
  plugins: [react()],
  server: {
    proxy: {
      '/api/': backend,
      '^/actuator/health$': backend,
    },
  },
})
