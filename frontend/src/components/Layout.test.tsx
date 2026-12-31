import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { MemoryRouter } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import App from '../App'
import { homeRoutes } from '../test/home'
import { ok, renderApp, type Routes } from '../test/renderApp'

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
    expect(within(screen.getByRole('banner')).getAllByRole('button').map((button) => button.getAttribute('aria-label'))).toEqual(['어두운 화면으로', '전체 메뉴'])
  })

  it('메뉴는 넷이고, 홈은 로고로 간다. 고객문의는 푸터에만 있다 (#322)', async () => {
    renderAt('/ai', { memberId: null, role: 'GUEST' })

    const menu = within(await screen.findByRole('navigation', { name: '메뉴' })).getAllByRole('link')
    expect(menu.map((link) => [link.textContent!.trim(), link.getAttribute('href')])).toEqual([
      ['상품', '/products'],
      ['AI용 추천', '/ai'],
      ['뉴스', '/news'],
      ['커뮤니티', '/boards'],
    ])
    expect(menu[1]).toHaveAttribute('aria-current', 'page')
    expect(within(screen.getByRole('banner')).getByRole('link', { name: 'StockRadar 홈' })).toHaveAttribute('href', '/')
  })

  it('없는 주소는 안내 화면을 보여 준다', async () => {
    renderAt('/nope', { memberId: null, role: 'GUEST' })

    expect(await screen.findByText('여기에는 아무것도 없어요')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '홈으로' })).toHaveAttribute('href', '/')
  })
})

describe('푸터', () => {
  it('소개, 이용약관, 개인정보 처리방침, 고객문의 순서로 있다', async () => {
    renderAt('/', { memberId: null, role: 'GUEST' })
    const links = within(await screen.findByRole('contentinfo')).getAllByRole('link')
    expect(links.map((link) => [link.textContent!.trim(), link.getAttribute('href')])).toEqual([
      ['소개', '/about'],
      ['이용약관', '/terms'],
      ['개인정보 처리방침', '/privacy'],
      ['고객문의', '/inquiry'],
    ])
  })
})

/** 헤더의 메뉴. 넓은 화면은 닉네임, 휴대폰은 ☰ 안에 모은다. 숫자는 열 때 받는다 */
describe('닉네임 메뉴와 휴대폰 메뉴 (#322)', () => {
  const COUNTS = 'GET /api/v1/members/me/counts'
  const counts = ok({ tracked: 4, inStock: 2, boards: 12, comments: 0 })
  const as = (role: string): Routes => ({ ...homeRoutes, 'GET /api/v1/auth/me': ok({ memberId: 'user1@test.com', nickname: '레이더', role }), [COUNTS]: counts })
  const header = () => within(screen.getByRole('banner'))
  const links = () => header().getAllByRole('link').map((link) => [link.textContent!.trim(), link.getAttribute('href')])
  const asked = (fetchMock: ReturnType<typeof renderApp>) => fetchMock.mock.calls.filter(([url]) => url === '/api/v1/members/me/counts').length

  it('닉네임을 누르면 내 숫자 네 개와 내 정보, 로그아웃이 나온다. 누르기 전에는 받지 않는다', async () => {
    const fetchMock = renderApp('/', as('MEMBER'))
    const nickname = await screen.findByRole('button', { name: '레이더' })
    expect(nickname).toHaveAttribute('aria-expanded', 'false')
    expect(nickname).not.toHaveAttribute('aria-current')
    expect(header().queryByRole('link', { name: '로그인' })).not.toBeInTheDocument()
    expect(header().queryByRole('link', { name: '관리자' })).not.toBeInTheDocument()
    expect(asked(fetchMock)).toBe(0)

    await userEvent.click(nickname)
    expect(nickname).toHaveAttribute('aria-expanded', 'true')
    expect(await header().findByRole('link', { name: '4 알림 받는 상품' })).toBeInTheDocument()
    expect(links().slice(-7)).toEqual([
      ['4 알림 받는 상품', '/wishlist'],
      ['2 지금 재고 있음', '/wishlist'],
      ['12 내 글', '/profile/posts'],
      ['0 내 댓글', '/profile/comments'],
      ['내 문의', '/profile/inquiries'],
      ['내 정보', '/profile'],
      ['로그아웃', '/logout'],
    ])
    expect(asked(fetchMock)).toBe(1)
  })

  it('새 답변이 있으면 닉네임과 ☰에 표시하고, 메뉴에는 수를 적는다 (#342)', async () => {
    renderApp('/', { ...as('MEMBER'), 'GET /api/v1/members/me/inquiries/summary': ok({ newAnswers: 2, categories: [{ category: 1, newAnswers: 2 }] }) })
    await userEvent.click(await screen.findByRole('button', { name: '레이더 새 답변' }))
    expect(header().getByRole('link', { name: '내 문의 새 답변 2' })).toHaveAttribute('href', '/profile/inquiries')
    await userEvent.click(screen.getByRole('button', { name: '전체 메뉴, 새 답변 있음' }))
    expect(header().getByRole('link', { name: '내 문의 새 답변 2' })).toBeInTheDocument()
  })

  it('숫자를 받지 못해도 메뉴는 쓸 수 있다', async () => {
    renderApp('/', { ...as('MEMBER'), [COUNTS]: { status: 500 } })
    await userEvent.click(await screen.findByRole('button', { name: '레이더' }))
    expect(await header().findByRole('link', { name: '– 알림 받는 상품' })).toHaveAttribute('href', '/wishlist')
  })

  it.each(['레이더', '전체 메뉴'])('%s 메뉴는 Esc, 바깥 누르기, 화면 옮기기로 닫힌다', async (name) => {
    renderApp('/', as('MEMBER'))
    const button = await screen.findByRole('button', { name })
    await screen.findByRole('button', { name: '레이더' })
    const open = async () => {
      await userEvent.click(button)
      expect(button).toHaveAttribute('aria-expanded', 'true')
    }

    await open()
    await userEvent.keyboard('{Escape}')
    expect(button).toHaveAttribute('aria-expanded', 'false')
    expect(button).toHaveFocus()

    await open()
    await userEvent.click(screen.getByRole('contentinfo'))
    expect(button).toHaveAttribute('aria-expanded', 'false')

    await open()
    await userEvent.click(header().getByRole('link', { name: '내 정보' }))
    expect(button).toHaveAttribute('aria-expanded', 'false')
    expect(header().queryByRole('link', { name: '로그아웃' })).not.toBeInTheDocument()
  })

  it('휴대폰 메뉴에는 숫자, 홈까지 다섯 메뉴, 관리자, 화면 전환, 로그아웃이 있다', async () => {
    renderApp('/', as('ADMIN'))
    expect(await header().findByRole('link', { name: '관리자' })).toHaveAttribute('href', '/admin/inquiries') // 넓은 화면의 것
    await userEvent.click(screen.getByRole('button', { name: '전체 메뉴' }))
    await header().findByRole('link', { name: '4 알림 받는 상품' })
    expect(links().slice(-13).map(([text]) => text)).toEqual([
      '내 정보', '4 알림 받는 상품', '2 지금 재고 있음', '12 내 글', '0 내 댓글',
      '내 문의', '홈', '상품', 'AI용 추천', '뉴스', '커뮤니티', '관리자', '로그아웃',
    ])
    expect(header().getByRole('link', { name: '홈' })).toHaveAttribute('aria-current', 'page')
    expect(header().getAllByRole('button', { name: '어두운 화면으로' })).toHaveLength(2)
  })

  it('비로그인의 휴대폰 메뉴에는 숫자와 로그아웃이 없고, 숫자와 새 답변을 받지 않는다', async () => {
    const fetchMock = renderApp('/', { ...homeRoutes })
    expect(await header().findByRole('link', { name: '로그인' })).toHaveAttribute('href', '/login')
    await userEvent.click(screen.getByRole('button', { name: '전체 메뉴' }))
    expect(links().slice(-5).map(([text]) => text)).toEqual(['홈', '상품', 'AI용 추천', '뉴스', '커뮤니티'])
    expect(header().queryByRole('link', { name: '로그아웃' })).not.toBeInTheDocument()
    expect(asked(fetchMock)).toBe(0)
    expect(fetchMock.mock.calls.filter(([url]) => url.includes('/inquiries'))).toHaveLength(0)
  })
})
