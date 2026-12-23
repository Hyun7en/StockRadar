import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

const minutesAgo = (n: number) => {
  // 서버 LocalDateTime처럼 시간대 표시 없이 보는 사람의 시간으로 쓴다
  const at = new Date(Date.now() - n * 60_000)
  return new Date(at.getTime() - at.getTimezoneOffset() * 60_000).toISOString().slice(0, 19)
}

const product = (id: number, extra = {}) => ({
  productStoreId: id, productId: id, productName: `지포스 RTX 5070 ${id}`, availability: 1, stale: false, price: 912000,
  lastUpdated: minutesAgo(1), productUrl: `https://x/${id}`, storeName: '예시몰 A', ...extra,
})
const board = (id: number, extra = {}) => ({
  boardId: id, boardTitle: `글 ${id}`, nickname: '글쓴이', guest: false, content: '', createdAt: minutesAgo(180), updatedAt: null,
  viewCount: 1, commentCount: 0, mine: false, ...extra,
})
const week = (value: number | null) => Array<number | null>(7).fill(value)

const routes = (extra: Routes = {}): Routes => ({
  'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }),
  'GET /api/v1/restocks': ok({
    restocks: [
      { product: product(1), restockedAt: minutesAgo(12), dailyStock: [...week(0), ...week(100)] },
      { product: product(2, { availability: 0 }), restockedAt: minutesAgo(60 * 50), dailyStock: [...week(null), 0, 0, 0, 0, 0, 30, 1] },
    ],
    available: [],
  }),
  'GET /api/v1/product-models': ok([
    { slug: 'rtx3050', displayName: 'RTX 3050', inStockCount: 0, lowestPrice: null },
    { slug: 'rtx5070', displayName: 'RTX 5070', inStockCount: 3, lowestPrice: 912000 },
  ]),
  'GET /api/v1/boards?page=0': ok({ content: [1, 2, 3, 4, 5, 6].map((id) => board(id, { commentCount: id === 1 ? 2 : 0 })), number: 0, totalPages: 1, totalElements: 6 }),
  ...extra,
})

const section = async (name: string) => within((await screen.findByRole('heading', { name })).closest('section')!)

describe('홈 (#235)', () => {
  it('다시 들어온 상품을 재고 띠, 지난 시간, 가격과 함께 보여 준다', async () => {
    renderApp('/', routes())
    expect(screen.getByRole('heading', { level: 1 })).toHaveTextContent('품절된 그래픽카드가 다시 들어오면 알려 드립니다')
    const [first, second] = await (await section('최근 다시 들어온 상품')).findAllByRole('listitem')

    expect(first).toHaveTextContent('지포스 RTX 5070 1 예시몰 A12분 전')
    expect(first).toHaveTextContent('재고 있음₩912,000')
    expect(within(first).getByRole('img', { name: '최근 14일 중 7일 재고 있음, 지금 재고 있음' })).toBeInTheDocument()
    // 들어왔다가 다시 빠진 상품. 기록 전인 날은 세지 않는다
    expect(second).toHaveTextContent('2일 전')
    expect(second).toHaveTextContent('다시 품절')
    expect(within(second).getByRole('img', { name: '기록이 있는 7일 중 2일 재고 있음, 지금 다시 품절' })).toBeInTheDocument()
  })

  it('재입고가 없으면 지금 살 수 있는 상품을 보여 준다', async () => {
    renderApp('/', routes({
      'GET /api/v1/restocks': ok({ restocks: [], available: [{ product: product(3), restockedAt: null, dailyStock: [...week(100), ...week(100)] }] }),
    }))
    const list = await section('지금 살 수 있는 상품')
    expect(list.getByText('최근 14일 동안 다시 들어온 상품이 없습니다.')).toBeInTheDocument()
    expect(list.getByRole('listitem')).toHaveTextContent('지포스 RTX 5070 3')
    expect(screen.queryByText('최근 다시 들어온 상품')).not.toBeInTheDocument()
  })

  it('살 수 있는 상품도 없으면 그렇게 알린다', async () => {
    renderApp('/', routes({ 'GET /api/v1/restocks': ok({ restocks: [], available: [] }) }))
    expect(await screen.findByText(/지금 재고가 있는 상품도 없습니다/)).toBeInTheDocument()
  })

  it('모델마다 재고 수와 최저가, 새 글 5개를 보여 준다', async () => {
    renderApp('/', routes())
    const models = await (await section('모델별 지금')).findAllByRole('listitem')
    expect(models.map((li) => li.textContent)).toEqual(['RTX 3050품절', 'RTX 5070재고 3개₩912,000~'])
    expect(within(models[1]).getByRole('link')).toHaveAttribute('href', '/products/rtx5070')

    const posts = await (await section('커뮤니티 새 글')).findAllByRole('listitem')
    expect(posts).toHaveLength(5)
    expect(posts[0]).toHaveTextContent('글 1[2]글쓴이3시간 전')
  })

  it('한 칸을 못 불러와도 나머지는 보인다', async () => {
    renderApp('/', routes({ 'GET /api/v1/restocks': fail(500, 'ERR-000', '불러오지 못했습니다.') }))
    expect(await screen.findByRole('alert')).toHaveTextContent('불러오지 못했습니다.')
    expect(await screen.findByRole('link', { name: 'RTX 5070' })).toBeInTheDocument()
  })

  it('비로그인으로 알림 받기를 누르면 로그인 화면으로 간다', async () => {
    renderApp('/', routes())
    await screen.findByRole('link', { name: '로그인' })
    await userEvent.click((await screen.findAllByRole('button', { name: '알림 받기' }))[0])
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
  })

  it('5분마다 바뀌는 체험 상품은 공개 사이트에서만 안내한다', async () => {
    renderApp('/', routes())
    await section('모델별 지금')
    expect(screen.queryByText(/5분마다/)).not.toBeInTheDocument()

    vi.stubEnv('PROD', true)
    renderApp('/', routes())
    expect(await screen.findByRole('link', { name: '5분마다 재고가 바뀌는 상품' })).toHaveAttribute('href', '/products/rtx5060')
  })
})
