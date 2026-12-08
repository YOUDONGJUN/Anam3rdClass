import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { ApiError } from './api/client'
import { AuthProvider } from './auth/AuthProvider'
import { ToastProvider } from './components/ToastProvider'
import { ConfirmProvider } from './components/ConfirmProvider'
import { NativeBridge } from './components/NativeBridge'
import { UpdateWatcher } from './components/UpdateWatcher'
import { App } from './App'
import { ErrorBoundary } from './components/ErrorBoundary'
import { installErrorReporting } from './lib/errorReport'
import { applyTheme, loadPrefs, loadSchoolCode } from './lib/theme'
import { ThemeProvider } from './theme/ThemeProvider'
import './index.css'

// 첫 화면부터 마지막 학교 색·밝기로 (index.html 스크립트가 이미 했으면 같은 값을 한 번 더 붙인다)
applyTheme(loadPrefs(), loadSchoolCode())
installErrorReporting()

const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      staleTime: 15_000,
      refetchOnWindowFocus: true,
      // 4xx 는 다시 시도해도 같으니 네트워크 오류만 한 번 더
      retry: (count, error) => count < 1 && error instanceof ApiError && (error.status === 0 || error.status >= 500),
    },
    // 참여 · 보냈어요 같은 버튼은 인터넷이 끊겨 있으면 기다리지 않고 바로 실패를 알린다
    // (기다리게 두면 버튼이 끝없이 돌고, 연결되는 순간 마음이 바뀐 뒤에 보내질 수 있다). 끊긴 것은 화면 위 띠가 알린다
    mutations: { networkMode: 'always' },
  },
})

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <ErrorBoundary>
      <QueryClientProvider client={queryClient}>
        <BrowserRouter>
          <UpdateWatcher />
          <AuthProvider>
            <ThemeProvider>
              <ToastProvider>
                <ConfirmProvider>
                  <NativeBridge />
                  <App />
                </ConfirmProvider>
              </ToastProvider>
            </ThemeProvider>
          </AuthProvider>
        </BrowserRouter>
      </QueryClientProvider>
    </ErrorBoundary>
  </StrictMode>,
)
