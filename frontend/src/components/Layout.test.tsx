import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import App from '../App'

function renderAt(path: string, me: { memberId: string | null; role: string }) {
  vi.stubGlobal('fetch', vi.fn(() => Promise.resolve(new Response(JSON.stringify({ success: true, data: me }), { status: 200 }))))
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
    expect(screen.queryByRole('link', { name: '내 정보' })).not.toBeInTheDocument()
  })

  it('회원이면 내 정보 하나가 보이고 관심상품·로그아웃·관리자 메뉴는 없다', async () => {
    renderAt('/', { memberId: 'user1', role: 'MEMBER' })

    expect(await screen.findByRole('link', { name: '내 정보' })).toHaveAttribute('href', '/wishlist')
    expect(screen.getByRole('link', { name: '내 정보' })).not.toHaveAttribute('aria-current')
    expect(screen.queryByRole('link', { name: '관심상품' })).not.toBeInTheDocument()
    expect(screen.queryByText('로그아웃')).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: '로그인' })).not.toBeInTheDocument()
    expect(screen.queryByRole('link', { name: '관리자' })).not.toBeInTheDocument()
  })

  it('관리자면 관리자 메뉴가 보인다', async () => {
    renderAt('/', { memberId: 'admin', role: 'ADMIN' })

    expect(await screen.findByRole('link', { name: '관리자' })).toHaveAttribute('href', '/admin/inquiries')
  })

  it('없는 주소는 안내 화면을 보여 준다', async () => {
    renderAt('/nope', { memberId: null, role: 'GUEST' })

    expect(await screen.findByText('페이지를 찾을 수 없습니다')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '홈으로' })).toHaveAttribute('href', '/')
    expect(screen.getByRole('link', { name: '상품 보기' })).toHaveAttribute('href', '/products')
  })
})

describe('푸터', () => {
  it('소개, 이용약관, 개인정보 처리방침, 고객문의 순서로 있다', async () => {
    renderAt('/', { memberId: null, role: 'GUEST' })
    const links = within(await screen.findByRole('contentinfo')).getAllByRole('link')
    expect(links.map((link) => [link.textContent, link.getAttribute('href')])).toEqual([
      ['소개', '/about'],
      ['이용약관', '/terms'],
      ['개인정보 처리방침', '/privacy'],
      ['고객문의', '/inquiry'],
    ])
  })
})
