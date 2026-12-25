import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
import { BrowserRouter } from 'react-router'
import { shouldRetry } from './api/client'
import App from './App'
// 한국어 글꼴은 글자 묶음별 파일로 나뉘어, 화면에 나온 글자가 든 파일만 받는다.
// 굵기는 400과 600 둘만 쓴다(제목도 600). 하나 늘 때마다 처음 받는 글꼴이 20%쯤 는다 (ADR 0025)
import '@fontsource/ibm-plex-sans-kr/400.css'
import '@fontsource/ibm-plex-sans-kr/600.css'
import './index.css'

const queryClient = new QueryClient({
  defaultOptions: {
    queries: { retry: shouldRetry, refetchOnWindowFocus: false },
  },
})

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <QueryClientProvider client={queryClient}>
      {/* 기본값이면 주소 변경을 늦게 반영해, 값을 주소에서 읽는 체크박스가 눌렀을 때 풀렸다가 다시 켜진다 (#249) */}
      <BrowserRouter useTransitions={false}>
        <App />
      </BrowserRouter>
    </QueryClientProvider>
  </StrictMode>,
)
