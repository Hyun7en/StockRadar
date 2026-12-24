import type { PriceTrend, Product, ProductModel, ProductItem } from '../api/products'
import { ok, type Routes } from './renderApp'

export const product = (id: number, productName: string, over: Partial<Product> = {}): Product => ({
  productStoreId: id,
  productId: id,
  productName,
  availability: 1,
  price: 900_000,
  lastUpdated: '2026-12-24T09:00:00',
  stale: false,
  productUrl: `https://shop/${id}`,
  storeName: '예시몰 A',
  memoryGb: null,
  ...over,
})

export const item = (p: Product, restockedAt: string | null = null, dailyStock: (number | null)[] = Array(14).fill(100), lowestIn90Days = false): ProductItem => ({
  product: p,
  restockedAt,
  dailyStock,
  lowestIn90Days,
})

export const model = (slug: string, displayName: string, over: Partial<ProductModel> = {}): ProductModel => ({
  slug,
  displayName,
  inStockCount: 2,
  lowestPrice: 900_000,
  ...over,
})

export const trend = (slug: string, over: Partial<PriceTrend> = {}): PriceTrend => ({
  slug,
  lowestPrice: 880_000,
  highestPrice: 950_000,
  dailyLowestPrices: [...Array(29).fill(950_000), 880_000],
  ...over,
})

export const boardPage = (content: unknown[]) => ({ content, number: 0, size: 10, totalElements: content.length, totalPages: 1, first: true, last: true })

/** 홈이 부르는 조회. 비로그인, 상품과 글이 없는 상태 */
export const homeRoutes: Routes = {
  'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }),
  'GET /api/v1/product-models': ok([]),
  'GET /api/v1/product-models/price-trends': ok([]),
  'GET /api/v1/restocks': ok({ restocks: [], available: [] }),
  'GET /api/v1/boards?page=0': ok(boardPage([])),
}
