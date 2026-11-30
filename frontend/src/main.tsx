import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import './index.css'
import App from './App.tsx'

/**
 * React application entry point.
 *
 * QueryClient: TanStack Query's global cache. Configured with sensible defaults:
 * - staleTime 0: data is considered stale immediately (always refetches on mount)
 * - retry: network errors and 5xx are retried once; 4xx (400/401/403/404/409/422) are never retried,
 *   because repeating them cannot succeed and would duplicate audit entries for denied record access
 */
const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 0,
      retry: (failureCount, error) => {
        const status = (error as { response?: { status?: number } })?.response?.status
        if (status !== undefined && status >= 400 && status < 500) return false
        return failureCount < 1
      },
    },
  },
})

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      <App />
    </QueryClientProvider>
  </StrictMode>,
)
