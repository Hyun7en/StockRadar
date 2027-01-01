import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { formatDay } from '../api/boards'
import type { News } from '../api/news'
import { model } from '../test/home'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => vi.unstubAllGlobals())

const news = (newsId: number, over: Partial<News> = {}): News => ({
  newsId, url: `https://example.com/${newsId}`, title: `기사${newsId}`, source: '예시 매체 A', category: 'NEWS', summary: `소개${newsId}`,
  model: null, modelName: null, publishedOn: '2026-12-24', points: [], featured: false, createdAt: '2026-12-25T09:00:00', ...over,
})
const page = (content: unknown[], number = 0, totalPages = 1, totalElements = content.length) => ({
  content, number, size: 10, totalPages, totalElements, first: number === 0, last: number >= totalPages - 1,
})
const guest: Routes = { 'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }) }
const asAdmin: Routes = { 'GET /api/v1/auth/me': ok({ memberId: 'admin@test.com', role: 'ADMIN' }) }
const big = news(9, { title: '큰 기사', category: 'GUIDE', featured: true })
const list = async () => within(await screen.findByRole('list', { name: '뉴스' }))

describe('테크 뉴스 (#271)', () => {
  it('기사가 나온 날짜는 올해면 월과 일, 아니면 연도까지 보여 준다', () => {
    expect(formatDay('2026-12-31', 2026)).toBe('12월 31일')
    expect(formatDay('2025-01-05', 2026)).toBe('2025년 1월 5일')
  })

  it.each([
    [['성능 차이', '권장 파워'], '이 기사에서 볼 수 있는 것성능 차이권장 파워'],
    [[], '소개9'],
  ])('큰 칸은 볼 수 있는 것을 줄로 보여 주고, 적지 않았으면 소개를 보여 준다: %j', async (points, text) => {
    renderApp('/news', { ...guest, 'GET /api/v1/news?page=0': ok({ featured: { ...big, points, publishedOn: '2020-03-02' }, news: page([news(1)]) }) })
    expect(await screen.findByRole('article')).toHaveTextContent(`가이드큰 기사${text}원문 보기 (새 탭)예시 매체 A, 2020년 3월 2일`)
  })

  it('관련 모델의 지금 최저가와 재고를 보여 주고, 누르면 그 모델의 제품 목록으로 간다', async () => {
    renderApp('/news', {
      ...guest,
      'GET /api/v1/news?page=0': ok({
        featured: null,
        news: page([
          news(4, { model: 'rtx5070', modelName: 'RTX 5070' }), news(3, { model: 'rtx5080', modelName: 'RTX 5080' }),
          // 추적 모델에서 빠졌으면 갈 곳이 없다
          news(2, { model: 'gtx1080' }), news(1),
        ]),
      }),
      'GET /api/v1/product-models': ok([model('rtx5070', 'RTX 5070', { lowestPrice: 841_000, inStockCount: 4 }), model('rtx5080', 'RTX 5080', { lowestPrice: null, inStockCount: 0 })]),
    })
    const cards = (await list()).getAllByRole('listitem')
    await waitFor(() => expect(cards[0]).toHaveTextContent('RTX 5070₩841,000부터재고 4개'))
    expect(within(cards[0]).getByRole('link', { name: /^RTX 5070/ })).toHaveAttribute('href', '/products/rtx5070')
    expect(cards[1]).toHaveTextContent('RTX 5080품절')
    for (const card of cards.slice(2)) expect(within(card).getAllByRole('link')).toHaveLength(1)
  })

  it('큰 칸에도 관련 모델의 지금 최저가와 재고를 보여 주고, 관련 모델이 없으면 두지 않는다 (#387)', async () => {
    let featured = { ...big, model: 'rtx5070', modelName: 'RTX 5070' as string | null }
    renderApp('/news', {
      ...guest,
      'GET /api/v1/news?page=0': () => ok({ featured, news: page([]) }),
      'GET /api/v1/news?page=0&category=AI': () => ok({ featured, news: page([]) }),
      'GET /api/v1/product-models': ok([model('rtx5070', 'RTX 5070', { lowestPrice: 841_000, inStockCount: 4 })]),
    })
    const card = await screen.findByRole('article')
    await waitFor(() => expect(card).toHaveTextContent('RTX 5070₩841,000부터재고 4개'))
    const row = within(card).getByRole('link', { name: /^RTX 5070/ })
    expect(row).toHaveAttribute('href', '/products/rtx5070')
    expect(row.parentElement!.closest('a')).toBeNull()

    featured = { ...big, model: 'gtx1080', modelName: null } // 추적 모델에서 빠졌다
    await userEvent.click(screen.getByRole('button', { name: 'AI' }))
    await waitFor(() => expect(within(screen.getByRole('article')).getAllByRole('link')).toHaveLength(1))
  })

  it('큰 칸과 목록을 보여 주고, 링크는 기사로 새 탭에서 연다', async () => {
    renderApp('/news', { ...guest, 'GET /api/v1/news?page=0': ok({ featured: big, news: page([news(3), news(2)]) }) })

    const card = within(await screen.findByRole('article'))
    expect(card.getByRole('heading', { name: '큰 기사' })).toBeInTheDocument()
    const original = card.getByRole('link', { name: /^원문 보기 ?\(새 탭\)$/ })
    expect(original).toHaveAttribute('href', 'https://example.com/9')
    const rows = (await list()).getAllByRole('listitem')
    expect(rows).toHaveLength(2)
    expect(rows[0]).toHaveTextContent('소식')
    expect(rows[0]).toHaveTextContent('소개3')
    expect(rows[0]).toHaveTextContent('예시 매체 A')
    for (const link of [original, within(rows[0]).getByRole('link', { name: /^기사3 ?\(새 탭\)$/ })]) {
      expect(link).toHaveAttribute('target', '_blank')
      expect(link).toHaveAttribute('rel', 'noopener')
    }
    expect(screen.getByRole('link', { name: '뉴스' })).toHaveAttribute('aria-current', 'page')
  })

  it('분류를 고르면 첫 쪽부터 보여 주고, 큰 칸은 그대로다', async () => {
    renderApp('/news?page=1', {
      ...guest,
      'GET /api/v1/news?page=0': ok({ featured: big, news: page([news(8)], 0, 2, 11) }),
      'GET /api/v1/news?page=1': ok({ featured: big, news: page([news(1)], 1, 2, 11) }),
      'GET /api/v1/news?page=0&category=AI': ok({ featured: big, news: page([]) }),
    })
    expect(await (await list()).findByText('소개1')).toBeInTheDocument()
    const card = screen.getByRole('article')

    await userEvent.click(screen.getByRole('button', { name: 'AI' }))
    expect(await screen.findByText('이 분류에는 다른 뉴스가 없습니다.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'AI' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByRole('article')).toBe(card)

    await userEvent.click(screen.getByRole('button', { name: '전체' }))
    expect(await (await list()).findByText('소개8')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '2' }))
    expect(await (await list()).findByText('소개1')).toBeInTheDocument()
  })

  it('고른 분류를 못 불러와도 큰 칸은 남아 분류 버튼이 움직이지 않는다', async () => {
    renderApp('/news', {
      ...guest,
      'GET /api/v1/news?page=0': ok({ featured: big, news: page([news(3)]) }),
      'GET /api/v1/news?page=0&category=AI': fail(500, 'ERR-005', '뉴스를 불러오지 못했습니다.'),
    })
    await list()
    await userEvent.click(screen.getByRole('button', { name: 'AI' }))
    // 5xx는 두 번 더 시도한 뒤에 실패로 본다
    expect(await screen.findByRole('alert', undefined, { timeout: 5000 })).toHaveTextContent('뉴스를 불러오지 못했습니다.')
    expect(screen.getByRole('article')).toHaveTextContent('큰 기사')
  })

  it.each(['/news', '/news?category=AI'])('뉴스가 하나도 없으면 없다고만 한다: %s', async (path) => {
    const none = ok({ featured: null, news: page([]) })
    renderApp(path, { ...guest, 'GET /api/v1/news?page=0': none, 'GET /api/v1/news?page=0&category=AI': none })
    expect(await screen.findByText('아직 올라온 뉴스가 없습니다.')).toBeInTheDocument()
    expect(screen.queryByRole('article')).not.toBeInTheDocument()
    expect(screen.queryByRole('group', { name: '분류' })).not.toBeInTheDocument()
  })

  it('큰 칸만 있으면 다른 뉴스가 없다고 하고, 큰 칸이 없으면 목록만 보여 준다', async () => {
    renderApp('/news?category=NOPE', {
      ...guest,
      'GET /api/v1/news?page=0': ok({ featured: big, news: page([]) }),
      'GET /api/v1/news?page=0&category=NEWS': ok({ featured: null, news: page([news(1)]) }),
    })
    expect(await screen.findByText('아직 다른 뉴스가 없습니다.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '소식' }))
    await list()
    expect(screen.queryByRole('article')).not.toBeInTheDocument()
  })

  it('불러오지 못하면 이유를 보여 준다', async () => {
    renderApp('/news', { ...guest, 'GET /api/v1/news?page=0': fail(400, 'ERR-001', '잘못된 요청입니다.') })
    expect(await screen.findByRole('alert')).toHaveTextContent('잘못된 요청입니다.')
  })
})

describe('뉴스 관리 (#271)', () => {
  /** 올리고 지우면 목록이 바뀌는 서버 */
  const server = (posted: News[]) => {
    const all = () => [...posted].sort((a, b) => b.newsId - a.newsId)
    const routes: Routes = {
      ...asAdmin,
      'GET /api/v1/product-models': ok([model('rtx5080', 'RTX 5080'), model('rtx5070', 'RTX 5070')]),
      'GET /api/v1/admin/news?page=0': () => ok(page(all())),
      'GET /api/v1/news?page=0': () => ok({ featured: null, news: page(all()) }),
      'POST /api/v1/admin/news': (init) => {
        const added = news(100 + posted.length, JSON.parse(init!.body as string))
        posted.push(added)
        return { status: 201, body: { success: true, data: added } }
      },
    }
    return routes
  }
  const fill = async (over: { url?: string } = {}) => {
    await userEvent.type(await screen.findByLabelText('기사 주소'), over.url ?? 'https://example.com/new')
    await userEvent.type(screen.getByLabelText('제목'), '새 기사')
    await userEvent.selectOptions(screen.getByLabelText('분류'), '가이드')
    await userEvent.type(screen.getByLabelText('매체 이름'), '예시 매체 B')
    await userEvent.type(screen.getByLabelText('기사가 나온 날짜'), '2026-12-24')
    await userEvent.type(screen.getByLabelText('한 줄 소개'), '직접 쓴 소개')
  }
  const posts = (fetchMock: ReturnType<typeof renderApp>, method = 'POST') => fetchMock.mock.calls.filter(([, init]) => init?.method === method)

  it.each([
    ['회원', { memberId: 'user1@test.com', role: 'MEMBER' }, '여기는 관리자만 들어올 수 있어요'],
    ['비로그인', { memberId: null, role: 'GUEST' }, '로그인'],
  ])('%s은 볼 수 없고 API도 부르지 않는다', async (_, me, text) => {
    const fetchMock = renderApp('/admin/news', { 'GET /api/v1/auth/me': ok(me) })
    expect((await screen.findAllByText(text)).length).toBeGreaterThan(0)
    expect(screen.queryByRole('form', { name: '뉴스 올리기' })).not.toBeInTheDocument()
    expect(fetchMock.mock.calls.filter(([url]) => url.includes('/admin/'))).toHaveLength(0)
  })

  it('올리면 칸을 비우고 목록과 뉴스 화면에 바로 나온다', async () => {
    const fetchMock = renderApp('/admin/news', server([news(1)]))
    expect(await screen.findByRole('heading', { name: '올린 뉴스 1개' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '뉴스', current: 'page' })).toHaveAttribute('href', '/admin/news')
    await fill()
    await userEvent.selectOptions(screen.getByLabelText('관련 모델'), 'RTX 5070')
    await userEvent.type(screen.getByLabelText('이 기사에서 볼 수 있는 것'), '첫 줄{enter}{enter} 둘째 줄 ')
    await userEvent.click(screen.getByLabelText('뉴스 맨 위에 크게 보이기'))
    await userEvent.click(screen.getByRole('button', { name: '올리기' }))

    expect(await screen.findByText('올렸습니다.')).toBeInTheDocument()
    expect(JSON.parse(posts(fetchMock)[0][1]!.body as string)).toEqual({
      url: 'https://example.com/new', title: '새 기사', source: '예시 매체 B', category: 'GUIDE', summary: '직접 쓴 소개',
      model: 'rtx5070', publishedOn: '2026-12-24', points: ['첫 줄', '둘째 줄'], featured: true,
    })
    for (const label of ['기사 주소', '제목', '매체 이름', '기사가 나온 날짜', '관련 모델', '한 줄 소개', '이 기사에서 볼 수 있는 것']) expect(screen.getByLabelText(label)).toHaveValue('')
    expect(screen.getByLabelText('뉴스 맨 위에 크게 보이기')).not.toBeChecked()
    expect(screen.getByLabelText('기사 주소')).toHaveFocus()
    expect(await screen.findByRole('heading', { name: '올린 뉴스 2개' })).toBeInTheDocument()
    const rows = within(screen.getByRole('list', { name: '올린 뉴스' })).getAllByRole('listitem')
    expect(rows[0]).toHaveTextContent('새 기사')
    expect(rows[0]).toHaveTextContent('크게 보이는 중')
    expect(rows[1]).not.toHaveTextContent('크게 보이는 중')

    await userEvent.click(within(screen.getByRole('navigation', { name: '메뉴' })).getByRole('link', { name: '뉴스' }))
    expect(await (await list()).findByText('직접 쓴 소개')).toBeInTheDocument()
  })

  it('보내는 동안 잠그고, 실패하면 쓴 내용이 남고 이유가 보인다', async () => {
    const fetchMock = renderApp('/admin/news', {
      ...server([]), 'POST /api/v1/admin/news': fail(409, 'ERR-045', '이미 올린 기사 주소입니다.'),
    })
    expect(await screen.findByText('아직 올린 뉴스가 없습니다.')).toBeInTheDocument()
    await fill()
    const reply = fetchMock.getMockImplementation()!
    let release = () => {}
    const held = new Promise<void>((resolve) => (release = resolve))
    fetchMock.mockImplementation(async (url, init) => {
      if (init?.method === 'POST') await held
      return reply(url, init)
    })
    const submit = screen.getByRole('button', { name: '올리기' })
    await userEvent.click(submit)
    await waitFor(() => expect(submit).toBeDisabled())
    expect(screen.getByLabelText('제목')).toBeDisabled()
    await userEvent.click(submit)
    release()

    expect(await screen.findByRole('alert')).toHaveTextContent('이미 올린 기사 주소입니다.')
    expect(posts(fetchMock)).toHaveLength(1)
    expect(screen.getByLabelText('기사 주소')).toHaveValue('https://example.com/new')
    expect(screen.getByLabelText('한 줄 소개')).toHaveValue('직접 쓴 소개')
    expect(submit).toBeEnabled()
    expect(submit).toHaveFocus()
  })

  it('http가 아닌 주소는 보내지 않는다', async () => {
    const fetchMock = renderApp('/admin/news', server([]))
    await fill({ url: 'javascript:alert(1)' })
    expect(screen.getByLabelText('기사 주소')).toBeInvalid()
    await userEvent.click(screen.getByRole('button', { name: '올리기' }))
    expect(posts(fetchMock)).toHaveLength(0)
  })

  it.each([
    ['1{enter}2{enter}3{enter}4', '세 줄까지 쓸 수 있습니다.'],
    [`1{enter}${'가'.repeat(61)}`, '2번째 줄이 60자를 넘습니다.'],
  ])('볼 수 있는 것이 너무 많거나 길면 보내기 전에 알린다: %s', async (points, message) => {
    const fetchMock = renderApp('/admin/news', server([]))
    await fill()
    const field = screen.getByLabelText<HTMLTextAreaElement>('이 기사에서 볼 수 있는 것')
    await userEvent.type(field, points)
    expect(field.validationMessage).toBe(message)
    await userEvent.click(screen.getByRole('button', { name: '올리기' }))
    expect(posts(fetchMock)).toHaveLength(0)

    await userEvent.clear(field)
    expect(field).toBeValid()
  })

  /** 고치기와 크게 보이기까지 되는 서버 */
  const editable = (posted: News[]): Routes => ({
    ...server(posted),
    ...Object.fromEntries(
      posted.flatMap((n) => [
        [
          `PUT /api/v1/admin/news/${n.newsId}`,
          (init?: RequestInit) => {
            Object.assign(n, JSON.parse(init!.body as string))
            return ok(null)
          },
        ],
        [
          `PUT /api/v1/admin/news/${n.newsId}/featured`,
          (init?: RequestInit) => {
            const { featured } = JSON.parse(init!.body as string) as { featured: boolean }
            posted.forEach((other) => (other.featured = other === n ? featured : other.featured && !featured))
            return ok(null)
          },
        ],
      ]),
    ),
  })
  const row = (text: string) => within(within(screen.getByRole('list', { name: '올린 뉴스' })).getByRole('link', { name: new RegExp(`^${text}`) }).closest('li')!)

  it('고치기는 지금 값으로 펼치고, 저장하면 초점이 고치기로 돌아온다. 크게 보이는 것은 그대로다', async () => {
    const posted = [news(1, { featured: true, model: 'rtx5070', modelName: 'RTX 5070', points: ['하나', '둘'] })]
    const fetchMock = renderApp('/admin/news', editable(posted))
    const button = await screen.findByRole('button', { name: '기사1 고치기' })
    expect(button).toHaveAttribute('aria-expanded', 'false')
    await userEvent.click(button)

    const form = within(screen.getByRole('form', { name: '뉴스 고치기' }))
    expect(form.getByLabelText('기사 주소')).toHaveFocus()
    expect(form.getByLabelText('제목')).toHaveValue('기사1')
    expect(form.getByLabelText('기사가 나온 날짜')).toHaveValue('2026-12-24')
    expect(form.getByLabelText('관련 모델')).toHaveValue('rtx5070')
    expect(form.getByLabelText('이 기사에서 볼 수 있는 것')).toHaveValue('하나\n둘')
    expect(form.queryByRole('checkbox')).not.toBeInTheDocument()

    await userEvent.clear(form.getByLabelText('제목'))
    await userEvent.type(form.getByLabelText('제목'), '고친 제목')
    await userEvent.selectOptions(form.getByLabelText('관련 모델'), '없음')
    await userEvent.click(form.getByRole('button', { name: '저장' }))

    expect(await screen.findByText('고쳤습니다.')).toBeInTheDocument()
    expect(JSON.parse(posts(fetchMock, 'PUT')[0][1]!.body as string)).toEqual({
      url: 'https://example.com/1', title: '고친 제목', source: '예시 매체 A', category: 'NEWS', summary: '소개1',
      model: '', publishedOn: '2026-12-24', points: ['하나', '둘'], featured: true,
    })
    expect(screen.queryByRole('form', { name: '뉴스 고치기' })).not.toBeInTheDocument()
    expect(await screen.findByRole('button', { name: '고친 제목 고치기' })).toHaveFocus()
  })

  it('한 번에 하나만 펼치고, 취소하면 바꾸지 않고 초점이 고치기로 돌아온다', async () => {
    const fetchMock = renderApp('/admin/news', editable([news(1), news(2)]))
    await userEvent.click(await screen.findByRole('button', { name: '기사2 고치기' }))
    await userEvent.click(screen.getByRole('button', { name: '기사1 고치기' }))
    const form = within(screen.getByRole('form', { name: '뉴스 고치기' }))
    expect(form.getByLabelText('제목')).toHaveValue('기사1')

    await userEvent.type(form.getByLabelText('제목'), '아님')
    await userEvent.click(form.getByRole('button', { name: '취소' }))
    expect(screen.queryByRole('form', { name: '뉴스 고치기' })).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: '기사1 고치기' })).toHaveFocus()
    expect(posts(fetchMock, 'PUT')).toHaveLength(0)
  })

  it('고치지 못하면 이유를 보여 주고 쓴 값이 남는다. 이미 지운 뉴스면 칸을 닫고 알린다', async () => {
    const posted = [news(1)]
    let reply = fail(409, 'ERR-045', '이미 올린 기사 주소입니다.')
    renderApp('/admin/news', { ...editable(posted), 'PUT /api/v1/admin/news/1': () => reply })
    await userEvent.click(await screen.findByRole('button', { name: '기사1 고치기' }))
    const form = within(screen.getByRole('form', { name: '뉴스 고치기' }))
    await userEvent.type(form.getByLabelText('기사 주소'), '23')
    await userEvent.click(form.getByRole('button', { name: '저장' }))
    expect(await form.findByRole('alert')).toHaveTextContent('이미 올린 기사 주소입니다.')
    expect(form.getByLabelText('기사 주소')).toHaveValue('https://example.com/123')
    expect(form.getByRole('button', { name: '저장' })).toHaveFocus()

    reply = fail(404, 'ERR-044', '이미 지운 뉴스입니다.')
    posted.pop()
    await userEvent.click(form.getByRole('button', { name: '저장' }))
    expect(await screen.findByText('아직 올린 뉴스가 없습니다.')).toBeInTheDocument()
    expect(screen.getByRole('status')).toHaveTextContent('이미 지운 뉴스입니다.')
    expect(screen.getByRole('heading', { name: '올린 뉴스 0개' })).toHaveFocus()
  })

  it('크게 보이기는 누르면 바로 바뀌고 하나만 남는다', async () => {
    renderApp('/admin/news', editable([news(1, { featured: true }), news(2)]))
    const button = await screen.findByRole('button', { name: '기사2 크게 보이기' })
    await userEvent.click(button)

    expect(await row('기사2').findByText('크게 보이는 중')).toBeInTheDocument()
    expect(screen.getByText('뉴스 맨 위에 크게 보입니다.')).toBeInTheDocument()
    expect(row('기사1').queryByText('크게 보이는 중')).not.toBeInTheDocument()
    expect(button).toHaveAccessibleName('기사2 크게 보이기 끄기')
    expect(button).toHaveFocus()

    await userEvent.click(button)
    expect(await screen.findByText('크게 보이기를 껐습니다.')).toBeInTheDocument()
    await waitFor(() => expect(screen.queryByText('크게 보이는 중')).not.toBeInTheDocument())
  })

  it('크게 보이기를 바꾸지 못하면 그 줄에 이유를 보여 준다', async () => {
    renderApp('/admin/news', { ...editable([news(1)]), 'PUT /api/v1/admin/news/1/featured': fail(500, 'ERR-005', '서버 오류입니다.') })
    await userEvent.click(await screen.findByRole('button', { name: '기사1 크게 보이기' }))
    await waitFor(() => expect(row('기사1').getByRole('alert')).toHaveTextContent('서버 오류입니다.'))
  })

  it('한 번 묻고 지우면 목록에서 사라진다. 취소하면 그대로다', async () => {
    const posted = [news(1), news(2)]
    renderApp('/admin/news', {
      ...server(posted),
      'DELETE /api/v1/admin/news/2': () => {
        posted.splice(1, 1)
        return ok(null)
      },
    })
    const button = await screen.findByRole('button', { name: '기사2 지우기' })
    await userEvent.click(button)
    const dialog = () => within(screen.getByRole('dialog', { name: '뉴스 삭제' }))
    expect(dialog().getByText('이 뉴스를 지울까요? 되돌릴 수 없습니다.')).toBeInTheDocument()
    await userEvent.click(dialog().getByRole('button', { name: '취소' }))
    expect(posted).toHaveLength(2)

    await userEvent.click(button)
    await userEvent.click(dialog().getByRole('button', { name: '지우기' }))
    expect(await screen.findByText('지웠습니다.')).toBeInTheDocument()
    const heading = await screen.findByRole('heading', { name: '올린 뉴스 1개' })
    expect(heading).toHaveFocus()
    expect(screen.queryByText('기사2')).not.toBeInTheDocument()
  })

  it('다른 창에서 먼저 지웠으면 알리고 목록을 다시 받는다', async () => {
    const posted = [news(1)]
    renderApp('/admin/news', {
      ...server(posted),
      'DELETE /api/v1/admin/news/1': () => {
        posted.pop()
        return fail(404, 'ERR-044', '이미 지운 뉴스입니다.')
      },
    })
    await userEvent.click(await screen.findByRole('button', { name: '기사1 지우기' }))
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '지우기' }))
    expect(await screen.findByText('이미 지운 뉴스입니다.')).toBeInTheDocument()
    expect(await screen.findByText('아직 올린 뉴스가 없습니다.')).toBeInTheDocument()
  })

  it('마지막 쪽의 뉴스를 모두 지우면 앞쪽을 보여 준다', async () => {
    const posted = Array.from({ length: 11 }, (_, i) => news(i + 1))
    renderApp('/admin/news?page=1', {
      ...server(posted),
      'GET /api/v1/admin/news?page=0': () => ok(page(posted.slice(-10), 0, Math.ceil(posted.length / 10), posted.length)),
      'GET /api/v1/admin/news?page=1': () => ok(page(posted.length > 10 ? [posted[0]] : [], 1, Math.ceil(posted.length / 10), posted.length)),
      'DELETE /api/v1/admin/news/1': () => {
        posted.shift()
        return ok(null)
      },
    })
    await userEvent.click(await screen.findByRole('button', { name: '기사1 지우기' }))
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '지우기' }))
    expect(await screen.findByRole('button', { name: '기사11 지우기' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '올린 뉴스 10개' })).toBeInTheDocument()
  })
})
