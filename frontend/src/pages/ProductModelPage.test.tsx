import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

const models = [
  { slug: 'rtx3050', displayName: 'RTX 3050' },
  { slug: 'rtx5060', displayName: 'RTX 5060' },
]
const products = [
  { productStoreId: 11, productId: 1, productName: '지포스 RTX 5060 A', availability: 1, price: 450000, lastUpdated: '2026-12-19T12:15:00', stale: false, productUrl: 'https://shop/11', storeName: '컴퓨존' },
  { productStoreId: 12, productId: 1, productName: '지포스 RTX 5060 B', availability: 0, price: null, lastUpdated: '2026-12-19T12:05:00', stale: false, productUrl: 'https://shop/12', storeName: '아이코다' },
]
const guest = { memberId: null, role: 'GUEST' }
const member = { memberId: 'user1', role: 'MEMBER' }

function routes(me: unknown, extra: Routes = {}): Routes {
  return {
    'GET /api/v1/auth/me': ok(me),
    'GET /api/v1/product-models': ok(models),
    'GET /api/v1/products?model=rtx5060': ok(products),
    'GET /api/v1/members/me/interests/summary': ok([]),
    ...extra,
  }
}

/** 무엇을 받고 있는지 알게 돼 누를 수 있게 된 뒤에 누른다 */
async function clickFirstTrackButton() {
  const button = (await screen.findAllByRole('button', { name: '알림 받기' }))[0]
  await waitFor(() => expect(button).toBeEnabled())
  await userEvent.click(button)
}

describe('모델별 상품 화면', () => {
  it('판매처별 재고·가격과 최저가를 보여 준다', async () => {
    renderApp('/products/rtx5060', routes(guest))

    await within(screen.getByRole('table')).findByText('지포스 RTX 5060 A') // 최저가 칸에도 같은 이름이 있어 표에서 찾는다
    const rows = screen.getAllByRole('row')
    expect(rows).toHaveLength(3) // 머리글 + 2
    expect(within(rows[1]).getByText('재고 있음')).toBeInTheDocument()
    expect(within(rows[2]).getByText('품절')).toBeInTheDocument()
    expect(within(rows[2]).getByText('가격 정보 없음')).toBeInTheDocument()
    expect(screen.getByText('재고 있는 상품 중 최저가')).toBeInTheDocument()
    expect(screen.getAllByText('₩450,000').length).toBeGreaterThan(0)
    expect(screen.getByRole('heading', { name: 'NVIDIA RTX 5060' })).toBeInTheDocument()
  })

  it.each([
    ['비로그인', guest],
    ['로그인', member],
  ])('%s: 로그인 확인(auth/me)은 화면당 한 번만 요청한다 (#106)', async (_, me) => {
    const fetchMock = renderApp('/products/rtx5060', routes(me))

    await within(screen.getByRole('table')).findByText('지포스 RTX 5060 A') // 최저가 칸에도 같은 이름이 있어 표에서 찾는다
    await new Promise((r) => setTimeout(r, 50)) // 행이 생긴 뒤 붙는 구독의 재요청까지 기다린다
    const meCalls = fetchMock.mock.calls.filter(([url]) => url === '/api/v1/auth/me')
    expect(meCalls).toHaveLength(1)
  })

  it('크롤러가 재고를 확인한 시각을 보여 준다 (#142)', async () => {
    renderApp('/products/rtx5060', routes(guest))

    // 시각은 글로, 새로고침은 따로 된 버튼으로 보인다 (가운뎃점으로 잇지 않음, ADR 0025)
    expect(await screen.findByText(/12월 19일.*12:15 재고 확인/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '새로고침' })).toBeInTheDocument()
  })

  it('오래 확인되지 않은 상품은 확인 안 됨으로 보이고 최저가에서 빠진다 (#142)', async () => {
    renderApp('/products/rtx5060', routes(guest, {
      'GET /api/v1/products?model=rtx5060': ok([{ ...products[0], stale: true }]),
    }))

    expect(await screen.findByText('확인 안 됨')).toBeInTheDocument()
    expect(screen.queryByText('재고 있음')).not.toBeInTheDocument()
    expect(screen.getByText('재고 있는 상품이 없습니다.')).toBeInTheDocument()
  })

  describe('가격 추이', () => {
    const history = (over = {}) => ({
      from: '2026-11-19T09:00:00',
      to: '2026-12-19T09:00:00',
      prices: [
        { at: '2026-11-19T09:00:00', price: 480000 },
        { at: '2026-12-01T09:00:00', price: 430000 },
        { at: '2026-12-10T09:00:00', price: 450000 },
      ],
      stocks: [{ at: '2026-11-19T09:00:00', inStock: true }],
      ...over,
    })
    const url = (days: number) => `GET /api/v1/product-stores/11/history?days=${days}`
    const openPanel = async () => userEvent.click(await screen.findByRole('button', { name: '가격 추이' }))

    it('누르면 현재가·최저가·최고가와 최저가 대비 차이를 펼치고, 다시 누르면 닫는다', async () => {
      renderApp('/products/rtx5060', routes(guest, { [url(30)]: ok(history()) }))
      await openPanel() // 가격이 없는 상품에는 버튼이 없어 하나뿐이다

      expect(await screen.findByText('이 기간 최저가보다 ₩20,000 높습니다.')).toBeInTheDocument()
      expect(screen.getByText('최저가').nextSibling).toHaveTextContent('₩430,000')
      expect(screen.getByText('최고가').nextSibling).toHaveTextContent('₩480,000')
      const button = screen.getByRole('button', { name: '가격 추이' })
      expect(button).toHaveAttribute('aria-expanded', 'true')

      await userEvent.click(button)
      expect(screen.queryByText('최고가')).not.toBeInTheDocument()
    })

    it('기간을 바꾸면 그 기간으로 다시 조회한다', async () => {
      renderApp('/products/rtx5060', routes(guest, {
        [url(30)]: ok(history()),
        [url(365)]: ok(history({ prices: [{ at: '2026-11-19T09:00:00', price: 450000 }] })),
      }))
      await openPanel()
      await userEvent.click(await screen.findByRole('button', { name: '1년' }))

      expect(await screen.findByText('이 기간에 가격 변동이 없습니다.')).toBeInTheDocument()
      expect(screen.getByRole('button', { name: '1년' })).toHaveAttribute('aria-pressed', 'true')
    })

    it('품절이면 마지막 가격이라고 알리고 품절 기간을 표시한다', async () => {
      renderApp('/products/rtx5060', routes(guest, {
        [url(30)]: ok(history({ stocks: [{ at: '2026-12-15T09:00:00', inStock: false }] })),
      }))
      await openPanel()

      expect(await screen.findByText('품절 전 마지막 가격')).toBeInTheDocument()
      expect(screen.getByText('품절 기간')).toBeInTheDocument()
    })

    it('불러오지 못하면 다시 시도할 수 있다', async () => {
      let calls = 0
      renderApp('/products/rtx5060', routes(guest, {
        [url(30)]: () => (calls++ === 0 ? { status: 500 } : ok(history())),
      }))
      await openPanel()
      await userEvent.click(await screen.findByRole('button', { name: '다시 시도' }))

      expect(await screen.findByText('최고가')).toBeInTheDocument()
    })
  })

  it('판매 중인 상품이 없으면 안내한다', async () => {
    renderApp('/products/rtx5060', routes(guest, { 'GET /api/v1/products?model=rtx5060': ok([]) }))

    expect(await screen.findByText('판매 중인 상품이 없습니다.')).toBeInTheDocument()
  })

  it('추적하지 않는 모델은 안내 후 목록으로 보낸다', async () => {
    renderApp('/products/rtx9999', routes(guest, {
      'GET /api/v1/products?model=rtx9999': fail(404, 'ERR-205', '추적하지 않는 모델입니다: rtx9999'),
    }))

    expect(await screen.findByText('추적하지 않는 모델입니다.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '상품 목록으로' })).toHaveAttribute('href', '/products')
  })

  it('비로그인은 알림 받기를 누르면 등록 요청 없이 로그인 화면으로 가고, 로그인하면 돌아온다', async () => {
    const fetchMock = renderApp('/products/rtx5060', routes(guest, {
      'POST /api/v1/auth/login': ok(member),
    }))

    const buttons = await screen.findAllByRole('button', { name: '알림 받기' })
    await screen.findByRole('link', { name: '로그인' }) // /me 응답까지 기다림
    await userEvent.click(buttons[0])

    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
    expect(fetchMock.mock.calls.some(([url]) => url === '/api/v1/members/me/interests')).toBe(false)

    await userEvent.type(screen.getByLabelText('이메일'), 'user1@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'pw')
    await userEvent.click(screen.getByRole('button', { name: '로그인' }))

    expect(await screen.findByRole('heading', { name: 'NVIDIA RTX 5060' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '관심상품' })).toBeInTheDocument()
  })

  it('회원은 관심상품으로 등록한다', async () => {
    let sent: unknown
    renderApp('/products/rtx5060', routes(member, {
      'POST /api/v1/members/me/interests': (init) => {
        sent = JSON.parse(String(init?.body))
        return { status: 201, body: { success: true, data: null } }
      },
    }))

    await clickFirstTrackButton()

    expect(await screen.findByText(/^관심상품에 등록했습니다\./)).toHaveClass('sr-only') // 버튼 글자로 이미 보이므로 화면 읽기 프로그램에만 알린다
    expect(sent).toEqual({ productStoreId: 11 })
  })

  it('배포된 사이트에서 체험 상품을 등록하면 자동으로 해제된다고 바로 알려 준다 (#201)', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/products/rtx5060', routes(member, {
      'GET /api/v1/products?model=rtx5060': ok([{ ...products[0], productUrl: 'https://demo/about?item=rtx5060-fast' }, products[1]]),
      'POST /api/v1/members/me/interests': { status: 201, body: { success: true, data: null } },
    }))

    await clickFirstTrackButton()
    expect(await screen.findByText(/재고가 들어오면 한 번 알리고 자동으로 해제합니다\./)).not.toHaveClass('sr-only')

    const regular = within(screen.getByRole('row', { name: /RTX 5060 B/ })).getByRole('button', { name: '알림 받기' })
    await waitFor(() => expect(regular).toBeEnabled())
    await userEvent.click(regular)
    expect(await screen.findByText(/^관심상품에 등록했습니다\./)).not.toHaveTextContent('해제')
  })

  it('이미 등록한 상품은 서버 메시지를 보여 준다', async () => {
    renderApp('/products/rtx5060', routes(member, {
      'POST /api/v1/members/me/interests': fail(409, 'ERR-023', '이미 관심 상품으로 등록되어 있습니다.'),
    }))

    await clickFirstTrackButton()

    expect(await screen.findByText('이미 관심 상품으로 등록되어 있습니다.')).toBeInTheDocument()
  })

  it('이미 받는 상품은 처음부터 "알림 받는 중"이고, 다시 누르면 해제한다 (#247)', async () => {
    let interests = [{ productStoreId: 11, targetPrice: null }]
    const fetchMock = renderApp('/products/rtx5060', routes(member, {
      'GET /api/v1/members/me/interests/summary': () => ok(interests),
      'DELETE /api/v1/members/me/interests/11': () => {
        interests = []
        return ok(null)
      },
    }))

    await userEvent.click(await screen.findByRole('button', { name: '알림 받는 중' }))

    expect(await screen.findAllByRole('button', { name: '알림 받기' })).toHaveLength(2)
    expect(screen.getByText('알림을 해제했습니다.')).toBeInTheDocument()
    expect(fetchMock.mock.calls.filter(([, init]) => init?.method === 'DELETE')).toHaveLength(1)
  })

  it('목표가를 정해 둔 상품은 목표가도 지워진다고 확인한 뒤에만 해제한다 (#247)', async () => {
    let interests = [{ productStoreId: 11, targetPrice: 430000 }]
    const fetchMock = renderApp('/products/rtx5060', routes(member, {
      'GET /api/v1/members/me/interests/summary': () => ok(interests),
      'DELETE /api/v1/members/me/interests/11': () => {
        interests = []
        return ok(null)
      },
    }))
    const deletes = () => fetchMock.mock.calls.filter(([, init]) => init?.method === 'DELETE')

    await userEvent.click(await screen.findByRole('button', { name: '알림 받는 중' }))
    const dialog = screen.getByRole('dialog', { name: '알림을 그만 받을까요?' })
    expect(dialog).toHaveTextContent('정해 둔 목표가 ₩430,000도 함께 지워집니다.')
    await userEvent.click(within(dialog).getByRole('button', { name: '취소' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(deletes()).toHaveLength(0)

    await userEvent.click(screen.getByRole('button', { name: '알림 받는 중' }))
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '그만 받기' }))
    expect(await screen.findAllByRole('button', { name: '알림 받기' })).toHaveLength(2)
    expect(deletes()).toHaveLength(1)
  })

  it('해제에 실패하면 이유를 알리고 버튼은 실제 상태를 보인다 (#247)', async () => {
    let interests = [{ productStoreId: 11, targetPrice: null }]
    renderApp('/products/rtx5060', routes(member, {
      'GET /api/v1/members/me/interests/summary': () => ok(interests),
      // 체험 상품처럼 그사이 서버가 이미 해제했다
      'DELETE /api/v1/members/me/interests/11': () => {
        interests = []
        return fail(404, 'ERR-024', '관심 상품을 찾을 수 없습니다.')
      },
    }))

    await userEvent.click(await screen.findByRole('button', { name: '알림 받는 중' }))

    expect(await screen.findByText('관심 상품을 찾을 수 없습니다.')).not.toHaveClass('sr-only')
    expect(await screen.findAllByRole('button', { name: '알림 받기' })).toHaveLength(2)
  })
})

describe('상품 카테고리 화면', () => {
  it('추적 모델마다 모델 화면 링크를 보여 준다', async () => {
    renderApp('/products', routes(guest))

    expect(await screen.findByRole('link', { name: /NVIDIA GeForce RTX 3050/ })).toHaveAttribute('href', '/products/rtx3050')
    expect(screen.getByRole('link', { name: /NVIDIA GeForce RTX 5060/ })).toHaveAttribute('href', '/products/rtx5060')
  })
})
