import { describe, expect, it } from 'vitest'
import { cardKind, lowestInStock, stockDaysLabel, timeAgo, trendPath, type Product } from './products'

const p = (id: number, availability: number, price: number | null): Product => ({
  productStoreId: id,
  productId: 1,
  productName: `상품${id}`,
  availability,
  stale: false,
  price,
  lastUpdated: null,
  productUrl: `https://x/${id}`,
  storeName: '컴퓨존',
})

describe('lowestInStock', () => {
  it('재고 있는 상품 중 가장 싼 것', () => {
    expect(lowestInStock([p(1, 1, 500), p(2, 0, 100), p(3, 2, 300)])?.productStoreId).toBe(3)
  })

  it('재고가 있어도 가격이 없으면 빼고, 하나도 없으면 undefined', () => {
    expect(lowestInStock([p(1, 1, null), p(2, 0, 100)])).toBeUndefined()
  })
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
