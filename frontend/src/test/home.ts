import type { ModelCard } from '../api/cards'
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
  priceMonthAgo: null,
})

export const model = (slug: string, displayName: string, over: Partial<ProductModel> = {}): ProductModel => ({
  slug,
  displayName,
  productCount: 3,
  inStockCount: 2,
  lowestPrice: 900_000,
  ...over,
})

const card = (slug: string, name: string, memoryGb: number, powerWatts: number, recommendedPsuWatts: number, inStockCount: number, lowestPrice: number | null): ModelCard =>
  ({ slug, name, memoryGb, powerWatts, recommendedPsuWatts, productCount: 6, inStockCount, lowestPrice })

/** 서버가 주는 카드 15개. RTX 5090, RTX 3050 6GB, RX 7600은 품절이다 */
export const cards: ModelCard[] = [
  card('rtx5090', 'RTX 5090', 32, 575, 1000, 0, null),
  card('rtx5080', 'RTX 5080', 16, 360, 850, 2, 1_689_000),
  card('rtx5070ti', 'RTX 5070 Ti', 16, 300, 750, 4, 1_239_000),
  card('rtx5070', 'RTX 5070', 12, 250, 650, 3, 910_000),
  card('rtx5060ti', 'RTX 5060 Ti 8GB', 8, 180, 600, 2, 625_000),
  card('rtx5060ti', 'RTX 5060 Ti 16GB', 16, 180, 600, 2, 699_000),
  card('rtx5060', 'RTX 5060', 8, 145, 550, 4, 459_000),
  card('rtx5050', 'RTX 5050', 8, 130, 550, 6, 329_000),
  card('rtx3050', 'RTX 3050 6GB', 6, 70, 300, 0, null),
  card('rtx3050', 'RTX 3050 8GB', 8, 130, 550, 6, 236_000),
  card('rx9070xt', 'RX 9070 XT', 16, 304, 750, 3, 989_000),
  card('rx9070', 'RX 9070', 16, 220, 650, 2, 869_000),
  card('rx9060xt', 'RX 9060 XT 8GB', 8, 150, 450, 2, 429_000),
  card('rx9060xt', 'RX 9060 XT 16GB', 16, 160, 450, 3, 549_000),
  card('rx7600', 'RX 7600', 8, 165, 550, 0, null),
]

export const trend = (slug: string, over: Partial<PriceTrend> = {}): PriceTrend => ({
  slug,
  memoryGb: null,
  lowestPrice: 880_000,
  highestPrice: 950_000,
  dailyLowestPrices: [...Array(29).fill(950_000), 880_000],
  ...over,
})

export const boardPage = (content: unknown[]) => ({ content, number: 0, size: 10, totalElements: content.length, totalPages: 1, first: true, last: true })

/** 홈이 부르는 조회. 비로그인, 제품과 글이 없는 상태 */
export const homeRoutes: Routes = {
  'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }),
  'GET /api/v1/product-models': ok([]),
  'GET /api/v1/product-models/price-trends': ok([]),
  'GET /api/v1/restocks': ok({ restocks: [], available: [] }),
  'GET /api/v1/news?page=0': ok({ featured: null, news: boardPage([]) }),
  'GET /api/v1/boards/popular': ok([]),
  'GET /api/v1/boards?page=0': ok(boardPage([])),
}
