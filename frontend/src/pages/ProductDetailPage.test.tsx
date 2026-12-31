import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { boardPage, item, product } from '../test/home'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

const guest = { memberId: null, role: 'GUEST' }
const member = { memberId: 'user1', role: 'MEMBER' }
const white = product(7, '지포스 RTX 5070 화이트', { price: 951_000 })
const detail = (over = {}) => ({ item: item(white, null, undefined, true), modelSlug: 'rtx5070', modelName: 'RTX 5070', others: [product(8, '지포스 RTX 5070 듀얼팬', { price: 910_000 })], ...over })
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

const form = async () => within(await screen.findByRole('form', { name: '목표가' }))
const calls = (fetchMock: ReturnType<typeof open>['fetchMock'], method: string) => fetchMock.mock.calls.filter(([, init]) => init?.method === method)
async function save(digits?: string) {
  const target = await form()
  const button = target.getByRole('button', { name: '목표가 저장' })
  await waitFor(() => expect(button).toBeEnabled())
  const input = target.getByLabelText(/목표가/)
  await userEvent.clear(input)
  if (digits) await userEvent.type(input, digits)
  await userEvent.click(button)
}

it('상품의 지금 상태와 같은 모델의 다른 상품을 보여 준다', async () => {
  open(guest)

  expect(await screen.findByRole('heading', { name: '지포스 RTX 5070 화이트' })).toBeInTheDocument()
  expect(screen.getByText('최근 90일 중 가장 싸요')).toBeInTheDocument()
  expect(screen.getByRole('img', { name: '최근 14일 중 14일 재고 있음, 지금 재고 있음' })).toBeInTheDocument()
  expect(screen.getByRole('link', { name: '판매처에서 보기' })).toHaveAttribute('href', 'https://shop/7')
  expect(screen.getByRole('link', { name: 'RTX 5070 모두 보기' })).toHaveAttribute('href', '/products/rtx5070')
  expect(screen.getByRole('link', { name: '다른 모델과 비교하기' })).toHaveAttribute('href', '/compare?card=rtx5070')
  const others = within(screen.getByRole('heading', { name: '같은 모델의 다른 상품' }).closest('section')!)
  expect(others.getByRole('link', { name: '지포스 RTX 5070 듀얼팬' })).toHaveAttribute('href', '/product-stores/8')
  expect(others.getByRole('listitem')).toHaveTextContent('예시몰 A 재고 있음₩910,000')
  expect(screen.queryByText(/GB/)).not.toBeInTheDocument()
})

it('메모리 용량을 알면 판매처 옆에 보여 준다 (#251)', async () => {
  open(guest, {
    'GET /api/v1/product-stores/7': ok(detail({
      item: item({ ...white, memoryGb: 16 }),
      others: [product(8, '지포스 RTX 5060 Ti 듀얼팬', { price: 910_000, memoryGb: 8 })],
    })),
  })

  expect((await screen.findByText('16GB')).closest('p')).toHaveTextContent(/^예시몰 A 16GB/)
  expect(screen.getByText('8GB').closest('p')).toHaveTextContent('예시몰 A 8GB 재고 있음')
})

it('추적하지 않는 모델이면 모델 링크와 다른 상품이 없다', async () => {
  open(guest, { 'GET /api/v1/product-stores/7': ok(detail({ modelSlug: null, modelName: null, others: [] })) })

  await screen.findByRole('heading', { name: '지포스 RTX 5070 화이트' })
  expect(screen.queryByRole('link', { name: /모두 보기|비교하기/ })).not.toBeInTheDocument()
  expect(screen.queryByRole('heading', { name: '같은 모델의 다른 상품' })).not.toBeInTheDocument()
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
    expect(rows[0]).toHaveTextContent('재입고 제보글1[7]')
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

describe('재고 기록', () => {
  const records = async () => within((await screen.findByRole('heading', { name: '재고 기록' })).closest('section')!)

  it('바뀐 것만 최신부터 보여 주고, 다시 들어온 때의 가격을 함께 보여 준다', async () => {
    open(guest)

    const list = await records()
    await list.findByText('다시 들어옴')
    const rows = list.getAllByRole('listitem')
    expect(rows).toHaveLength(2)
    expect(rows[0]).toHaveTextContent(/08:12다시 들어옴₩951,000$/)
    expect(rows[1]).toHaveTextContent(/23:40품절$/)
  })

  it('최대 10개이고, 바뀐 적이 없으면 없다고 알린다', async () => {
    const stocks = Array.from({ length: 13 }, (_, i) => ({ at: `2026-12-${String(i + 1).padStart(2, '0')}T09:00:00`, inStock: i % 2 === 0 }))
    open(guest, { 'GET /api/v1/product-stores/7/history?days=30': ok(history({ stocks })) })
    const list = await records()
    await waitFor(() => expect(list.getAllByRole('listitem')).toHaveLength(10))
  })

  it('30일 동안 그대로면 바뀌지 않았다고 알린다', async () => {
    open(guest, { 'GET /api/v1/product-stores/7/history?days=30': ok(history({ stocks: [{ at: '2026-11-24T09:00:00', inStock: true }] })) })

    expect(await (await records()).findByText('최근 30일 동안 재고가 바뀌지 않았습니다.')).toBeInTheDocument()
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
  it('알림을 받지 않는 상품이면 한 번의 요청으로 등록까지 함께 한다', async () => {
    const { fetchMock } = open(member)

    await save('900000')

    expect(await screen.findByText('목표가를 저장하고 알림을 받습니다.')).toBeInTheDocument()
    expect(calls(fetchMock, 'POST').map(([, init]) => JSON.parse(String(init?.body)))).toEqual([{ productStoreId: 7, targetPrice: 900_000 }])
    expect(calls(fetchMock, 'PUT')).toHaveLength(0)
    expect(screen.getByRole('button', { name: '알림 받는 중' })).toBeInTheDocument()
    expect((await form()).getByLabelText(/목표가/)).toHaveValue('900,000')
  })

  it('거절되면 이유를 보여 주고 등록하지 않은 상태로 둔다. 쓴 값은 남는다', async () => {
    const { fetchMock } = open(member, {
      'POST /api/v1/members/me/interests': fail(400, 'ERR-001', '지금 가격(951,000원)보다 낮은 금액을 입력해 주세요.'),
    })

    await save('960000')

    expect(await screen.findByText('지금 가격(951,000원)보다 낮은 금액을 입력해 주세요.')).toBeInTheDocument()
    expect(calls(fetchMock, 'POST')).toHaveLength(1)
    expect(await screen.findByRole('button', { name: '알림 받기' })).toBeInTheDocument()
    expect((await form()).getByLabelText(/목표가/)).toHaveValue('960,000')
  })

  it('이미 받는 중이면 지금 목표가가 채워져 있고, 바꾸거나 비워서 지울 수 있다', async () => {
    const { fetchMock, saved } = open(member, {}, [{ productStoreId: 7, targetPrice: 900_000 }])
    await waitFor(async () => expect((await form()).getByLabelText(/목표가/)).toHaveValue('900,000'))

    await save('880000')
    expect(await screen.findByText('목표가를 저장했습니다.')).toBeInTheDocument()
    expect(saved.interests).toEqual([{ productStoreId: 7, targetPrice: 880_000 }])

    await save()
    expect(await screen.findByText('목표가를 지웠습니다. 재고 알림은 계속 받습니다.')).toBeInTheDocument()
    expect(saved.interests).toEqual([{ productStoreId: 7, targetPrice: null }])
    expect(screen.getByRole('button', { name: '알림 받는 중' })).toBeInTheDocument()
    expect(calls(fetchMock, 'POST')).toHaveLength(0)
  })

  it('비어 있으면 요청하지 않고 입력하라고 한다', async () => {
    const { fetchMock } = open(member)

    await save()

    expect(await screen.findByText('목표가를 입력해 주세요.')).toBeInTheDocument()
    expect(calls(fetchMock, 'POST')).toHaveLength(0)
  })

  it('저장한 뒤 알림을 해제하면 목표가 칸과 안내도 처음으로 돌아간다', async () => {
    open(member)
    await save('900000')
    await screen.findByText('목표가를 저장하고 알림을 받습니다.')

    await userEvent.click(screen.getByRole('button', { name: '알림 받는 중' }))
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '그만 받기' }))

    expect(await screen.findByRole('button', { name: '알림 받기' })).toBeInTheDocument()
    expect(screen.queryByText('목표가를 저장하고 알림을 받습니다.')).not.toBeInTheDocument()
    expect((await form()).getByLabelText(/목표가/)).toHaveValue('')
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
