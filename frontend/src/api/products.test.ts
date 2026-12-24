import { afterEach, describe, expect, it, vi } from 'vitest'
import { item, product } from '../test/home'
import { arrange, cardKind, lastChecked, stockDaysLabel, timeAgo, trendPath, type ProductItem } from './products'

afterEach(() => vi.unstubAllEnvs())

const ids = (items: ProductItem[]) => items.map((i) => i.product.productStoreId)

describe('arrange', () => {
  // 서버가 재고 있는 것부터 싼 순서로 준다
  const items = [
    item(product(1, 'A', { price: 500 })),
    item(product(2, 'B', { price: 700 })),
    item(product(3, 'C', { price: 900, stale: true })),
    item(product(4, 'D', { price: 300, availability: 0 })),
    item(product(5, 'E', { price: null, availability: 0 })),
  ]

  it('재고 먼저는 서버가 준 순서 그대로이고, 가격 낮은 순은 재고와 상관없이 싼 것부터이며 가격을 모르면 맨 뒤다', () => {
    expect(ids(arrange(items, false, 'stock'))).toEqual([1, 2, 3, 4, 5])
    expect(ids(arrange(items, false, 'price'))).toEqual([4, 1, 2, 3, 5])
  })

  it('재고 있는 것만 고르면 품절과 확인 안 됨을 뺀다', () => {
    expect(ids(arrange(items, true, 'price'))).toEqual([1, 2])
  })

  it('배포된 사이트의 체험 상품은 어떤 순서에서도 맨 뒤다', () => {
    vi.stubEnv('PROD', true)
    const trial = item(product(9, '체험', { price: 100, productUrl: 'https://demo/about?item=rtx5060-fast' }))
    expect(ids(arrange([trial, ...items], false, 'stock')).at(-1)).toBe(9)
    expect(ids(arrange([trial, ...items], false, 'price')).at(-1)).toBe(9)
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

  it('값이 그대로면 가운데에 곧은 선이다', () => {
    expect(trendPath([100, 100])).toBe('M0 33H10V33H20')
  })
})

it('카드 그림은 상품 이름으로 고른다', () => {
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
