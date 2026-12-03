import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import App from '../App'

function renderAt(path: string, me: { memberId: string | null; role: string }) {
  // 비로그인은 /me(GUEST) 뒤에 /refresh(401)까지 부르므로 경로마다 새 Response를 만든다
  vi.stubGlobal(
    'fetch',
    vi.fn((path: string) =>
      Promise.resolve(
        path === '/api/v1/auth/refresh'
          ? new Response(null, { status: 401 })
          : new Response(JSON.stringify({ success: true, data: me }), { status: 200 }),
      ),
    ),
  )
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  render(
    <QueryClientProvider client={client}>
      <MemoryRouter initialEntries={[path]}>
        <App />
      </MemoryRouter>
    </QueryClientProvider>,
  )
}

afterEach(() => vi.unstubAllGlobals())

describe('레이아웃 메뉴', () => {
  it('비로그인이면 로그인 링크만 보인다', async () => {
    renderAt('/', { memberId: null, role: 'GUEST' })

    expect(await screen.findByRole('link', { name: '로그인' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: '관심상품' })).not.toBeInTheDocument()
  })

  it('회원이면 관심상품·내 정보가 보이고 관리자 메뉴는 없다', async () => {
    renderAt('/', { memberId: 'user1', role: 'MEMBER' })

    expect(await screen.findByRole('link', { name: '관심상품' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: '로그인' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: '문의 관리' })).not.toBeInTheDocument()
  })

  it('관리자면 문의 관리 메뉴가 보인다', async () => {
    renderAt('/', { memberId: 'admin', role: 'ADMIN' })

    expect(await screen.findByRole('link', { name: '문의 관리' })).toBeInTheDocument()
  })

  it('없는 주소는 안내 화면을 보여 준다', async () => {
    renderAt('/nope', { memberId: null, role: 'GUEST' })

    expect(await screen.findByText('페이지를 찾을 수 없습니다')).toBeInTheDocument()
  })
})

describe('푸터', () => {
  it('소개와 개인정보 처리방침으로 간다', async () => {
    renderAt('/', { memberId: null, role: 'GUEST' })
    expect(await screen.findByRole('link', { name: '소개' })).toHaveAttribute('href', '/about')
    expect(screen.getByRole('link', { name: '개인정보 처리방침' })).toHaveAttribute('href', '/privacy')
  })
})
