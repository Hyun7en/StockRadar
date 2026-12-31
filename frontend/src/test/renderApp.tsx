import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render } from '@testing-library/react'
import type { ReactNode } from 'react'
import { MemoryRouter } from 'react-router'
import { vi } from 'vitest'
import App from '../App'

type Reply = { status?: number; body?: unknown }
/** "METHOD 경로"(쿼리 포함) → 응답. 없는 요청은 테스트 실패로 드러나도록 500 */
export type Routes = Record<string, Reply | ((init?: RequestInit) => Reply)>

export const ok = (data: unknown): Reply => ({ body: { success: true, data } })
export const fail = (status: number, errorCode: string, message: string): Reply => ({
  status,
  body: { success: false, message, errorCode },
})

/** fetch를 경로별 가짜 응답으로 바꾸고 App을 path에서 그린다. extra는 라우터 안에 함께 그린다(예: 뒤로 가기 버튼) */
export function renderApp(path: string, routes: Routes, extra?: ReactNode) {
  const fetchMock = vi.fn((url: string, init?: RequestInit) => {
    const route = routes[`${init?.method ?? 'GET'} ${url}`]
    const reply = typeof route === 'function' ? route(init) : (route ?? { status: 500 })
    const body = reply.body === undefined ? null : JSON.stringify(reply.body)
    return Promise.resolve(new Response(body, { status: reply.status ?? 200 }))
  })
  vi.stubGlobal('fetch', fetchMock)
  // 재시도 말고는 main.tsx와 같게 둔다. 다르면 앱에서만 나는 문제를 테스트가 못 잡는다
  const client = new QueryClient({ defaultOptions: { queries: { retry: false, refetchOnWindowFocus: false } } })
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>
        <App />
        {extra}
      </MemoryRouter>
    </QueryClientProvider>,
  )
  return fetchMock
}
