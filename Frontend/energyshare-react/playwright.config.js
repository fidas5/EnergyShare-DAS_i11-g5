import { defineConfig } from '@playwright/test'
import { platform } from 'node:process'
export default defineConfig({
  testDir: 'tests',
  workers: 1,
  retries: 0,
  use: {
    baseURL: 'http://localhost:5173',
    timezoneId: 'Africa/Tunis',
    channel: platform === 'win32' ? 'msedge' : undefined,
  },
  webServer: { command: 'npm run dev', url: 'http://localhost:5173', reuseExistingServer: true },
})
