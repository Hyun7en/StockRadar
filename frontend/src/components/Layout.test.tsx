import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { render, screen, waitFor, within } from '@testing-library/react'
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
    expect(within(screen.getByRole('banner')).getAllByRole('button').map((button) => button.getAttribute('aria-label'))).toEqual([null, '어두운 화면으로', '전체 메뉴'])
  })

  it('메뉴는 제품, 뉴스, 커뮤니티 셋이고, 홈은 로고로 간다. 고객문의는 푸터에만 있다 (#322, #388)', async () => {
    renderAt('/ai', { memberId: null, role: 'GUEST' })

    const menu = within(await screen.findByRole('navigation', { name: '메뉴' }))
    const links = () => menu.getAllByRole('link').map((link) => [link.textContent!.trim(), link.getAttribute('href')])
    expect(links()).toEqual([
      ['뉴스', '/news'],
      ['커뮤니티', '/boards'],
    ])
    await userEvent.click(menu.getByRole('button', { name: '제품' }))
    expect(links()).toEqual([
      ['그래픽카드', '/products'],
      ['모델 비교', '/compare'],
      ['AI용 그래픽카드 고르기', '/ai'],
      ['뉴스', '/news'],
      ['커뮤니티', '/boards'],
    ])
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

describe('헤더의 관리자 캐릭터 (#389)', () => {
  const TODO = 'GET /api/v1/admin/todo'
  const BUSY = '관리자 화면, 처리할 문의나 신고 있음'
  const as = (role: string): Routes => ({ ...homeRoutes, 'GET /api/v1/auth/me': ok({ memberId: 'user1@test.com', nickname: '레이더', role }) })
  const header = () => within(screen.getByRole('banner'))

  it.each([
    { inquiries: 1, reports: 0 },
    { inquiries: 0, reports: 1 },
  ])('처리할 것이 있으면 이름과 얼굴로 알린다 %o', async (todo) => {
    renderApp('/', { ...as('ADMIN'), [TODO]: ok(todo) })
    const link = await header().findByRole('link', { name: BUSY })
    expect(link).toHaveAttribute('href', '/admin/inquiries')
    expect(link).toHaveAttribute('title', BUSY)
    expect(link).not.toHaveAttribute('aria-current')
    await userEvent.click(screen.getByRole('button', { name: '전체 메뉴, 처리할 문의나 신고 있음' }))
    expect(header().getAllByRole('link', { name: BUSY })).toHaveLength(2)
  })

  it.each([
    ['ADMIN', 0, 0, '전체 메뉴', 0],
    ['ADMIN', 1, 0, '전체 메뉴, 처리할 문의나 신고 있음', 1],
    ['ADMIN', 0, 2, '전체 메뉴, 새 답변 있음', 1],
    ['ADMIN', 1, 2, '전체 메뉴, 새 답변 있음, 처리할 문의나 신고 있음', 1],
    ['MEMBER', 1, 2, '전체 메뉴, 새 답변 있음', 1],
  ])('%s, 처리할 것 %i, 새 답변 %i이면 휴대폰 ☰의 이름은 "%s"이고 점은 %i개다', async (role, reports, newAnswers, name, dots) => {
    renderApp('/', {
      ...as(role),
      [TODO]: ok({ inquiries: 0, reports }),
      'GET /api/v1/members/me/inquiries/summary': ok({ newAnswers, categories: [] }),
    })
    await header().findByRole('button', { name: newAnswers ? '레이더 새 답변' : '레이더' })
    const button = await header().findByRole('button', { name })
    expect(button.querySelectorAll('span')).toHaveLength(dots)
  })

  it('처리할 것이 없거나 수를 받지 못하면 평소 이름이다', async () => {
    const fetchMock = renderApp('/', { ...as('ADMIN'), [TODO]: ok({ inquiries: 0, reports: 0 }) })
    expect(await header().findByRole('link', { name: '관리자 화면' })).toHaveAttribute('title', '관리자 화면')
    await waitFor(() => expect(fetchMock.mock.calls.filter(([url]) => url === '/api/v1/admin/todo')).toHaveLength(1))
    expect(header().queryByRole('link', { name: BUSY })).not.toBeInTheDocument()
  })

  it.each(['MEMBER', 'GUEST'])('%s에게는 보이지 않고 수도 받지 않는다', async (role) => {
    const fetchMock = renderApp('/', role === 'GUEST' ? { ...homeRoutes } : as(role))
    await header().findByRole(role === 'GUEST' ? 'link' : 'button', { name: role === 'GUEST' ? '로그인' : '레이더' })
    expect(header().queryByRole('link', { name: /^관리자/ })).not.toBeInTheDocument()
    expect(fetchMock.mock.calls.filter(([url]) => url.includes('/admin/'))).toHaveLength(0)
  })
})

describe('제품 메뉴 (#388)', () => {
  const asGuest: Routes = { ...homeRoutes }
  const header = () => within(screen.getByRole('banner'))
  const current = (name: string) => header().getByRole('link', { name }).getAttribute('aria-current')

  it.each([
    ['/products/nope', '그래픽카드'],
    ['/product-stores/nope', '그래픽카드'],
    ['/compare', '모델 비교'],
    ['/ai', 'AI용 그래픽카드 고르기'],
  ])('%s에 있으면 제품과 펼친 목록의 %s만 지금 화면이다. 휴대폰에서는 처음부터 펼쳐져 있다', async (path, label) => {
    renderApp(path, asGuest)
    const button = await header().findByRole('button', { name: '제품' })
    expect(button).toHaveAttribute('aria-current', 'page')
    expect(button).toHaveAttribute('aria-expanded', 'false')
    await userEvent.click(button)
    for (const name of ['그래픽카드', '모델 비교', 'AI용 그래픽카드 고르기']) expect(current(name)).toBe(name === label ? 'page' : null)

    await userEvent.click(screen.getByRole('button', { name: '전체 메뉴' })) // 바깥이라 PC의 것은 닫힌다
    expect(header().getAllByRole('button', { name: '제품' })[1]).toHaveAttribute('aria-expanded', 'true')
    expect(current(label)).toBe('page')
  })

  it('휴대폰에서 다른 화면에 있으면 접혀 있고, 누르면 그 자리에서 펼쳐지고, 고르면 메뉴가 닫힌다', async () => {
    renderApp('/', asGuest)
    await userEvent.click(await screen.findByRole('button', { name: '전체 메뉴' }))
    const row = header().getAllByRole('button', { name: '제품' })[1]
    expect(row).toHaveAttribute('aria-expanded', 'false')
    expect(row).not.toHaveAttribute('aria-current')
    expect(header().queryByRole('link', { name: '모델 비교' })).not.toBeInTheDocument()
    await userEvent.click(row)
    expect(screen.getByRole('button', { name: '전체 메뉴' })).toHaveAttribute('aria-expanded', 'true')
    await userEvent.click(header().getByRole('link', { name: '모델 비교' }))
    expect(screen.getByRole('button', { name: '전체 메뉴' })).toHaveAttribute('aria-expanded', 'false')
    expect(header().getByRole('button', { name: '제품' })).toHaveAttribute('aria-current', 'page')
  })

  it('마우스를 올려도 열리지 않고, 누르면 열리고 Esc와 바깥 누르기로 닫힌다', async () => {
    renderApp('/', asGuest)
    const button = await header().findByRole('button', { name: '제품' })
    await userEvent.hover(button)
    expect(button).toHaveAttribute('aria-expanded', 'false')
    button.focus()
    await userEvent.keyboard('{Enter}')
    expect(button).toHaveAttribute('aria-expanded', 'true')
    await userEvent.keyboard('{Escape}')
    expect(button).toHaveAttribute('aria-expanded', 'false')
    expect(button).toHaveFocus()
    await userEvent.click(button)
    await userEvent.click(screen.getByRole('contentinfo'))
    expect(button).toHaveAttribute('aria-expanded', 'false')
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
    expect(header().queryByRole('link', { name: /^관리자/ })).not.toBeInTheDocument()
    expect(asked(fetchMock)).toBe(0)

    await userEvent.click(nickname)
    expect(nickname).toHaveAttribute('aria-expanded', 'true')
    expect(await header().findByRole('link', { name: '4 알림 받는 제품' })).toBeInTheDocument()
    expect(links().slice(-7)).toEqual([
      ['4 알림 받는 제품', '/wishlist'],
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
    expect(await header().findByRole('link', { name: '– 알림 받는 제품' })).toHaveAttribute('href', '/wishlist')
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

  it('휴대폰 메뉴에는 숫자, 홈까지 네 메뉴, 관리자, 화면 전환, 로그아웃이 있다', async () => {
    renderApp('/', as('ADMIN'))
    expect(await header().findByRole('link', { name: '관리자 화면' })).toHaveAttribute('href', '/admin/inquiries') // 넓은 화면의 것
    await userEvent.click(screen.getByRole('button', { name: '전체 메뉴' }))
    await header().findByRole('link', { name: '4 알림 받는 제품' })
    expect(links().slice(-11).map(([text]) => text)).toEqual([
      '내 정보', '4 알림 받는 제품', '2 지금 재고 있음', '12 내 글', '0 내 댓글',
      '내 문의', '홈', '뉴스', '커뮤니티', '관리자 화면', '로그아웃',
    ])
    expect(header().getByRole('link', { name: '홈' })).toHaveAttribute('aria-current', 'page')
    expect(header().getAllByRole('button', { name: '어두운 화면으로' })).toHaveLength(2)
  })

  it('비로그인의 휴대폰 메뉴에는 숫자와 로그아웃이 없고, 숫자와 새 답변을 받지 않는다', async () => {
    const fetchMock = renderApp('/', { ...homeRoutes })
    expect(await header().findByRole('link', { name: '로그인' })).toHaveAttribute('href', '/login')
    await userEvent.click(screen.getByRole('button', { name: '전체 메뉴' }))
    expect(links().slice(-3).map(([text]) => text)).toEqual(['홈', '뉴스', '커뮤니티'])
    expect(header().queryByRole('link', { name: '로그아웃' })).not.toBeInTheDocument()
    expect(asked(fetchMock)).toBe(0)
    expect(fetchMock.mock.calls.filter(([url]) => url.includes('/inquiries'))).toHaveLength(0)
  })
})
