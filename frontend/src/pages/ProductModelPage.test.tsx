import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { cards, item, model, product, trend } from '../test/home'
import { Link, useNavigate } from 'react-router'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => {
  vi.restoreAllMocks()
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

const models = [model('rtx3050', 'RTX 3050'), model('rtx5060', 'RTX 5060', { inStockCount: 1, lowestPrice: 450000 })]
const inStock = product(11, '지포스 RTX 5060 A', { price: 450000 })
const soldOut = product(12, '지포스 RTX 5060 B', { availability: 0, price: null })
const products = [item(inStock), item(soldOut, null, Array(14).fill(0))]
const guest = { memberId: null, role: 'GUEST' }
const member = { memberId: 'user1', nickname: '레이더', role: 'MEMBER' }

function routes(me: unknown, extra: Routes = {}): Routes {
  return {
    'GET /api/v1/auth/me': ok(me),
    'GET /api/v1/product-models': ok(models),
    'GET /api/v1/product-models/price-trends': ok([trend('rtx5060')]),
    'GET /api/v1/product-models/cards': ok(cards),
    'GET /api/v1/products?model=rtx5060': ok(products),
    'GET /api/v1/members/me/interests/summary': ok([]),
    ...extra,
  }
}

const rows = async () => within(await screen.findByRole('list', { name: '상품' })).getAllByRole('listitem')
const names = async () => (await rows()).map((row) => within(row).getByRole('link').textContent)
const summary = () => screen.getByRole('region', { name: '모델 요약' })
/** 상세에 갔다가 돌아올 때의 브라우저 뒤로 가기 */
function Back() {
  const navigate = useNavigate()
  return (
    <button type="button" onClick={() => navigate(-1)}>
      브라우저 뒤로
    </button>
  )
}

/** 무엇을 받고 있는지 알게 돼 누를 수 있게 된 뒤에 누른다 */
async function clickFirstTrackButton() {
  const button = (await screen.findAllByRole('button', { name: '알림 받기' }))[0]
  await waitFor(() => expect(button).toBeEnabled())
  await userEvent.click(button)
}

describe('모델별 상품 화면', () => {
  it('상품마다 판매처, 14일 재고, 가격을 보여 주고 이름은 상세로 간다', async () => {
    renderApp('/products/rtx5060', routes(guest, {
      'GET /api/v1/products?model=rtx5060': ok([item(inStock, null, [...Array(13).fill(0), 60], true), products[1]]),
    }))

    const [first, second] = await rows()
    expect(within(first).getByRole('link', { name: '지포스 RTX 5060 A' })).toHaveAttribute('href', '/product-stores/11')
    expect(first).toHaveTextContent('예시몰 A')
    expect(within(first).getByRole('img', { name: '최근 14일 중 1일 재고 있음, 지금 재고 있음' })).toBeInTheDocument()
    expect(first).toHaveTextContent('₩450,000')
    expect(within(first).getByText('90일 최저가')).toBeInTheDocument()
    expect(within(second).getByText('품절')).toBeInTheDocument()
    expect(within(second).getByText('가격 정보 없음')).toBeInTheDocument()
    expect(within(second).queryByText('90일 최저가')).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'RTX 5060' })).toHaveAttribute('aria-current', 'page')
  })

  it('메모리 용량을 알면 판매처 옆에 보여 주고, 모르면 아무것도 쓰지 않는다 (#251)', async () => {
    renderApp('/products/rtx5060', routes(guest, {
      'GET /api/v1/products?model=rtx5060': ok([item({ ...inStock, memoryGb: 16 }), item(soldOut)]),
    }))

    const [known, unknown] = await rows()
    expect(within(known).getByText('16GB').closest('p')).toHaveTextContent('예시몰 A 16GB')
    expect(unknown).not.toHaveTextContent('GB')
    expect(unknown).not.toHaveTextContent('null')
  })

  it('모델 요약은 홈과 같은 값(모델 목록과 시세)을 쓴다', async () => {
    // 체험 상품처럼 목록에는 더 싼 상품이 있어도 요약은 서버가 준 최저가를 보여 준다
    renderApp('/products/rtx5060', routes(guest, {
      'GET /api/v1/products?model=rtx5060': ok([item(product(13, '체험', { price: 300_000 })), ...products]),
    }))

    await rows()
    expect(summary()).toHaveTextContent('RTX 5060 재고 1개')
    expect(summary()).toHaveTextContent('₩450,000부터')
    expect(summary()).toHaveTextContent('최근 30일 ₩880,000 ~ ₩950,000')
  })

  it('/products는 첫 모델로 가고, 뒤로 가기는 막히지 않는다', async () => {
    renderApp('/', routes(guest, {
      'GET /api/v1/products?model=rtx3050': ok([item(product(1, '지포스 RTX 3050 A'))]),
    }), <Back />)

    await userEvent.click(within(screen.getByRole('navigation', { name: '메뉴' })).getByRole('link', { name: '상품' }))
    expect(await names()).toEqual(['지포스 RTX 3050 A'])
    expect(screen.getByRole('heading', { name: '그래픽카드' })).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: '브라우저 뒤로' }))
    expect(await screen.findByRole('heading', { name: /기다리던 그래픽카드/ })).toBeInTheDocument()
  })

  describe('조건, 순서, 쪽', () => {
    // 재고 있는 것 11개(비싼 것부터 번호가 크다), 품절 1개
    const many = [
      ...Array.from({ length: 11 }, (_, i) => item(product(100 + i, `상품${i + 1}`, { price: 500_000 + i * 1000 }))),
      item(product(200, '품절 상품', { availability: 0, price: 100_000 })),
    ]
    const list = { 'GET /api/v1/products?model=rtx5060': ok(many), 'GET /api/v1/product-stores/100': { status: 500 } }
    const page = (name: string) => within(screen.getByRole('navigation', { name: '페이지' })).getByRole('button', { name })

    it('10개씩 나눠 보여 주고, 조건이나 순서를 바꾸면 1쪽으로 간다', async () => {
      renderApp('/products/rtx5060', routes(guest, list))

      expect(await names()).toHaveLength(10)
      expect(screen.getByText(/^상품 12개, .+ 확인$/)).toBeInTheDocument()
      await userEvent.click(page('2'))
      expect(await names()).toEqual(['상품11', '품절 상품'])

      await userEvent.selectOptions(screen.getByLabelText('순서'), '가격 낮은 순')
      expect((await names())[0]).toBe('품절 상품')
      expect(page('1')).toHaveAttribute('aria-current', 'page')

      await userEvent.click(page('2'))
      await userEvent.click(screen.getByLabelText('재고 있는 것만'))
      expect(screen.getByText(/^상품 11개, /)).toBeInTheDocument()
      expect((await names())[0]).toBe('상품1')
      expect(page('1')).toHaveAttribute('aria-current', 'page')
    })

    it('상세에 갔다가 돌아오거나 주소로 바로 열어도 그대로다', async () => {
      renderApp('/products/rtx5060?stock=1&sort=price&page=2', routes(guest, list), <Back />)

      expect(await names()).toEqual(['상품11'])
      expect(screen.getByLabelText('재고 있는 것만')).toBeChecked()
      expect(screen.getByLabelText('순서')).toHaveValue('price')

      await userEvent.click(screen.getByRole('link', { name: '상품11' }))
      expect(screen.queryByRole('list', { name: '상품' })).not.toBeInTheDocument()
      await userEvent.click(screen.getByRole('button', { name: '브라우저 뒤로' }))
      expect(await names()).toEqual(['상품11'])
      expect(page('2')).toHaveAttribute('aria-current', 'page')
    })

    it.each([['99', '2'], ['0', '1'], ['-3', '1'], ['abc', '1']])('주소의 쪽 번호가 %s이면 %s쪽을 보여 준다', async (given, shown) => {
      renderApp(`/products/rtx5060?page=${given}`, routes(guest, list))

      await rows()
      expect(page(shown)).toHaveAttribute('aria-current', 'page')
    })

    it('조건이나 순서를 바꾸면 보던 자리에 있고, 상세로 가면 맨 위에서 시작한다', async () => {
      const scrollTo = vi.spyOn(window, 'scrollTo').mockImplementation(() => {})
      renderApp('/products/rtx5060', routes(guest, list))
      await rows()

      await userEvent.click(screen.getByLabelText('재고 있는 것만'))
      expect(screen.getByLabelText('재고 있는 것만')).toBeChecked()
      await userEvent.selectOptions(screen.getByLabelText('순서'), '가격 낮은 순')
      expect(scrollTo).not.toHaveBeenCalled()

      await userEvent.click((await rows()).map((row) => within(row).getByRole('link'))[0])
      expect(scrollTo).toHaveBeenCalledExactlyOnceWith(0, 0)
    })

    it('모델을 바꿔도 조건과 순서는 두고 1쪽부터 보여 준다', async () => {
      renderApp('/products/rtx5060?stock=1&sort=price&page=2', routes(guest, list))

      expect(await screen.findByRole('link', { name: 'RTX 3050' })).toHaveAttribute('href', '/products/rtx3050?stock=1&sort=price')
    })

    it('비로그인이 알림 받기를 누르고 로그인하면 조건과 쪽까지 그대로 돌아온다', async () => {
      renderApp('/products/rtx5060?stock=1&page=2', routes(guest, { ...list, 'POST /api/v1/auth/login': ok(member) }))

      await clickFirstTrackButton()
      await userEvent.type(await screen.findByLabelText('이메일'), 'user1@test.com')
      await userEvent.type(screen.getByLabelText('비밀번호'), 'pw')
      await userEvent.click(screen.getByRole('button', { name: '로그인' }))
      expect(await names()).toEqual(['상품11'])
    })

    describe('메모리 용량 (#253)', () => {
      const twelve = Array.from({ length: 12 }, (_, i) => item(product(100 + i, `16기가 ${i + 1}`, { memoryGb: 16 })))
      const both = {
        'GET /api/v1/product-models': ok([model('rtx5060ti', 'RTX 5060 Ti')]),
        'GET /api/v1/products?model=rtx5060ti': ok([...twelve, item(product(1, '8기가', { memoryGb: 8 })), item(product(2, '용량 모름'))]),
      }

      it('용량이 둘인 모델에서만 고를 수 있고, 고르면 1쪽부터 그 용량만 보여 준다', async () => {
        renderApp('/products/rtx5060ti?page=2', routes(guest, both))
        expect(await names()).toEqual(['16기가 11', '16기가 12', '8기가', '용량 모름'])

        await userEvent.selectOptions(await screen.findByLabelText('메모리'), '16GB')
        expect(await names()).toEqual(twelve.slice(0, 10).map((i) => i.product.productName))
        expect(screen.getByText(/^상품 12개/)).toBeInTheDocument()
        expect(screen.getByRole('link', { name: '모델 비교하기' })).toHaveAttribute('href', '/compare?card=rtx5060ti-16')

        await userEvent.selectOptions(screen.getByLabelText('메모리'), '전체')
        expect(screen.getByText(/^상품 14개/)).toBeInTheDocument()
      })

      describe('위의 요약도 그 용량의 값이다 (#288)', () => {
        // 전체는 8GB의 싼 값, 16GB는 카드와 용량별 시세의 값
        const whole = ['RTX 5060 Ti 재고 4개', '₩625,000부터', '최근 30일 ₩610,000 ~ ₩650,000']
        const only16 = ['RTX 5060 Ti 16GB 재고 2개', '₩699,000부터', '최근 30일 ₩690,000 ~ ₩720,000']
        const line = () => summary().querySelector('path')?.getAttribute('d')
        const withTrends = {
          ...both,
          'GET /api/v1/product-models': ok([model('rtx5060ti', 'RTX 5060 Ti', { inStockCount: 4, lowestPrice: 625_000 }), models[1]]),
          'GET /api/v1/product-models/price-trends': ok([
            trend('rtx5060ti', { lowestPrice: 610_000, highestPrice: 650_000, dailyLowestPrices: Array(30).fill(610_000) }),
            trend('rtx5060ti', { memoryGb: 8, lowestPrice: 610_000, highestPrice: 650_000, dailyLowestPrices: Array(30).fill(610_000) }),
            trend('rtx5060ti', { memoryGb: 16, lowestPrice: 690_000, highestPrice: 720_000, dailyLowestPrices: [690_000, ...Array(29).fill(720_000)] }),
            trend('rtx5060'),
          ]),
        }
        const expectSummary = (texts: string[]) => texts.forEach((text) => expect(summary()).toHaveTextContent(text))

        it('고르면 이름, 재고 수, 최저가, 30일 시세가 모두 바뀌고, 전체로 돌리면 돌아온다', async () => {
          renderApp('/products/rtx5060ti', routes(guest, withTrends))
          await rows()
          expectSummary(whole)
          const wholeLine = line()

          await userEvent.selectOptions(await screen.findByLabelText('메모리'), '16GB')
          expectSummary(only16)
          expect(line()).not.toBe(wholeLine)

          await userEvent.selectOptions(screen.getByLabelText('메모리'), '전체')
          expectSummary(whole)
          expect(summary()).not.toHaveTextContent('16GB')
          expect(line()).toBe(wholeLine)
        })

        it('주소로 바로 열어도 같고, 용량 목록을 받기 전에 전체 값을 보여 주지 않는다', async () => {
          const fetchMock = renderApp('/about', routes(guest, withTrends), <Link to="/products/rtx5060ti?memory=16">바로 열기</Link>)
          // 용량 목록의 답만 풀어 줄 때까지 붙잡는다
          const reply = fetchMock.getMockImplementation()!
          let release = () => {}
          const held = new Promise<void>((resolve) => (release = resolve))
          fetchMock.mockImplementation(async (url, init) => {
            if (url.endsWith('/cards')) await held
            return reply(url, init)
          })
          await userEvent.click(screen.getByRole('link', { name: '바로 열기' }))
          await screen.findByRole('link', { name: 'RTX 5060 Ti' })
          await new Promise((r) => setTimeout(r, 50)) // 시세까지 받을 때를 준다
          expect(summary()).toHaveTextContent(/^$/)
          expect(line()).toBeUndefined()

          release()
          await rows()
          expectSummary(only16)
        })

        it('그 용량이 모두 품절이면 다른 용량에 재고가 있어도 모두 품절이다', async () => {
          renderApp('/products/rtx5060ti?memory=16', routes(guest, {
            ...withTrends,
            'GET /api/v1/product-models/cards': ok(cards.map((c) => (c.name === 'RTX 5060 Ti 16GB' ? { ...c, inStockCount: 0, lowestPrice: null } : c))),
          }))
          await rows()
          expectSummary(['RTX 5060 Ti 16GB 품절', '모두 품절', '최근 30일 ₩690,000 ~ ₩720,000'])
        })

        it('다른 모델로 옮기면 그 모델의 값이다', async () => {
          renderApp('/products/rtx5060ti?memory=16', routes(guest, withTrends))
          await rows()
          await userEvent.click(screen.getByRole('link', { name: 'RTX 5060' }))
          expect(await names()).toEqual(['지포스 RTX 5060 A', '지포스 RTX 5060 B'])
          expectSummary(['RTX 5060 재고 1개', '₩450,000부터', '최근 30일 ₩880,000 ~ ₩950,000'])
        })

        it('새로고침하면 용량별 값도 다시 받는다', async () => {
          let now = cards
          renderApp('/products/rtx5060ti?memory=16', routes(guest, { ...withTrends, 'GET /api/v1/product-models/cards': () => ok(now) }))
          await rows()
          expectSummary(only16)

          now = cards.map((c) => (c.name === 'RTX 5060 Ti 16GB' ? { ...c, inStockCount: 1, lowestPrice: 705_000 } : c))
          await userEvent.click(screen.getByRole('button', { name: '새로고침' }))
          await waitFor(() => expectSummary(['RTX 5060 Ti 16GB 재고 1개', '₩705,000부터']))
        })
      })

      it('주소로 바로 열면 고른 용량만 보여 준다', async () => {
        renderApp('/products/rtx5060ti?memory=8', routes(guest, both))
        expect(await names()).toEqual(['8기가'])
      })

      it('용량이 하나인 모델은 고르는 칸이 없고, 주소에 있어도 걸러지지 않는다', async () => {
        renderApp('/products/rtx5060?memory=16', routes(guest))
        expect(await names()).toEqual(['지포스 RTX 5060 A', '지포스 RTX 5060 B'])
        expect(screen.queryByLabelText('메모리')).not.toBeInTheDocument()
        expect(screen.getByRole('link', { name: '모델 비교하기' })).toHaveAttribute('href', '/compare?card=rtx5060')
      })

      it('그 용량의 상품이 없으면 품절이라고 하지 않는다', async () => {
        renderApp('/products/rtx5060ti?memory=8', routes(guest, { ...both, 'GET /api/v1/products?model=rtx5060ti': ok(twelve) }))
        expect(await screen.findByText('8GB 상품이 없습니다.')).toBeInTheDocument()
      })
    })

    it('재고 있는 상품이 없으면 조건을 끄라고 안내한다', async () => {
      renderApp('/products/rtx5060?stock=1', routes(guest, { 'GET /api/v1/products?model=rtx5060': ok([products[1]]) }))

      expect(await screen.findByText(/지금은 모두 품절입니다\./)).toBeInTheDocument()
      await userEvent.click(screen.getByLabelText('재고 있는 것만'))
      expect(await names()).toEqual(['지포스 RTX 5060 B'])
    })
  })

  it.each([
    ['비로그인', guest],
    ['로그인', member],
  ])('%s: 로그인 확인(auth/me)은 화면당 한 번만 요청한다 (#106)', async (_, me) => {
    const fetchMock = renderApp('/products/rtx5060', routes(me))

    await screen.findByText('지포스 RTX 5060 A')
    await new Promise((r) => setTimeout(r, 50)) // 행이 생긴 뒤 붙는 구독의 재요청까지 기다린다
    const meCalls = fetchMock.mock.calls.filter(([url]) => url === '/api/v1/auth/me')
    expect(meCalls).toHaveLength(1)
  })

  it('마지막으로 확인한 때를 보여 주고, 새로고침하면 목록과 요약을 함께 다시 받는다 (#142)', async () => {
    const checked = new Date(Date.now() - 12 * 60_000)
    const local = new Date(checked.getTime() - checked.getTimezoneOffset() * 60_000).toISOString().slice(0, 19)
    const fetchMock = renderApp('/products/rtx5060', routes(guest, {
      'GET /api/v1/products?model=rtx5060': ok([item({ ...inStock, lastUpdated: local }), item({ ...soldOut, lastUpdated: '2026-12-01T09:00:00' })]),
    }))

    expect(await screen.findByText('상품 2개, 12분 전 확인')).toBeInTheDocument()
    fetchMock.mockClear()
    await userEvent.click(screen.getByRole('button', { name: '새로고침' }))
    expect(fetchMock.mock.calls.map(([url]) => url)).toEqual([
      '/api/v1/products?model=rtx5060', '/api/v1/product-models', '/api/v1/product-models/cards', '/api/v1/product-models/price-trends',
    ])
  })

  it('오래 확인되지 않은 상품은 확인 안 됨으로 보이고, 살 수 있는 상품이 없으면 모두 품절이다 (#142)', async () => {
    renderApp('/products/rtx5060', routes(guest, {
      'GET /api/v1/products?model=rtx5060': ok([item({ ...inStock, stale: true })]),
      'GET /api/v1/product-models': ok([models[0], model('rtx5060', 'RTX 5060', { inStockCount: 0, lowestPrice: null })]),
    }))

    expect(await screen.findByText('확인 안 됨')).toBeInTheDocument()
    expect(screen.queryByText('재고 있음')).not.toBeInTheDocument()
    expect(summary()).toHaveTextContent('모두 품절')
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

    expect(await screen.findByText('아직 다루지 않는 그래픽카드예요')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '상품 보기' })).toHaveAttribute('href', '/products')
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

    expect(await screen.findByText('지포스 RTX 5060 A')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '레이더' })).toBeInTheDocument()
  })

  it('회원은 내 상품에 넣는다', async () => {
    let sent: unknown
    renderApp('/products/rtx5060', routes(member, {
      'POST /api/v1/members/me/interests': (init) => {
        sent = JSON.parse(String(init?.body))
        return { status: 201, body: { success: true, data: null } }
      },
    }))

    await clickFirstTrackButton()

    expect(await screen.findByText(/^내 상품에 넣었습니다\./)).toHaveClass('sr-only') // 버튼 글자로 이미 보이므로 화면 읽기 프로그램에만 알린다
    expect(sent).toEqual({ productStoreId: 11 })
  })

  it('배포된 사이트에서 체험 상품을 등록하면 자동으로 해제된다고 바로 알려 준다 (#201)', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/products/rtx5060', routes(member, {
      'GET /api/v1/products?model=rtx5060': ok([item({ ...inStock, productUrl: 'https://demo/about?item=rtx5060-fast' }), products[1]]),
      'POST /api/v1/members/me/interests': { status: 201, body: { success: true, data: null } },
    }))

    // 요약에서 빠진 상품이라 재고가 있어도 맨 뒤에 있다
    const [normal, trial] = (await rows()).map((row) => within(row).getByRole('button', { name: '알림 받기' }))
    await waitFor(() => expect(trial).toBeEnabled())
    await userEvent.click(trial)
    expect(await screen.findByText(/재고가 들어오면 한 번 알리고 자동으로 해제합니다\./)).not.toHaveClass('sr-only')

    await waitFor(() => expect(normal).toBeEnabled())
    await userEvent.click(normal)
    expect(await screen.findByText(/^내 상품에 넣었습니다\./)).not.toHaveTextContent('해제')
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
