import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { boardPage, cards, item, product } from '../test/home'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

const guest = { memberId: null, role: 'GUEST' }
const member = { memberId: 'user1', role: 'MEMBER' }
const white = product(7, '지포스 RTX 5070 화이트', { price: 951_000 })
const detail = (over = {}) => ({ item: item(white, null, undefined, true), modelSlug: 'rtx5070', modelName: 'RTX 5070', sellers: [], others: [product(8, '지포스 RTX 5070 듀얼팬', { price: 910_000 })], ...over })
const history = (over = {}) => ({
  from: '2026-11-24T09:00:00',
  to: '2026-12-24T09:00:00',
  prices: [{ at: '2026-11-24T09:00:00', price: 990_000 }, { at: '2026-12-20T08:12:00', price: 951_000 }],
  stocks: [{ at: '2026-11-24T09:00:00', inStock: true }, { at: '2026-12-18T23:40:00', inStock: false }, { at: '2026-12-20T08:12:00', inStock: true }],
  ...over,
})

type Interest = { productStoreId: number; targetPrice: number | null }

/** 등록과 목표가를 서버처럼 기억하는 응답 */
function open(me: unknown, extra: Routes = {}, interests: Interest[] = []) {
  const saved = { interests }
  const body = (init?: RequestInit) => JSON.parse(String(init?.body))
  const fetchMock = renderApp('/product-stores/7', {
    'GET /api/v1/auth/me': ok(me),
    'GET /api/v1/product-stores/7': ok(detail()),
    'GET /api/v1/product-models/cards': ok(cards),
    'GET /api/v1/product-stores/7/history?days=30': ok(history()),
    'GET /api/v1/boards?page=0&model=rtx5070': ok(boardPage([])),
    'GET /api/v1/members/me/interests/summary': () => ok(saved.interests),
    'POST /api/v1/members/me/interests': (init) => {
      saved.interests = [{ targetPrice: null, ...body(init) }]
      return { status: 201, body: { success: true, data: null } }
    },
    'PUT /api/v1/members/me/interests/7/target-price': (init) => {
      saved.interests = [{ productStoreId: 7, ...body(init) }]
      return ok(null)
    },
    'DELETE /api/v1/members/me/interests/7': () => {
      saved.interests = []
      return ok(null)
    },
    ...extra,
  })
  return { fetchMock, saved }
}

const target = async () => within(await screen.findByRole('group', { name: '목표가' }))
const calls = (fetchMock: ReturnType<typeof open>['fetchMock'], method: string) => fetchMock.mock.calls.filter(([, init]) => init?.method === method)
async function save(digits: string) {
  const box = await target()
  const button = box.getByRole('button', { name: '저장' })
  await waitFor(() => expect(button).toBeEnabled())
  await userEvent.clear(box.getByLabelText(/목표가/))
  await userEvent.type(box.getByLabelText(/목표가/), digits)
  await userEvent.click(button)
}
const click = async (name: string) => userEvent.click(await (await target()).findByRole('button', { name }))

it('상품의 지금 상태와 같은 모델의 다른 카드를 보여 준다', async () => {
  open(guest)

  expect(await screen.findByRole('heading', { name: '지포스 RTX 5070 화이트' })).toBeInTheDocument()
  expect(screen.getByText('최근 90일 중 가장 쌉니다.')).toBeInTheDocument()
  expect(screen.getByRole('img', { name: '최근 14일 중 14일 재고 있음, 지금 재고 있음' })).toBeInTheDocument()
  expect(screen.getByRole('link', { name: '판매처에서 보기' })).toHaveAttribute('href', 'https://shop/7')
  expect(screen.getByRole('link', { name: 'RTX 5070 모두 보기' })).toHaveAttribute('href', '/products/rtx5070')
  expect(screen.getByRole('link', { name: '다른 모델과 비교하기' })).toHaveAttribute('href', '/compare?card=rtx5070')
  const others = within(screen.getByRole('heading', { name: '같은 모델의 다른 카드' }).closest('section')!)
  expect(others.getByRole('link', { name: '지포스 RTX 5070 듀얼팬 ₩910,000부터 재고 있음' })).toHaveAttribute('href', '/product-stores/8')
  expect(screen.getByText('판매처 1곳에서 팝니다.')).toBeInTheDocument()
  expect(screen.queryByRole('list', { name: '다른 판매처' })).not.toBeInTheDocument()
  expect(screen.queryByText(/GB/)).not.toBeInTheDocument()
})

it('메모리와 전력, 권장 파워를 보여 주고, 모르는 것은 뺀다 (#251, #356)', async () => {
  open(guest, { 'GET /api/v1/product-stores/7': ok(detail({ item: item({ ...white, memoryGb: 12 }) })) })

  const specs = within((await screen.findByText('250W')).closest('dl')!)
  expect(specs.getAllByRole('term').map((t) => t.textContent + t.nextSibling!.textContent)).toEqual(['메모리12GB', '쓰는 전력250W', '권장 파워650W'])
})

it('같은 카드의 다른 판매처를 상자에 보여 주고, 그 판매처의 상세로 갈 수 있다 (#356)', async () => {
  open(guest, {
    'GET /api/v1/product-stores/7': ok(detail({
      sellers: [product(9, '지포스 RTX 5070 화이트', { price: 960_000, storeName: '예시몰 B' }), product(10, '지포스 RTX 5070 화이트', { price: null, availability: 0, storeName: '예시몰 C' })],
    })),
  })

  const box = within(await screen.findByRole('complementary', { name: '가격과 알림' }))
  expect(box.getByText('₩951,000')).toBeInTheDocument()
  const sellers = within(box.getByRole('list', { name: '다른 판매처' })).getAllByRole('listitem')
  expect(sellers.map((s) => s.textContent)).toEqual(['예시몰 B 재고 있음₩960,000이 판매처로 보기', '예시몰 C 품절이 판매처로 보기'])
  expect(box.getByRole('link', { name: '예시몰 B, 이 판매처로 보기' })).toHaveAttribute('href', '/product-stores/9')
  expect(screen.getByText('판매처 3곳에서 팝니다.')).toBeInTheDocument()
})

it('소개, 가격과 알림, 나머지 순서로 읽히고 상자는 하나뿐이다 (#356)', async () => {
  open(guest)
  const title = await screen.findByRole('heading', { level: 1 })
  const [box, ...more] = screen.getAllByRole('complementary')
  expect(more).toHaveLength(0)
  expect(title.compareDocumentPosition(box) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  expect(box.compareDocumentPosition(screen.getByRole('heading', { name: '가격 추이' })) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
})

it('품절이면 가격 대신 다시 들어오면 알린다고 하고, 목표가 설명도 다르다 (#356)', async () => {
  open(guest, { 'GET /api/v1/product-stores/7': ok(detail({ item: item({ ...white, availability: 0 }) })) })

  expect(await screen.findByText('다시 들어오면 알려 드립니다')).toBeInTheDocument()
  expect((await target()).getByRole('status')).toHaveTextContent('다시 들어왔을 때 이 가격 이하면 한 번 알려 드립니다. 품절인 동안에는 어떤 금액이든 적을 수 있습니다.')
})

it('서버에 연결하지 못하면 큰 제목으로 알리고 다시 시도할 수 있다 (#356)', async () => {
  open(guest, { 'GET /api/v1/product-stores/7': { status: 502 } })
  expect(await screen.findByRole('heading', { level: 1, name: '서버에 연결하지 못했어요' })).toBeInTheDocument()
  expect(screen.getByRole('button', { name: '다시 시도' })).toBeInTheDocument()
})

describe('화면 아래의 줄 (#356)', () => {
  let pass: (passed: boolean) => void
  beforeEach(() => {
    vi.stubGlobal('IntersectionObserver', class {
      constructor(callback: (entries: { isIntersecting: boolean }[]) => void) {
        pass = (passed) => act(() => callback([{ isIntersecting: !passed }]))
      }
      observe() {}
      disconnect() {}
    })
  })
  const bar = () => screen.queryByRole('region', { name: '보고 있는 상품' })

  it('상자가 지나간 동안에만 있고, 가격과 재고, 알림, 판매처로 가는 버튼이 있다', async () => {
    const { fetchMock } = open(member)
    await screen.findByRole('heading', { level: 1 })
    expect(bar()).not.toBeInTheDocument()

    pass(true)
    expect(bar()).toHaveTextContent('₩951,000재고 있음')
    expect(within(bar()!).getByRole('link', { name: '판매처에서 보기' })).toHaveAttribute('href', 'https://shop/7')
    const bell = within(bar()!).getByRole('button', { name: '알림 받기' })
    await waitFor(() => expect(bell).toBeEnabled())
    await userEvent.click(bell)
    expect(await within(bar()!).findByRole('button', { name: '알림 받는 중' })).toBeInTheDocument()
    expect(calls(fetchMock, 'POST')).toHaveLength(1)

    pass(false)
    expect(bar()).not.toBeInTheDocument()
  })
})

it('추적하지 않는 모델이면 모델 링크와 다른 상품이 없다', async () => {
  open(guest, { 'GET /api/v1/product-stores/7': ok(detail({ modelSlug: null, modelName: null, others: [] })) })

  await screen.findByRole('heading', { name: '지포스 RTX 5070 화이트' })
  expect(screen.queryByRole('link', { name: /모두 보기|비교하기/ })).not.toBeInTheDocument()
  expect(screen.queryByRole('heading', { name: '같은 모델의 다른 카드' })).not.toBeInTheDocument()
})

it.each([
  ['없는 번호', '999', 404],
  ['번호가 아닌 주소', 'abc', 400],
])('%s이면 안내하고 목록으로 보낸다', async (_, id, status) => {
  renderApp(`/product-stores/${id}`, {
    'GET /api/v1/auth/me': ok(guest),
    [`GET /api/v1/product-stores/${id}`]: fail(status, 'ERR-205', '상품을 찾을 수 없습니다.'),
  })

  expect(await screen.findByText('없는 상품이에요')).toBeInTheDocument()
  expect(screen.getByRole('link', { name: '상품 보기' })).toHaveAttribute('href', '/products')
})

describe('모델 이야기 (#255)', () => {
  const post = (id: number, commentCount = 0) => ({ boardId: id, boardTitle: `글${id}`, category: id === 1 ? 'RESTOCK' : 'QUESTION', commentCount })

  it('이 모델의 최근 글 5개와 모두 보기를 보여 준다', async () => {
    open(guest, { 'GET /api/v1/boards?page=0&model=rtx5070': ok(boardPage([1, 2, 3, 4, 5, 6].map((id) => post(id, id === 1 ? 7 : 0)))) })

    const posts = within((await screen.findByRole('heading', { name: 'RTX 5070 이야기' })).closest('section')!)
    expect(await posts.findByRole('link', { name: 'RTX 5070 이야기 모두 보기' })).toHaveAttribute('href', '/boards?model=rtx5070')
    const rows = posts.getAllByRole('listitem')
    expect(rows).toHaveLength(5)
    expect(rows[0]).toHaveTextContent('글1[7]재입고 제보')
    expect(within(rows[0]).getByRole('link')).toHaveAttribute('href', '/boards/1')
  })

  it('글이 없으면 이 모델을 고른 글쓰기로 안내한다', async () => {
    open(guest)
    expect(await screen.findByText(/아직 이 모델의 글이 없습니다/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '첫 글 쓰기' })).toHaveAttribute('href', '/boards/new?model=rtx5070')
  })

  it('추적하는 모델이 아니면 칸이 없다', async () => {
    const { fetchMock } = open(guest, { 'GET /api/v1/product-stores/7': ok(detail({ modelSlug: null, modelName: null, others: [] })) })
    expect(await screen.findByRole('heading', { name: '재고 기록' })).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: /이야기/ })).not.toBeInTheDocument()
    expect(fetchMock.mock.calls.some(([url]) => String(url).startsWith('/api/v1/boards'))).toBe(false)
  })
})

describe('관련 뉴스 (#360)', () => {
  const NEWS = 'GET /api/v1/news?page=0&model=rtx5070'
  const newsList = (count: number) => ({
    featured: null,
    news: boardPage(Array.from({ length: count }, (_, i) => ({ newsId: count - i, title: `기사${count - i}`, url: `https://example.com/${count - i}`, source: '예시 매체 A', publishedOn: '2020-03-02' }))),
  })

  it('이 모델의 최신 뉴스 2개를 재고 기록과 이야기 사이에 보여 준다', async () => {
    open(guest, { [NEWS]: ok(newsList(3)) })
    const heading = await screen.findByRole('heading', { name: 'RTX 5070 관련 뉴스' })
    const rows = within(heading.closest('section')!).getAllByRole('listitem')
    expect(rows.map((row) => row.textContent)).toEqual(['기사3 (새 탭)예시 매체 A, 2020년 3월 2일', '기사2 (새 탭)예시 매체 A, 2020년 3월 2일'])
    expect(within(rows[0]).getByRole('link')).toHaveAttribute('href', 'https://example.com/3')
    const headings = screen.getAllByRole('heading', { level: 2 }).map((h) => h.textContent)
    expect(headings.slice(headings.indexOf('재고 기록')).slice(0, 3)).toEqual(['재고 기록', 'RTX 5070 관련 뉴스', 'RTX 5070 이야기'])
  })

  it.each([
    ['없으면', ok(newsList(0))],
    ['불러오지 못하면', fail(500, 'ERR-005', '뉴스를 불러오지 못했습니다.')],
  ])('%s 칸을 그리지 않는다', async (_, reply) => {
    const { fetchMock } = open(guest, { [NEWS]: reply })
    expect(await screen.findByText(/아직 이 모델의 글이 없습니다/)).toBeInTheDocument()
    await waitFor(() => expect(fetchMock.mock.calls.some(([url]) => url.endsWith('/news?page=0&model=rtx5070'))).toBe(true))
    expect(screen.queryByText(/관련 뉴스/)).not.toBeInTheDocument()
    expect(screen.queryByText('뉴스를 불러오지 못했습니다.')).not.toBeInTheDocument()
  })
})

describe('재고 기록', () => {
  const records = async () => within((await screen.findByRole('heading', { name: '재고 기록' })).closest('section')!)

  it('바뀐 것만 최신부터 보여 주고, 다시 들어온 때의 가격을 함께 보여 준다', async () => {
    open(guest)

    const list = await records()
    await list.findByText('다시 들어옴')
    const rows = list.getAllByRole('listitem')
    expect(rows).toHaveLength(2)
    expect(list.getByText('최근 30일 동안 1번 들어왔고, 아직 재고가 있습니다.')).toBeInTheDocument()
    expect(rows[0]).toHaveTextContent(/08:12다시 들어옴₩951,000$/)
    expect(rows[1]).toHaveTextContent(/23:40품절$/)
  })

  it('최근 것 5개까지 보여 준다 (#356)', async () => {
    const stocks = Array.from({ length: 13 }, (_, i) => ({ at: `2026-12-${String(i + 1).padStart(2, '0')}T09:00:00`, inStock: i % 2 === 0 }))
    open(guest, { 'GET /api/v1/product-stores/7/history?days=30': ok(history({ stocks })) })
    const list = await records()
    await waitFor(() => expect(list.getAllByRole('listitem')).toHaveLength(5))
  })

  it('30일 동안 그대로면 바뀌지 않았다고 알린다', async () => {
    open(guest, { 'GET /api/v1/product-stores/7/history?days=30': ok(history({ stocks: [{ at: '2026-11-24T09:00:00', inStock: true }] })) })

    expect(await (await records()).findByText('최근 30일 동안 계속 재고가 있었습니다.')).toBeInTheDocument()
  })
})

describe('가격 추이', () => {
  const url = (days: number) => `GET /api/v1/product-stores/7/history?days=${days}`
  const changes = (over = {}) => history({
    prices: [{ at: '2026-11-24T09:00:00', price: 480_000 }, { at: '2026-12-01T09:00:00', price: 430_000 }, { at: '2026-12-10T09:00:00', price: 450_000 }],
    stocks: [{ at: '2026-11-24T09:00:00', inStock: true }],
    ...over,
  })

  it('현재가, 최저가, 최고가와 최저가 대비 차이를 보여 준다', async () => {
    open(guest, { [url(30)]: ok(changes()) })

    expect(await screen.findByText('이 기간 최저가보다 ₩20,000 높습니다.')).toBeInTheDocument()
    expect(screen.getByText('최저가').nextSibling).toHaveTextContent('₩430,000')
    expect(screen.getByText('최고가').nextSibling).toHaveTextContent('₩480,000')
  })

  it('기간을 바꾸면 그 기간으로 다시 조회한다', async () => {
    open(guest, { [url(30)]: ok(changes()), [url(365)]: ok(changes({ prices: [{ at: '2026-11-24T09:00:00', price: 450_000 }] })) })
    await userEvent.click(await screen.findByRole('button', { name: '1년' }))

    expect(await screen.findByText('이 기간에 가격 변동이 없습니다.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '1년' })).toHaveAttribute('aria-pressed', 'true')
  })

  it('품절이면 마지막 가격이라고 알리고 품절 기간을 표시한다', async () => {
    open(guest, { [url(30)]: ok(changes({ stocks: [{ at: '2026-12-15T09:00:00', inStock: false }] })) })

    expect(await screen.findByText('품절 전 마지막 가격')).toBeInTheDocument()
    expect(screen.getByText('품절 기간')).toBeInTheDocument()
  })

  it('불러오지 못하면 다시 시도할 수 있다', async () => {
    let calls = 0
    open(guest, { [url(30)]: () => (calls++ === 0 ? { status: 500 } : ok(changes())) })
    await userEvent.click(await screen.findByRole('button', { name: '다시 시도' }))

    expect(await screen.findByText('최고가')).toBeInTheDocument()
  })
})

describe('목표가', () => {
  const at900 = [{ productStoreId: 7, targetPrice: 900_000 }]

  it('알림을 받지 않는 상품이면 한 번의 요청으로 등록까지 함께 하고, 저장한 값을 보여 준다', async () => {
    const { fetchMock } = open(member)

    await save('900000')

    expect(await screen.findByText('목표가를 저장하고 알림을 받습니다.')).toBeInTheDocument()
    expect(calls(fetchMock, 'POST').map(([, init]) => JSON.parse(String(init?.body)))).toEqual([{ productStoreId: 7, targetPrice: 900_000 }])
    expect(calls(fetchMock, 'PUT')).toHaveLength(0)
    expect(screen.getByRole('button', { name: '알림 받는 중' })).toBeInTheDocument()
    const box = await target()
    expect(box.getByText('₩900,000')).toBeInTheDocument()
    expect(box.queryByRole('textbox')).not.toBeInTheDocument()
    expect(box.getByRole('button', { name: '바꾸기' })).toHaveFocus()
  })

  it('거절되면 이유를 보여 주고 등록하지 않은 상태로 둔다. 쓴 값은 남는다', async () => {
    const { fetchMock } = open(member, {
      'POST /api/v1/members/me/interests': fail(400, 'ERR-001', '지금 가격(951,000원)보다 낮은 금액을 입력해 주세요.'),
    })

    await save('960000')

    expect(await screen.findByText('지금 가격(951,000원)보다 낮은 금액을 입력해 주세요.')).toBeInTheDocument()
    expect(calls(fetchMock, 'POST')).toHaveLength(1)
    expect(await screen.findByRole('button', { name: '알림 받기' })).toBeInTheDocument()
    expect((await target()).getByLabelText(/목표가/)).toHaveValue('960,000')
  })

  it('바꾸기는 지금 값에서 시작하고, 저장하면 초점이 바꾸기로 돌아온다 (#356)', async () => {
    const { fetchMock, saved } = open(member, {}, at900)
    await click('바꾸기')
    const input = (await target()).getByLabelText(/목표가/)
    expect(input).toHaveValue('900,000')
    expect(input).toHaveFocus()

    await save('880000')
    expect(await screen.findByText('목표가를 저장했습니다.')).toBeInTheDocument()
    expect(saved.interests).toEqual([{ productStoreId: 7, targetPrice: 880_000 }])
    expect((await target()).getByText('₩880,000')).toBeInTheDocument()
    expect((await target()).getByRole('button', { name: '바꾸기' })).toHaveFocus()
    expect(calls(fetchMock, 'POST')).toHaveLength(0)
  })

  it('취소하면 저장한 값 그대로이고 초점이 바꾸기로 돌아온다 (#356)', async () => {
    const { fetchMock } = open(member, {}, at900)
    await click('바꾸기')
    await userEvent.type((await target()).getByLabelText(/목표가/), '1')
    await click('취소')

    expect((await target()).getByText('₩900,000')).toBeInTheDocument()
    expect((await target()).getByRole('button', { name: '바꾸기' })).toHaveFocus()
    expect(calls(fetchMock, 'PUT')).toHaveLength(0)
    await click('바꾸기') // 버린 값이 남지 않는다
    expect((await target()).getByLabelText(/목표가/)).toHaveValue('900,000')
  })

  it('지우기는 목표가만 지우고 재고 알림은 그대로다 (#356)', async () => {
    const { saved } = open(member, {}, at900)
    await click('지우기')

    expect(await screen.findByText('목표가를 지웠습니다. 재고 알림은 계속 받습니다.')).toBeInTheDocument()
    expect(saved.interests).toEqual([{ productStoreId: 7, targetPrice: null }])
    expect(screen.getByRole('button', { name: '알림 받는 중' })).toBeInTheDocument()
    expect((await target()).getByLabelText(/목표가/)).toHaveValue('')
    expect(screen.getByRole('group', { name: '목표가' })).toHaveFocus()
  })

  it.each([
    ['처음 정할 때', [] as Interest[]],
    ['바꿀 때', at900],
  ])('%s 비우고 저장하면 요청하지 않고 입력하라고 한다', async (_, interests) => {
    const { fetchMock } = open(member, {}, interests)
    if (interests.length) {
      await click('바꾸기')
      await userEvent.clear((await target()).getByLabelText(/목표가/))
    }
    await waitFor(async () => expect((await target()).getByRole('button', { name: '저장' })).toBeEnabled())
    await click('저장')

    expect(await screen.findByText('목표가를 입력해 주세요.')).toBeInTheDocument()
    expect(calls(fetchMock, 'POST')).toHaveLength(0)
    expect(calls(fetchMock, 'PUT')).toHaveLength(0)
  })

  it('저장하거나 고치는 중에 알림을 끄면 목표가 칸과 안내도 처음으로 돌아간다', async () => {
    open(member)
    await save('900000')
    await screen.findByText('목표가를 저장하고 알림을 받습니다.')
    await click('바꾸기')

    await userEvent.click(screen.getByRole('button', { name: '알림 받는 중' }))
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '알림 끄기' }))

    expect(await screen.findByRole('button', { name: '알림 받기' })).toBeInTheDocument()
    expect((await target()).getByRole('status')).toHaveTextContent('이 가격 이하가 되면 한 번 알려 드립니다.')
    expect((await target()).getByLabelText(/목표가/)).toHaveValue('')
    expect((await target()).queryByRole('button', { name: '취소' })).not.toBeInTheDocument()
  })

  it('배포된 사이트의 체험 상품이면 자동으로 해제된다고 함께 알린다', async () => {
    vi.stubEnv('PROD', true)
    open(member, { 'GET /api/v1/product-stores/7': ok(detail({ item: item({ ...white, productUrl: 'https://demo/about?item=rtx5070-fast' }) })) })

    await save('900000')

    expect(await screen.findByText(/재고가 들어오면 한 번 알리고 자동으로 해제합니다\./)).toBeInTheDocument()
  })

  it('비로그인이면 로그인으로 갔다가 이 상품으로 돌아온다', async () => {
    const { fetchMock } = open(guest, { 'POST /api/v1/auth/login': ok(member) })

    await save('900000')
    await userEvent.type(await screen.findByLabelText('이메일'), 'user1@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'pw')
    await userEvent.click(screen.getByRole('button', { name: '로그인' }))

    expect(await screen.findByRole('heading', { name: '지포스 RTX 5070 화이트' })).toBeInTheDocument()
    expect(calls(fetchMock, 'POST').map(([url]) => url)).toEqual(['/api/v1/auth/login'])
  })
})
