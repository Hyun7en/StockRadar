import { describe, expect, it } from 'vitest'
import { lowestInStock, type Product } from './products'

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
