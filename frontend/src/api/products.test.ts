import { afterEach, describe, expect, it, vi } from 'vitest'
import { item, product } from '../test/home'
import { arrange, cardKind, lastChecked, stockDaysLabel, timeAgo, trendArea, trendLow, trendPath, type Product, type ProductItem } from './products'

afterEach(() => vi.unstubAllEnvs())

const ids = (cards: ProductItem[][]) => cards.map((sellers) => sellers.map((i) => i.product.productStoreId))

describe('arrange (#354)', () => {
  /** 카드(productId) card를 파는 판매처 id */
  const seller = (card: number, id: number, over: Partial<Product> = {}, more: Partial<ProductItem> = {}): ProductItem => ({
    ...item(product(id, `카드${card}`, { productId: card, ...over })),
    ...more,
  })

  it('같은 카드의 판매처를 묶고, 묶음 안은 재고 있는 것부터 싼 순서이며 가격을 모르면 뒤다', () => {
    const items = [
      seller(1, 11, { price: 700 }),
      seller(2, 21, { price: 600 }),
      seller(1, 12, { price: 100, availability: 0 }),
      seller(1, 13, { price: 500 }),
      seller(1, 14, { price: null }),
      seller(1, 15, { price: null, availability: 0 }),
      seller(1, 16, { price: 50, stale: true }),
    ]
    expect(ids(arrange(items, false, 'price'))).toEqual([[13, 11, 14, 16, 12, 15], [21]])
  })

  it('가격 낮은 순은 살 수 있는 판매처의 가장 싼 값으로 정하고, 살 수 없는 카드는 싸도 뒤다', () => {
    const items = [
      seller(1, 11, { price: 900 }),
      seller(1, 12, { price: 100, availability: 0 }), // 품절이라 이 값으로 앞에 오지 않는다
      seller(2, 21, { price: 50, availability: 0 }),
      seller(3, 31, { price: 800 }),
      seller(4, 41, { price: null }),
      seller(5, 51, { price: 60, stale: true }),
    ]
    expect(ids(arrange(items, false, 'price'))).toEqual([[31], [11, 12], [41], [21], [51]])
  })

  it('최근 들어온 순은 판매처 중 가장 최근이고, 모르면 아는 것 뒤에서 싼 것부터다', () => {
    const at = (time: string) => ({ restockedAt: time })
    const items = [
      seller(1, 11, { price: 300 }),
      seller(2, 21, { price: 200 }),
      seller(3, 31, { price: 900 }, at('2026-12-20T09:00:00')),
      seller(4, 41, { price: 800 }, at('2026-12-01T09:00:00')),
      seller(4, 42, { price: 850 }, at('2026-12-23T09:00:00')),
      seller(5, 51, { price: null, availability: 0 }, at('2026-12-24T09:00:00')),
    ]
    expect(ids(arrange(items, false, 'recent')).map(([first]) => first)).toEqual([41, 31, 21, 11, 51])
  })

  it('가격 많이 내린 순은 내린 것, 그대로, 오른 것, 모르는 것의 순서이고, 같으면 싼 것부터다', () => {
    const items = [
      seller(1, 11, { price: 100 }), // 30일 전 가격을 모른다
      seller(2, 21, { price: 500 }, { priceMonthAgo: 400 }),
      seller(3, 31, { price: 500 }, { priceMonthAgo: 500 }),
      seller(4, 41, { price: 700 }, { priceMonthAgo: 800 }),
      seller(5, 51, { price: 600 }, { priceMonthAgo: 700 }),
      seller(6, 61, { price: 900 }, { priceMonthAgo: 910 }),
      seller(6, 62, { price: 950 }, { priceMonthAgo: 1200 }),
    ]
    expect(ids(arrange(items, false, 'drop')).map(([first]) => first)).toEqual([61, 51, 41, 31, 21, 11])
  })

  it('재고 있는 것만 고르면 살 수 있는 곳이 없는 카드만 빼고, 남은 카드의 품절 판매처는 둔다', () => {
    const items = [
      seller(1, 11, { price: 500 }),
      seller(1, 12, { availability: 0 }),
      seller(2, 21, { availability: 0 }),
      seller(3, 31, { stale: true }),
    ]
    expect(ids(arrange(items, true, 'price'))).toEqual([[11, 12]])
  })

  it('용량을 고르면 그 용량만 남고, 모르는 제품은 빠진다', () => {
    const items = [seller(1, 11, { memoryGb: 16 }), seller(2, 21, { memoryGb: 8 }), seller(3, 31)]
    expect(ids(arrange(items, false, 'price', 16))).toEqual([[11]])
  })

  it.each(['price', 'recent', 'drop'] as const)('배포된 사이트의 체험 제품은 %s에서도 품절 카드보다 뒤다', (sort) => {
    vi.stubEnv('PROD', true)
    const trial = seller(9, 91, { price: 100, productUrl: 'https://demo/about?item=rtx5060-fast' }, { restockedAt: '2026-12-24T09:00:00', priceMonthAgo: 900 })
    expect(ids(arrange([trial, seller(1, 11), seller(2, 21, { availability: 0 })], false, sort))).toEqual([[11], [21], [91]])
  })
})

it('마지막으로 확인한 시각은 가장 늦은 것이다', () => {
  const at = (id: number, lastUpdated: string | null) => item(product(id, 'A', { lastUpdated }))
  expect(lastChecked([at(1, '2026-12-24T09:00:00'), at(2, null), at(3, '2026-12-24T09:10:00')])).toBe('2026-12-24T09:10:00')
  expect(lastChecked([at(1, null)])).toBeNull()
})

describe('trendPath', () => {
  it('가장 싼 날이 아래, 비싼 날이 위인 계단선이다', () => {
    expect(trendPath([200, 100, 150])).toBe('M0 8H10V58H20V33H30')
  })

  it('재고가 없던 날은 선을 끊는다', () => {
    expect(trendPath([null, 200, null, 100])).toBe('M10 8H20M30 58H40')
  })

  it('선 아래를 채우는 면은 끊긴 조각마다 바닥까지 닫는다 (#354)', () => {
    expect(trendArea('M10 8H20M30 58H40')).toBe('M10 8H20V66H10ZM30 58H40V66H30Z')
  })

  it('가장 쌌던 값의 높이는 선의 가장 낮은 곳이다 (#354)', () => {
    expect(trendLow([null, 200, 100])).toBe(58)
    expect(trendLow([100, null, 100])).toBe(33)
    expect(trendPath([100, 100])).toBe('M0 33H10V33H20')
  })

  it('값이 그대로면 가운데에 곧은 선이다', () => {
    expect(trendPath([100, 100])).toBe('M0 33H10V33H20')
  })
})

it('카드 그림은 제품 이름으로 고른다', () => {
  expect(cardKind('[예시] 지포스 RTX 5070 화이트')).toBe('white')
  expect(cardKind('지포스 RTX 5070 트리플팬')).toBe('triple')
  expect(cardKind('지포스 RTX 3050 미니')).toBe('mini')
  expect(cardKind('GEMINI 지포스 RTX 5060 듀얼팬')).toBe('dual')
  expect(cardKind(null)).toBe('dual')
})

it('14일 재고를 글로 읽어 준다. 기록이 짧으면 기록이 있는 날만 센다', () => {
  expect(stockDaysLabel([0, 5, 100], '재고 있음')).toBe('최근 3일 중 2일 재고 있음, 지금 재고 있음')
  expect(stockDaysLabel([null, 0, 100], '품절')).toBe('기록이 있는 2일 중 1일 재고 있음, 지금 품절')
})

it('지난 시간은 가장 큰 단위 하나로 쓴다', () => {
  const now = Date.parse('2026-12-24T12:00:00')
  expect(timeAgo('2026-12-24T11:59:30', now)).toBe('방금')
  expect(timeAgo('2026-12-24T11:48:00', now)).toBe('12분 전')
  expect(timeAgo('2026-12-24T02:00:00', now)).toBe('10시간 전')
  expect(timeAgo('2026-12-22T11:00:00', now)).toBe('2일 전')
})
