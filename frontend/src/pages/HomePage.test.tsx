import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { boardPage, homeRoutes, item, model, product, trend } from '../test/home'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => {
  vi.unstubAllGlobals()
  localStorage.clear() // 안내 배너의 차례 (#365)
})

const open = (extra: Routes = {}) => renderApp('/', { ...homeRoutes, ...extra })
const restocks = (restocked: unknown[], available: unknown[] = []) => ({ 'GET /api/v1/restocks': ok({ restocks: restocked, available }) })
/** 제목이 있는 칸 */
const section = async (title: string | RegExp) => within((await screen.findByRole('heading', { name: title })).closest('section')!)
const minutesAgo = (minutes: number) => {
  const d = new Date(Date.now() - minutes * 60_000)
  return new Date(d.getTime() - d.getTimezoneOffset() * 60_000).toISOString().slice(0, 19)
}

const soldOutAgain = item(product(1, 'RTX 5060 듀얼팬', { availability: 0 }), minutesAgo(5), [...Array(13).fill(0), 20])
const back = item(product(2, 'RTX 5070 화이트', { price: 951_000 }), minutesAgo(12), [null, null, ...Array(4).fill(0), ...Array(8).fill(100)])

it('배너에는 가장 최근에 다시 들어왔고 지금도 재고가 있는 제품이 나온다', async () => {
  open(restocks([soldOutAgain, back]))

  const hero = await section(/기다리던 그래픽카드/)
  expect(await hero.findByText('RTX 5070 화이트')).toBeInTheDocument()
  expect(hero.getByText('12분 전에 다시 들어왔어요')).toBeInTheDocument()
  expect(hero.getByText('₩951,000')).toBeInTheDocument()
  expect(hero.getByRole('link', { name: 'RTX 5070 화이트' })).toHaveAttribute('href', '/product-stores/2')
  expect(hero.getByRole('link', { name: '판매처에서 보기' })).toHaveAttribute('href', 'https://shop/2')
  expect(hero.getByRole('img', { name: '기록이 있는 12일 중 8일 재고 있음, 지금 재고 있음' })).toBeInTheDocument()
})

it('들어온 지 1분이 안 됐으면 "방금 다시 들어왔어요"라고 한다', async () => {
  open(restocks([{ ...back, restockedAt: minutesAgo(0) }]))
  const hero = await section(/기다리던 그래픽카드/)
  expect(await hero.findByText('방금 다시 들어왔어요')).toBeInTheDocument()
})

it('다시 들어온 제품이 모두 품절이면 지금 살 수 있는 제품을, 그것도 없으면 제품 보기만 보여 준다', async () => {
  open(restocks([soldOutAgain], [item(product(3, 'RTX 3050 미니'))]))
  const hero = await section(/기다리던 그래픽카드/)
  expect(await hero.findByText('RTX 3050 미니')).toBeInTheDocument()
  expect(hero.getByText('지금 살 수 있어요')).toBeInTheDocument()
  expect(hero.queryByRole('link', { name: '제품 보기' })).not.toBeInTheDocument()
})

it('제품이 하나도 없으면 칸마다 없다고 알린다', async () => {
  open()

  expect(await screen.findByText('최근 14일 동안 다시 들어온 제품이 없습니다.')).toBeInTheDocument()
  expect(screen.getByText(/지금 재고가 있는 제품이 없습니다\./)).toBeInTheDocument()
  expect(await screen.findByText('아직 게시글이 없습니다.')).toBeInTheDocument()
  expect(screen.getByRole('link', { name: '제품 보기' })).toHaveAttribute('href', '/products')
  expect(screen.getByRole('link', { name: 'AI용 그래픽카드 고르기' })).toHaveAttribute('href', '/ai')
  expect(screen.queryByRole('button', { name: '알림 받기' })).not.toBeInTheDocument()
})

it('모델이 4개 이하면 넘기는 버튼이 없고, 품절인 모델과 시세가 없는 모델도 보여 준다', async () => {
  open({
    'GET /api/v1/product-models': ok([
      model('rtx5070', 'RTX 5070', { inStockCount: 3, lowestPrice: 910_000 }),
      model('rtx5060', 'RTX 5060', { inStockCount: 0, lowestPrice: null }),
    ]),
    'GET /api/v1/product-models/price-trends': ok([
      trend('rtx5070'),
      trend('rtx5060', { lowestPrice: null, highestPrice: null, dailyLowestPrices: Array(30).fill(null) }),
    ]),
  })

  const card = await screen.findByRole('link', { name: /^RTX 5070/ })
  expect(card).toHaveAttribute('href', '/products/rtx5070')
  expect(card).toHaveTextContent('재고 3개')
  expect(card).toHaveTextContent('₩910,000부터')
  await waitFor(() => expect(card).toHaveTextContent('30일 최저 ₩880,000 최고 ₩950,000'))
  const soldOut = screen.getByRole('link', { name: /^RTX 5060/ })
  expect(soldOut).toHaveTextContent('모두 품절')
  expect(soldOut).toHaveTextContent('최근 30일 동안 재고가 없었습니다.')
  expect(screen.queryByRole('button', { name: '다음 모델' })).not.toBeInTheDocument()
})

it('제품이 하나도 없는 모델은 품절이 아니라 제품 없음이다 (#433)', async () => {
  open({ 'GET /api/v1/product-models': ok([model('rx9070', 'RX 9070', { productCount: 0, inStockCount: 0, lowestPrice: null })]) })

  const card = await screen.findByRole('link', { name: /^RX 9070/ })
  expect(card).toHaveTextContent('제품 없음')
  expect(card).not.toHaveTextContent('품절')
})

it('용량별 시세가 함께 와도 모델 전체의 시세를 보여 준다 (#288)', async () => {
  open({
    'GET /api/v1/product-models': ok([model('rtx5060ti', 'RTX 5060 Ti')]),
    'GET /api/v1/product-models/price-trends': ok([
      trend('rtx5060ti', { memoryGb: 16, lowestPrice: 690_000, highestPrice: 720_000 }),
      trend('rtx5060ti', { lowestPrice: 610_000, highestPrice: 650_000 }),
    ]),
  })

  const card = await screen.findByRole('link', { name: /^RTX 5060 Ti/ })
  await waitFor(() => expect(card).toHaveTextContent('30일 최저 ₩610,000 최고 ₩650,000'))
})

it('모델이 많으면 4개씩 넘기고, 처음과 끝에서는 버튼을 막는다', async () => {
  open({ 'GET /api/v1/product-models': ok(Array.from({ length: 9 }, (_, i) => model(`m${i + 1}`, `모델${i + 1}`))) })
  const shown = () => screen.getAllByRole('link', { name: /^모델\d/ }).map((a) => a.getAttribute('href'))

  const next = await screen.findByRole('button', { name: '다음 모델' })
  const previous = screen.getByRole('button', { name: '이전 모델' })
  expect(screen.getByText('1 / 3')).toBeInTheDocument()
  expect(previous).toBeDisabled()
  expect(shown()).toEqual(['/products/m1', '/products/m2', '/products/m3', '/products/m4'])

  await userEvent.click(next)
  await userEvent.click(next)
  expect(screen.getByText('3 / 3')).toBeInTheDocument()
  expect(next).toBeDisabled()
  expect(shown()).toEqual(['/products/m9'])
})

it('최근 다시 들어온 제품은 6개까지이고, 다시 품절된 것도 알려 준다', async () => {
  open(restocks([soldOutAgain, ...Array.from({ length: 7 }, (_, i) => item(product(10 + i, `제품${i}`), minutesAgo(60)))]))

  const list = await section('최근 다시 들어온 제품')
  await list.findByText('RTX 5060 듀얼팬')
  const rows = list.getAllByRole('listitem')
  expect(rows).toHaveLength(6)
  expect(rows[0]).toHaveTextContent('5분 전')
  expect(within(rows[0]).getByRole('link', { name: 'RTX 5060 듀얼팬' })).toHaveAttribute('href', '/product-stores/1')
  expect(within(rows[0]).getByText('다시 품절')).toBeInTheDocument()
  expect(within(rows[0]).getByRole('img', { name: '최근 14일 중 1일 재고 있음, 지금 다시 품절' })).toBeInTheDocument()
  expect(within(rows[1]).getByText('재고 있음')).toBeInTheDocument()
})

it('지금 살 수 있는 제품은 상세로 연결하고, 90일 중 가장 싼 것에만 표시한다', async () => {
  open(restocks([], [item(product(3, 'RTX 3050 미니'), null, undefined, true), item(product(4, 'RTX 5060 듀얼팬'))]))

  const list = await section('지금 살 수 있는 제품')
  expect(await list.findByRole('link', { name: 'RTX 3050 미니' })).toHaveAttribute('href', '/product-stores/3')
  const rows = list.getAllByRole('listitem')
  expect(within(rows[0]).getByText('90일 최저가')).toBeInTheDocument()
  expect(within(rows[1]).queryByText('90일 최저가')).not.toBeInTheDocument()
})

it('커뮤니티 새 글은 5개까지 보여 준다', async () => {
  open({
    'GET /api/v1/boards?page=0': ok(boardPage(Array.from({ length: 7 }, (_, i) => ({
      boardId: i + 1, boardTitle: `글${i + 1}`, category: 'QUESTION', nickname: '조립초보', guest: i === 0, commentCount: i === 0 ? 3 : 0, createdAt: minutesAgo(30),
    })))),
  })

  const posts = await section('커뮤니티 새 글')
  expect(await posts.findByRole('link', { name: '글1' })).toHaveAttribute('href', '/boards/1')
  const rows = posts.getAllByRole('listitem')
  expect(rows).toHaveLength(5)
  expect(rows[0]).toHaveTextContent('비회원')
  expect(rows[0]).toHaveTextContent('질문')
  expect(within(rows[0]).getByLabelText('댓글 3개')).toBeInTheDocument()
})

const popular = (count: number) =>
  ok(Array.from({ length: count }, (_, i) => ({
    boardId: i + 1, boardTitle: `인기${i + 1}`, category: 'REVIEW', nickname: '조립초보', guest: false, commentCount: 4, likeCount: 9 - i, createdAt: minutesAgo(30),
  })))

it('인기글이 3개부터는 새 글 대신 인기글을 보여 주고, 새 글은 받지 않는다 (#257)', async () => {
  const fetchMock = open({ 'GET /api/v1/boards/popular': popular(3) })

  const posts = await section('커뮤니티 인기글')
  const rows = posts.getAllByRole('listitem')
  expect(rows).toHaveLength(3)
  expect(rows[0]).toHaveTextContent('후기')
  expect(rows[0]).toHaveTextContent('추천 9')
  expect(within(rows[0]).getByRole('link', { name: '인기1' })).toHaveAttribute('href', '/boards/1')
  expect(within(rows[0]).getByLabelText('댓글 4개')).toBeInTheDocument()
  expect(screen.queryByText('커뮤니티 새 글')).not.toBeInTheDocument()
  expect(fetchMock.mock.calls.filter(([url]) => url === '/api/v1/boards?page=0')).toHaveLength(0)
})

it.each([['2개', popular(2)], ['받지 못함', fail(500, 'ERR-005', '서버 오류')]])('인기글이 적거나 없으면 새 글을 보여 준다: %s', async (_, reply) => {
  open({ 'GET /api/v1/boards/popular': reply })

  const posts = await section('커뮤니티 새 글')
  expect(await posts.findByText('아직 게시글이 없습니다.')).toBeInTheDocument()
  expect(screen.queryByText('커뮤니티 인기글')).not.toBeInTheDocument()
})

it('한 칸을 불러오지 못해도 나머지 칸은 보인다', async () => {
  open({
    'GET /api/v1/restocks': fail(500, 'ERR-500', '재입고를 불러오지 못했습니다.'),
    'GET /api/v1/product-models': ok([model('rtx5070', 'RTX 5070')]),
    'GET /api/v1/product-models/price-trends': { status: 500 },
  })

  const card = await screen.findByRole('link', { name: /^RTX 5070/ })
  await waitFor(() => expect(card).toHaveTextContent('시세를 불러오지 못했습니다.'))
  expect(card).toHaveTextContent('₩900,000부터')
  expect(await screen.findByText('아직 게시글이 없습니다.')).toBeInTheDocument()
  expect(await screen.findAllByText('재입고를 불러오지 못했습니다.')).toHaveLength(2)
  expect(screen.getByRole('link', { name: '제품 보기' })).toBeInTheDocument()
})

it('같은 제품이 배너와 목록에 함께 있으면, 한쪽에서 눌러도 둘 다 "알림 받는 중"이 된다', async () => {
  let interests: unknown[] = []
  const fetchMock = open({
    ...restocks([back], [back]),
    'GET /api/v1/auth/me': ok({ memberId: 'user1', role: 'MEMBER' }),
    'GET /api/v1/members/me/interests/summary': () => ok(interests),
    'POST /api/v1/members/me/interests': () => {
      interests = [{ productStoreId: 2, targetPrice: null }]
      return { status: 201, body: { success: true, data: null } }
    },
  })

  const buttons = await screen.findAllByRole('button', { name: '알림 받기' })
  expect(buttons).toHaveLength(2)
  await waitFor(() => expect(buttons[0]).toBeEnabled())
  await userEvent.click(buttons[0])

  expect(await screen.findAllByRole('button', { name: '알림 받는 중' })).toHaveLength(2)
  // 로그인 확인은 버튼 수와 상관없이 한 번 (#106)
  expect(fetchMock.mock.calls.filter(([url]) => url === '/api/v1/auth/me')).toHaveLength(1)
})

it('비로그인이 알림 받기를 누르면 로그인하고 홈으로 돌아온다', async () => {
  open({ ...restocks([back], []), 'POST /api/v1/auth/login': ok({ memberId: 'user1', role: 'MEMBER' }), 'GET /api/v1/members/me/interests/summary': ok([]) })

  const button = await screen.findByRole('button', { name: '알림 받기' })
  await waitFor(() => expect(button).toBeEnabled())
  await userEvent.click(button)
  await userEvent.type(await screen.findByLabelText('이메일'), 'user1@test.com')
  await userEvent.type(screen.getByLabelText('비밀번호'), 'pw')
  await userEvent.click(screen.getByRole('button', { name: '로그인' }))

  expect(await screen.findByRole('heading', { name: /기다리던 그래픽카드/ })).toBeInTheDocument()
})

describe('테크 뉴스 (#271)', () => {
  const news = (newsId: number, featured = false) => ({
    newsId, url: `https://example.com/${newsId}`, title: `기사${newsId}`, source: '예시 매체 A', category: 'GUIDE', summary: `소개${newsId}`,
    model: null, modelName: null, publishedOn: '2025-12-24', points: [], featured, createdAt: minutesAgo(30),
  })

  it('크게 보이는 것까지 최신 3개를 커뮤니티 옆에 보여 준다', async () => {
    open({
      'GET /api/v1/news?page=0': ok({ featured: news(3, true), news: boardPage([news(5), news(4), news(2)]) }),
      'GET /api/v1/boards/popular': popular(3),
    })
    const rows = (await section('테크 뉴스')).getAllByRole('listitem')
    expect(rows.map((row) => within(row).getByRole('link').textContent)).toEqual(['기사5 (새 탭)', '기사4 (새 탭)', '기사3 (새 탭)'])
    expect(rows[0]).toHaveTextContent('소개5')
    expect(rows[0]).toHaveTextContent('가이드')
    expect(screen.getByRole('link', { name: '테크 뉴스 모두 보기' })).toHaveAttribute('href', '/news')
    // 좁은 칸에는 작성자를 빼고 추천 수만 둔다
    const post = (await section('커뮤니티 인기글')).getAllByRole('listitem')[0]
    expect(post).toHaveTextContent('추천 9')
    expect(post).not.toHaveTextContent('조립초보')
  })

  it('뉴스가 없으면 칸을 두지 않고 커뮤니티는 지금처럼 보인다', async () => {
    open({ 'GET /api/v1/boards/popular': popular(3) })
    expect((await section('커뮤니티 인기글')).getAllByRole('listitem')[0]).toHaveTextContent('조립초보')
    expect(screen.queryByText('테크 뉴스')).not.toBeInTheDocument()
  })

  it('뉴스를 불러오지 못해도 커뮤니티는 보인다', async () => {
    open({ 'GET /api/v1/news?page=0': fail(500, 'ERR-005', '뉴스를 불러오지 못했습니다.'), 'GET /api/v1/boards/popular': popular(3) })
    expect(await (await section('테크 뉴스')).findByRole('alert')).toHaveTextContent('뉴스를 불러오지 못했습니다.')
    expect((await section('커뮤니티 인기글')).getAllByRole('listitem')).toHaveLength(3)
  })
})
