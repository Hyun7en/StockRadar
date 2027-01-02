import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { cards, item, model, product, trend } from '../test/home'
import { Link, useNavigate } from 'react-router'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'
import type { Product } from '../api/products'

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

/** 제품 카드. 카드 안의 판매처 줄은 빼고 센다 */
const rows = async () => Array.from((await screen.findByRole('list', { name: '제품' })).children as HTMLCollectionOf<HTMLElement>)
const nameLink = (row: HTMLElement) => within(within(row).getByRole('heading')).getByRole('link')
const names = async () => (await rows()).map((row) => nameLink(row).textContent)
const sellers = (row: HTMLElement) => within(row).getAllByRole('listitem')
const modelNav = () => within(screen.getByRole('navigation', { name: '모델' }))
/** 위쪽의 모델 칸. 이름 뒤에 최저가가 함께 읽힌다 */
const modelLink = (name: string) => modelNav().findByRole('link', { name: new RegExp(`^${name} (₩|품절)`) })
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
  const button = (await screen.findAllByRole('button', { name: /알림 받기$/ }))[0]
  await waitFor(() => expect(button).toBeEnabled())
  await userEvent.click(button)
}

describe('모델별 제품 화면', () => {
  it('카드마다 판매처, 14일 재고, 가격을 보여 주고 이름은 상세로 간다', async () => {
    renderApp('/products/rtx5060', routes(guest, {
      'GET /api/v1/products?model=rtx5060': ok([item(inStock, null, [...Array(13).fill(0), 60], true), products[1]]),
    }))

    const [first, second] = await rows()
    expect(nameLink(first)).toHaveAttribute('href', '/product-stores/11')
    expect(within(first).getByRole('link', { name: '예시몰 A' })).toHaveAttribute('href', '/product-stores/11')
    expect(within(first).getByText('판매처 1곳')).toBeInTheDocument()
    expect(within(first).getByRole('img', { name: '최근 14일 중 1일 재고 있음, 지금 재고 있음' })).toBeInTheDocument()
    expect(first).toHaveTextContent('₩450,000')
    expect(within(first).getByText('90일 최저가')).toBeInTheDocument()
    expect(within(second).getByText('품절')).toBeInTheDocument()
    expect(within(second).queryByText('가격 정보 없음')).not.toBeInTheDocument() // 품절이면 품절만 쓴다
    expect(within(second).queryByText('90일 최저가')).not.toBeInTheDocument()
    expect(await modelLink('RTX 5060')).toHaveAttribute('aria-current', 'page')
    expect(await modelLink('RTX 5060')).toHaveTextContent('RTX 5060 ₩450,000')
  })

  it('같은 카드를 파는 판매처를 한 칸에 모으고, 버튼은 어느 판매처인지 이름으로 구분한다 (#354)', async () => {
    const sameCard = (id: number, storeName: string, over: Partial<Product>) => item(product(id, '지포스 RTX 5060 듀얼팬', { productId: 1, memoryGb: 8, storeName, ...over }))
    renderApp('/products/rtx5060', routes(member, {
      'GET /api/v1/products?model=rtx5060': ok([
        sameCard(11, '예시몰 A', { price: 470_000 }),
        sameCard(12, '예시몰 B', { price: 440_000, availability: 0 }),
        sameCard(13, '예시몰 C', { price: 450_000 }),
        sameCard(14, '예시몰 D', { price: null }),
      ]),
      'GET /api/v1/members/me/interests/summary': ok([{ productStoreId: 11, targetPrice: null }]),
    }))

    const [card, ...others] = await rows()
    expect(others).toHaveLength(0)
    expect(screen.getByText(/^제품 1개, /)).toBeInTheDocument()
    expect(within(card).getByText('8GB, 판매처 4곳')).toBeInTheDocument()
    expect(nameLink(card)).toHaveAttribute('href', '/product-stores/13') // 살 수 있는 곳 중 가장 싼 곳
    expect(sellers(card).map((s) => s.querySelector('p')!.textContent)).toEqual(['₩450,000 재고 있음', '₩470,000 재고 있음', '가격 정보 없음 재고 있음', '₩440,000 품절'])
    expect(await within(card).findByRole('button', { name: '예시몰 A 알림 받는 중' })).toHaveTextContent(/^알림 받는 중/)
    expect(within(card).getByRole('button', { name: '예시몰 C 알림 받기' })).toBeInTheDocument()
  })

  it('메모리 용량을 알면 이름 아래에 보여 주고, 모르면 아무것도 쓰지 않는다 (#251)', async () => {
    renderApp('/products/rtx5060', routes(guest, {
      'GET /api/v1/products?model=rtx5060': ok([item({ ...inStock, memoryGb: 16 }), item(soldOut)]),
    }))

    const [known, unknown] = await rows()
    expect(within(known).getByText('16GB, 판매처 1곳')).toBeInTheDocument()
    expect(unknown).not.toHaveTextContent('GB')
    expect(unknown).not.toHaveTextContent('null')
  })

  it('모델 요약은 홈과 같은 값(모델 목록과 시세)을 쓴다', async () => {
    // 체험 제품처럼 목록에는 더 싼 제품이 있어도 요약은 서버가 준 최저가를 보여 준다
    renderApp('/products/rtx5060', routes(guest, {
      'GET /api/v1/products?model=rtx5060': ok([item(product(13, '체험', { price: 300_000 })), ...products]),
    }))

    await rows()
    expect(summary()).toHaveTextContent('RTX 5060 재고 1개')
    expect(summary()).toHaveTextContent('₩450,000부터')
    expect(summary()).toHaveTextContent('최근 30일 최저가 ₩880,000 ~ ₩950,000')
  })

  it.each([
    ['지금이 가장 싸면', 880_000, 1, '최근 30일 중 가장 쌉니다.'],
    ['더 쌌던 날이 있으면', 900_000, 1, '30일 중 가장 쌀 때보다 ₩20,000 비쌉니다.'],
  ])('%s 지금 값이 30일 중 어디쯤인지 말해 준다 (#354)', async (_, lowestPrice, inStockCount, text) => {
    renderApp('/products/rtx5060', routes(guest, {
      'GET /api/v1/product-models': ok([models[0], model('rtx5060', 'RTX 5060', { inStockCount, lowestPrice })]),
    }))
    expect(await within(summary()).findByText(text)).toBeInTheDocument()
  })

  it('/products는 첫 모델로 가고, 뒤로 가기는 막히지 않는다', async () => {
    renderApp('/', routes(guest, {
      'GET /api/v1/products?model=rtx3050': ok([item(product(1, '지포스 RTX 3050 A'))]),
    }), <Back />)

    const menu = within(screen.getByRole('navigation', { name: '메뉴' }))
    await userEvent.click(menu.getByRole('button', { name: '제품' }))
    await userEvent.click(menu.getByRole('link', { name: '그래픽카드' }))
    expect(await names()).toEqual(['지포스 RTX 3050 A'])
    expect(screen.getByRole('heading', { name: '그래픽카드' })).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: '브라우저 뒤로' }))
    expect(await screen.findByRole('heading', { name: /기다리던 그래픽카드/ })).toBeInTheDocument()
  })

  describe('조건, 순서, 더 보기', () => {
    // 재고 있는 것 25개(비싼 것부터 번호가 크다), 품절 1개
    const many = [
      ...Array.from({ length: 25 }, (_, i) => item(product(100 + i, `제품${i + 1}`, { price: 500_000 + i * 1000 }))),
      item(product(200, '품절 제품', { availability: 0, price: 100_000 })),
    ]
    const list = { 'GET /api/v1/products?model=rtx5060': ok(many), 'GET /api/v1/product-stores/100': { status: 500 }, 'GET /api/v1/product-stores/112': { status: 500 } }
    const more = () => screen.queryByRole('button', { name: '더 보기' })

    it('12개씩 더 보고, 초점은 새로 나온 첫 카드로 간다. 조건이나 순서를 바꾸면 12개로 돌아간다 (#354)', async () => {
      renderApp('/products/rtx5060', routes(guest, list))

      expect(await names()).toHaveLength(12)
      expect(screen.getByText(/^제품 26개, .+ 확인$/)).toBeInTheDocument()
      expect(screen.getByText('26개 중 12개를 봤습니다.')).toBeInTheDocument()
      await userEvent.click(more()!)
      expect(await names()).toHaveLength(24)
      expect(screen.getByRole('link', { name: '제품13' })).toHaveFocus()

      await userEvent.click(more()!)
      expect((await names()).slice(24)).toEqual(['제품25', '품절 제품'])
      expect(screen.getByText('제품 26개를 모두 봤습니다.')).toBeInTheDocument()
      expect(more()).not.toBeInTheDocument()

      await userEvent.click(screen.getByLabelText('재고 있는 것만'))
      expect(screen.getByText(/^제품 25개, /)).toBeInTheDocument()
      expect(await names()).toHaveLength(12)

      await userEvent.click(more()!)
      await userEvent.selectOptions(screen.getByLabelText('순서'), '최근 들어온 순')
      expect(await names()).toHaveLength(12)
    })

    it('상세에 갔다가 돌아오거나 주소로 바로 열어도 펼친 만큼 그대로다', async () => {
      renderApp('/products/rtx5060?stock=1&sort=recent', routes(guest, list), <Back />)

      expect(await names()).toHaveLength(12)
      expect(screen.getByLabelText('재고 있는 것만')).toBeChecked()
      expect(screen.getByLabelText('순서')).toHaveValue('recent')
      await userEvent.click(more()!)

      await userEvent.click(screen.getByRole('link', { name: '제품13' }))
      expect(screen.queryByRole('list', { name: '제품' })).not.toBeInTheDocument()
      await userEvent.click(screen.getByRole('button', { name: '브라우저 뒤로' }))
      expect(await names()).toHaveLength(24)
      expect(screen.getByLabelText('순서')).toHaveValue('recent')
    })

    it.each(['show=0', 'show=-3', 'show=abc', 'page=2', 'sort=price&page=2', 'sort=stock'])('주소가 %s이면 무시하고 처음 12개를 가격 낮은 순으로 연다', async (search) => {
      renderApp(`/products/rtx5060?${search}`, routes(guest, list))

      expect(await names()).toEqual(many.slice(0, 12).map((i) => i.product.productName))
      expect(screen.getByLabelText('순서')).toHaveValue('price')
    })

    it('최근 들어온 순과 가격 많이 내린 순은 그 까닭을 판매처마다 보여 준다 (#354)', async () => {
      const ago = (hours: number) => {
        const at = new Date(Date.now() - hours * 3_600_000)
        return new Date(at.getTime() - at.getTimezoneOffset() * 60_000).toISOString().slice(0, 19)
      }
      renderApp('/products/rtx5060', routes(guest, {
        'GET /api/v1/products?model=rtx5060': ok([
          { ...item(product(1, '싼 것', { price: 400_000 }), ago(50)), priceMonthAgo: 390_000 },
          { ...item(product(2, '내린 것', { price: 450_000 })), priceMonthAgo: 480_000 },
          item(product(3, '들어온 것', { price: 470_000 }), ago(2)),
        ]),
      }))
      expect(await names()).toEqual(['싼 것', '내린 것', '들어온 것'])
      expect(screen.queryByText(/들어옴|내림/)).not.toBeInTheDocument()

      await userEvent.selectOptions(screen.getByLabelText('순서'), '최근 들어온 순')
      expect(await names()).toEqual(['들어온 것', '싼 것', '내린 것'])
      expect(screen.getAllByText(/들어옴$/).map((p) => p.textContent)).toEqual(['2시간 전 들어옴', '2일 전 들어옴'])

      await userEvent.selectOptions(screen.getByLabelText('순서'), '가격 많이 내린 순')
      expect(await names()).toEqual(['내린 것', '싼 것', '들어온 것'])
      expect(screen.getAllByText(/내림$/).map((p) => p.textContent)).toEqual(['30일 전보다 ₩30,000 내림'])
    })

    it('조건이나 순서를 바꾸면 보던 자리에 있고, 상세로 가면 맨 위에서 시작한다', async () => {
      const scrollTo = vi.spyOn(window, 'scrollTo').mockImplementation(() => {})
      renderApp('/products/rtx5060', routes(guest, list))
      await rows()

      await userEvent.click(screen.getByLabelText('재고 있는 것만'))
      expect(screen.getByLabelText('재고 있는 것만')).toBeChecked()
      await userEvent.selectOptions(screen.getByLabelText('순서'), '최근 들어온 순')
      expect(scrollTo).not.toHaveBeenCalled()

      await userEvent.click(nameLink((await rows())[0]))
      expect(scrollTo).toHaveBeenCalledExactlyOnceWith(0, 0)
    })

    it('모델을 바꿔도 조건과 순서는 두고 처음 12개부터 보여 준다', async () => {
      renderApp('/products/rtx5060?stock=1&sort=drop&show=24', routes(guest, list))

      expect(await modelLink('RTX 3050')).toHaveAttribute('href', '/products/rtx3050?stock=1&sort=drop')
    })

    it('비로그인이 알림 받기를 누르고 로그인하면 조건과 펼친 만큼까지 그대로 돌아온다', async () => {
      renderApp('/products/rtx5060?stock=1&show=24', routes(guest, { ...list, 'POST /api/v1/auth/login': ok(member) }))

      await clickFirstTrackButton()
      await userEvent.type(await screen.findByLabelText('이메일'), 'user1@test.com')
      await userEvent.type(screen.getByLabelText('비밀번호'), 'pw')
      await userEvent.click(screen.getByRole('button', { name: '로그인' }))
      expect(await names()).toHaveLength(24)
      expect(screen.getByLabelText('재고 있는 것만')).toBeChecked()
    })

    describe('메모리 용량 (#253)', () => {
      const sixteens = Array.from({ length: 13 }, (_, i) => item(product(100 + i, `16기가 ${i + 1}`, { memoryGb: 16 })))
      const both = {
        'GET /api/v1/product-models': ok([model('rtx5060ti', 'RTX 5060 Ti')]),
        'GET /api/v1/products?model=rtx5060ti': ok([...sixteens, item(product(1, '8기가', { memoryGb: 8 })), item(product(2, '용량 모름'))]),
      }

      it('용량이 둘인 모델에서만 고를 수 있고, 고르면 처음 12개부터 그 용량만 보여 준다', async () => {
        renderApp('/products/rtx5060ti?show=24', routes(guest, both))
        expect((await names()).slice(11)).toEqual(['16기가 12', '16기가 13', '8기가', '용량 모름'])

        await userEvent.selectOptions(await screen.findByLabelText('메모리'), '16GB')
        expect(await names()).toEqual(sixteens.slice(0, 12).map((i) => i.product.productName))
        expect(screen.getByText(/^제품 13개/)).toBeInTheDocument()
        expect(screen.getByRole('link', { name: '모델 비교하기' })).toHaveAttribute('href', '/compare?card=rtx5060ti-16')

        await userEvent.selectOptions(screen.getByLabelText('메모리'), '전체')
        expect(screen.getByText(/^제품 15개/)).toBeInTheDocument()
      })

      describe('위의 요약도 그 용량의 값이다 (#288)', () => {
        // 전체는 8GB의 싼 값, 16GB는 카드와 용량별 시세의 값
        const whole = ['RTX 5060 Ti 재고 4개', '₩625,000부터', '최근 30일 최저가 ₩610,000 ~ ₩650,000']
        const only16 = ['RTX 5060 Ti 16GB 재고 2개', '₩699,000부터', '최근 30일 최저가 ₩690,000 ~ ₩720,000']
        const line = () => summary().querySelector('path:last-of-type')?.getAttribute('d')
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
          await modelLink('RTX 5060 Ti')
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
          expectSummary(['RTX 5060 Ti 16GB 품절', '모두 품절', '최근 30일 최저가 ₩690,000 ~ ₩720,000'])
        })

        it('다른 모델로 옮기면 그 모델의 값이다', async () => {
          renderApp('/products/rtx5060ti?memory=16', routes(guest, withTrends))
          await rows()
          await userEvent.click(await modelLink('RTX 5060'))
          expect(await names()).toEqual(['지포스 RTX 5060 A', '지포스 RTX 5060 B'])
          expectSummary(['RTX 5060 재고 1개', '₩450,000부터', '최근 30일 최저가 ₩880,000 ~ ₩950,000'])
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

      it('그 용량의 제품이 없으면 품절이라고 하지 않는다', async () => {
        renderApp('/products/rtx5060ti?memory=8', routes(guest, { ...both, 'GET /api/v1/products?model=rtx5060ti': ok(sixteens) }))
        expect(await screen.findByText('8GB 제품이 없습니다.')).toBeInTheDocument()
      })
    })

    it('재고 있는 제품이 없으면 조건을 끄라고 안내한다', async () => {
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

    expect(await screen.findByText('제품 2개, 12분 전 확인')).toBeInTheDocument()
    fetchMock.mockClear()
    await userEvent.click(screen.getByRole('button', { name: '새로고침' }))
    expect(fetchMock.mock.calls.map(([url]) => url)).toEqual([
      '/api/v1/products?model=rtx5060', '/api/v1/product-models', '/api/v1/product-models/cards', '/api/v1/product-models/price-trends',
    ])
  })

  it('오래 확인되지 않은 제품은 확인 안 됨으로 보이고, 살 수 있는 제품이 없으면 모두 품절이다 (#142)', async () => {
    renderApp('/products/rtx5060', routes(guest, {
      'GET /api/v1/products?model=rtx5060': ok([item({ ...inStock, stale: true })]),
      'GET /api/v1/product-models': ok([models[0], model('rtx5060', 'RTX 5060', { inStockCount: 0, lowestPrice: null })]),
    }))

    expect(await screen.findByText('확인 안 됨')).toBeInTheDocument()
    expect(screen.queryByText('재고 있음')).not.toBeInTheDocument()
    expect(summary()).toHaveTextContent('모두 품절')
  })

  it('제품이 하나도 없는 모델은 모델 칸과 요약에서 품절이 아니라 제품 없음이다 (#433)', async () => {
    renderApp('/products/rtx5060', routes(guest, {
      'GET /api/v1/products?model=rtx5060': ok([]),
      'GET /api/v1/product-models': ok([models[0], model('rtx5060', 'RTX 5060', { productCount: 0, inStockCount: 0, lowestPrice: null })]),
    }))

    expect(await modelNav().findByRole('link', { name: 'RTX 5060 제품 없음' })).toBeInTheDocument()
    expect(summary()).toHaveTextContent('제품 없음')
    expect(await screen.findByText('판매 중인 제품이 없습니다.')).toBeInTheDocument()
    expect(screen.queryByText(/품절/)).not.toBeInTheDocument()
  })

  it('휴대폰의 모델 버튼은 누르면 모델을 펼치고, 고르면 닫혀 초점이 돌아온다 (#354)', async () => {
    renderApp('/products/rtx5060', routes(guest, { 'GET /api/v1/products?model=rtx3050': ok([]) }))
    const button = await screen.findByRole('button', { name: 'RTX 5060, 모델 바꾸기' })
    expect(button).toHaveAttribute('aria-expanded', 'false')
    await userEvent.click(button)
    expect(button).toHaveAttribute('aria-expanded', 'true')

    await userEvent.click(await modelLink('RTX 3050'))
    const changed = await screen.findByRole('button', { name: 'RTX 3050, 모델 바꾸기' })
    expect(changed).toHaveAttribute('aria-expanded', 'false')
    expect(changed).toHaveFocus()
  })

  describe('따라오는 줄 (#354)', () => {
    /** 요약이 헤더 위로 지나갔는지를 알리는 함수 */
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
    const findBar = () => screen.findByRole('region', { name: '보고 있는 모델' })
    const bar = () => screen.queryByRole('region', { name: '보고 있는 모델' })
    const open = async (path = '/products/rtx5060') => {
      renderApp(path, routes(guest, { 'GET /api/v1/products?model=rtx3050': ok([item(product(1, '지포스 RTX 3050 A'))]) }))
      await rows()
      await modelLink('RTX 5060')
    }

    it('요약이 지나간 동안에만 있고, 요약과 같은 값을 보여 준다', async () => {
      await open()
      expect(bar()).not.toBeInTheDocument()

      pass(true)
      expect(bar()).toHaveTextContent('RTX 5060₩450,000부터재고 1개')
      pass(false)
      expect(bar()).not.toBeInTheDocument()
    })

    it('조건과 순서는 위의 칸과 같은 상태다', async () => {
      await open()
      pass(true)
      await userEvent.click(within(await findBar()).getByLabelText('재고 있는 것만'))
      await userEvent.selectOptions(within(await findBar()).getByLabelText('순서'), '가격 많이 내린 순')

      expect(await names()).toEqual(['지포스 RTX 5060 A'])
      pass(false)
      expect(screen.getByLabelText('재고 있는 것만')).toBeChecked()
      expect(screen.getByLabelText('순서')).toHaveValue('drop')
    })

    it('모델을 바꾸면 맨 위로 튀지 않고 새 목록의 처음으로 간다. 위의 칸에서 바꾸면 맨 위로 간다', async () => {
      const scrollTo = vi.spyOn(window, 'scrollTo').mockImplementation(() => {})
      const intoView = vi.spyOn(Element.prototype, 'scrollIntoView').mockImplementation(() => {})
      await open('/products/rtx5060?stock=1')
      pass(true)
      await userEvent.click(within(await findBar()).getByRole('button', { name: 'RTX 5060, 모델 바꾸기' }))
      await userEvent.click(within(screen.getByRole('navigation', { name: '모델 바꾸기' })).getByRole('link', { name: /^RTX 3050/ }))

      expect(await names()).toEqual(['지포스 RTX 3050 A'])
      expect(screen.queryByRole('navigation', { name: '모델 바꾸기' })).not.toBeInTheDocument()
      expect(within(await findBar()).getByRole('button', { name: 'RTX 3050, 모델 바꾸기' })).toHaveFocus()
      expect(intoView).toHaveBeenCalledTimes(1)
      expect(intoView.mock.contexts[0]).toContainElement(screen.getByRole('list', { name: '제품' }))
      expect(scrollTo).not.toHaveBeenCalled()

      await userEvent.click(within(await findBar()).getByLabelText('재고 있는 것만')) // 조건을 바꿔도 다시 옮기지 않는다
      expect(intoView).toHaveBeenCalledTimes(1)
      await userEvent.click(await modelLink('RTX 5060'))
      expect(await names()).toHaveLength(2)
      expect(scrollTo).toHaveBeenCalledExactlyOnceWith(0, 0)
    })

    it('모델 메뉴는 Esc나 바깥을 누르면 닫힌다', async () => {
      await open()
      pass(true)
      const button = within(await findBar()).getByRole('button', { name: 'RTX 5060, 모델 바꾸기' })
      const menu = () => screen.queryByRole('navigation', { name: '모델 바꾸기' })
      await userEvent.click(button)
      expect(menu()).toBeInTheDocument()
      await userEvent.keyboard('{Escape}')
      expect(menu()).not.toBeInTheDocument()
      expect(button).toHaveFocus()

      await userEvent.click(button)
      await userEvent.click(summary())
      expect(menu()).not.toBeInTheDocument()
    })
  })

  it('판매 중인 제품이 없으면 안내한다', async () => {
    renderApp('/products/rtx5060', routes(guest, { 'GET /api/v1/products?model=rtx5060': ok([]) }))

    expect(await screen.findByText('판매 중인 제품이 없습니다.')).toBeInTheDocument()
  })

  it('추적하지 않는 모델은 안내 후 목록으로 보낸다', async () => {
    renderApp('/products/rtx9999', routes(guest, {
      'GET /api/v1/products?model=rtx9999': fail(404, 'ERR-205', '추적하지 않는 모델입니다: rtx9999'),
    }))

    expect(await screen.findByText('아직 다루지 않는 그래픽카드예요')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '제품 보기' })).toHaveAttribute('href', '/products')
  })

  it('비로그인은 알림 받기를 누르면 등록 요청 없이 로그인 화면으로 가고, 로그인하면 돌아온다', async () => {
    const fetchMock = renderApp('/products/rtx5060', routes(guest, {
      'POST /api/v1/auth/login': ok(member),
    }))

    const buttons = await screen.findAllByRole('button', { name: '예시몰 A 알림 받기' })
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

  it('회원은 내 제품에 넣고, 캐릭터가 알려 준다 (#355)', async () => {
    let sent: unknown
    renderApp('/products/rtx5060', routes(member, {
      'POST /api/v1/members/me/interests': (init) => {
        sent = JSON.parse(String(init?.body))
        return { status: 201, body: { success: true, data: null } }
      },
    }))

    await clickFirstTrackButton()

    expect(await screen.findByText('재고가 바뀌면 알려 드릴게요')).toBeVisible()
    expect(document.querySelector('[data-notice] svg')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '닫기' })).not.toBeInTheDocument()
    expect(sent).toEqual({ productStoreId: 11 })
  })

  it('배포된 사이트에서 체험 제품을 등록하면 자동으로 해제된다고 바로 알려 준다 (#201)', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/products/rtx5060', routes(member, {
      'GET /api/v1/products?model=rtx5060': ok([item({ ...inStock, productUrl: 'https://demo/about?item=rtx5060-fast' }), products[1]]),
      'POST /api/v1/members/me/interests': { status: 201, body: { success: true, data: null } },
    }))

    // 요약에서 빠진 제품이라 재고가 있어도 맨 뒤에 있다
    const [normal, trial] = (await rows()).map((row) => within(row).getByRole('button', { name: '예시몰 A 알림 받기' }))
    await waitFor(() => expect(trial).toBeEnabled())
    await userEvent.click(trial)
    expect(await screen.findByText('재고가 들어오면 한 번 알려 드리고 자동으로 해제돼요')).toBeVisible()

    await waitFor(() => expect(normal).toBeEnabled())
    await userEvent.click(normal)
    await waitFor(() => expect(screen.queryByText(/자동으로 해제돼요/)).not.toBeInTheDocument())
    expect(screen.getByText('재고가 바뀌면 알려 드릴게요')).toBeVisible()
  })

  it('이미 등록한 제품은 서버 메시지를 보여 준다', async () => {
    renderApp('/products/rtx5060', routes(member, {
      'POST /api/v1/members/me/interests': fail(409, 'ERR-023', '이미 관심 제품으로 등록되어 있습니다.'),
    }))

    await clickFirstTrackButton()

    expect(await screen.findByText('이미 관심 제품으로 등록되어 있습니다.')).toBeInTheDocument()
  })

  it('이미 받는 제품은 처음부터 "알림 받는 중"이고, 다시 누르면 해제한다 (#247)', async () => {
    let interests = [{ productStoreId: 11, targetPrice: null }]
    const fetchMock = renderApp('/products/rtx5060', routes(member, {
      'GET /api/v1/members/me/interests/summary': () => ok(interests),
      'DELETE /api/v1/members/me/interests/11': () => {
        interests = []
        return ok(null)
      },
    }))

    await userEvent.click(await screen.findByRole('button', { name: '예시몰 A 알림 받는 중' }))

    expect(await screen.findAllByRole('button', { name: '예시몰 A 알림 받기' })).toHaveLength(2)
    expect(screen.getByText('알림을 껐어요. 다시 잘게요')).toBeVisible()
    expect(fetchMock.mock.calls.filter(([, init]) => init?.method === 'DELETE')).toHaveLength(1)
  })

  it('목표가를 정해 둔 제품은 목표가도 지워진다고 확인한 뒤에만 해제한다 (#247)', async () => {
    let interests = [{ productStoreId: 11, targetPrice: 430000 }]
    const fetchMock = renderApp('/products/rtx5060', routes(member, {
      'GET /api/v1/members/me/interests/summary': () => ok(interests),
      'DELETE /api/v1/members/me/interests/11': () => {
        interests = []
        return ok(null)
      },
    }))
    const deletes = () => fetchMock.mock.calls.filter(([, init]) => init?.method === 'DELETE')

    await userEvent.click(await screen.findByRole('button', { name: '예시몰 A 알림 받는 중' }))
    const dialog = screen.getByRole('dialog', { name: '알림을 끌까요?' })
    expect(dialog).toHaveTextContent('정해 둔 목표가 ₩430,000도 함께 지워집니다.')
    await userEvent.click(within(dialog).getByRole('button', { name: '취소' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(deletes()).toHaveLength(0)

    await userEvent.click(screen.getByRole('button', { name: '예시몰 A 알림 받는 중' }))
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '알림 끄기' }))
    expect(await screen.findAllByRole('button', { name: '예시몰 A 알림 받기' })).toHaveLength(2)
    expect(deletes()).toHaveLength(1)
  })

  it('해제에 실패하면 이유를 알리고 버튼은 실제 상태를 보인다 (#247)', async () => {
    let interests = [{ productStoreId: 11, targetPrice: null }]
    renderApp('/products/rtx5060', routes(member, {
      'GET /api/v1/members/me/interests/summary': () => ok(interests),
      // 체험 제품처럼 그사이 서버가 이미 해제했다
      'DELETE /api/v1/members/me/interests/11': () => {
        interests = []
        return fail(404, 'ERR-024', '관심 제품을 찾을 수 없습니다.')
      },
    }))

    await userEvent.click(await screen.findByRole('button', { name: '예시몰 A 알림 받는 중' }))

    expect(await screen.findByText('관심 제품을 찾을 수 없습니다.')).not.toHaveClass('sr-only')
    expect(document.querySelector('[data-notice] svg')).not.toBeInTheDocument() // 오류는 캐릭터가 말하지 않는다 (#355)
    expect(await screen.findAllByRole('button', { name: '예시몰 A 알림 받기' })).toHaveLength(2)
  })
})
