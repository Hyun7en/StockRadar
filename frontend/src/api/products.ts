import { useQuery } from '@tanstack/react-query'
import { isTrialProduct } from '../demo'
import { api, type Schemas } from './client'

export type ProductModel = Schemas['ProductModelDto']

/** 살 수 있는 것이 없는 모델이나 카드에 쓰는 말. 수집된 제품이 하나도 없으면 품절이 아니다 (#433) */
export const soldOutText = ({ productCount }: { productCount: number }, soldOut = '품절') => (productCount === 0 ? '제품 없음' : soldOut)

/** 판매처별 제품. 품절이면 price가 null일 수 있다 */
export type Product = Schemas['ProductResponseDto']

/** 제품과 최근 14일의 하루별 재고 비율, 다시 들어온 시각, 90일 최저가 여부 (#235, #249) */
export type ProductItem = Schemas['ProductItemDto']

export type PriceTrend = Schemas['ModelPriceTrendDto']

export function useProductModels() {
  return useQuery({
    queryKey: ['product-models'],
    queryFn: () => api<ProductModel[]>('/api/v1/product-models'),
    staleTime: 60_000, // 모델 이름은 그대로지만 재고 수와 최저가는 바뀐다
  })
}

/** 모델별 최근 30일 시세 (#247). 용량이 둘인 모델은 용량별 시세도 있다 (#288). priceTrend로 찾는다 */
export function usePriceTrends() {
  return useQuery({
    queryKey: ['price-trends'],
    queryFn: () => api<PriceTrend[]>('/api/v1/product-models/price-trends'),
  })
}

/** memoryGb가 null이면 모델 전체의 시세 */
export const priceTrend = (trends: PriceTrend[] | undefined, slug: string, memoryGb: number | null = null) =>
  trends?.find((t) => t.slug === slug && t.memoryGb === memoryGb)

/** 최근 14일에 다시 들어온 제품과 지금 살 수 있는 제품 (#235, #247) */
export function useRestocks() {
  return useQuery({
    queryKey: ['restocks'],
    queryFn: () => api<Schemas['RestockBoardDto']>('/api/v1/restocks'),
  })
}

export function useProducts(slug: string) {
  return useQuery({
    queryKey: ['products', slug],
    queryFn: () => api<ProductItem[]>(`/api/v1/products?model=${encodeURIComponent(slug)}`),
    enabled: slug !== '', // 모델을 정하기 전 (/products)
  })
}

/** 제품 상세와 같은 모델의 다른 제품 (#249) */
export function useProduct(productStoreId: string) {
  return useQuery({
    queryKey: ['product', productStoreId],
    queryFn: () => api<Schemas['ProductDetailDto']>(`/api/v1/product-stores/${encodeURIComponent(productStoreId)}`),
  })
}

/** 화면에 보여 줄 재고. 오래 확인되지 않은 제품은 마지막 재고를 믿을 수 없다 (#142) */
export function stockLabel(p: { availability: number | null; stale: boolean }) {
  if (p.stale) return { text: '확인 안 됨', className: 'text-dim' }
  return (p.availability ?? 0) > 0
    ? { text: '재고 있음', className: 'text-accent' }
    : { text: '품절', className: 'text-dim' }
}

export const isInStock = (p: Product) => (p.availability ?? 0) > 0 && !p.stale

/** 크롤러가 이 목록을 마지막으로 확인한 시각 */
export function lastChecked(items: ProductItem[]): string | null {
  return items.reduce<string | null>((last, { product: { lastUpdated } }) => (lastUpdated && (!last || lastUpdated > last) ? lastUpdated : last), null)
}

export type ListSort = 'price' | 'recent' | 'drop'

/** 30일 전보다 내린 금액. 오르면 음수, 그때 가격을 모르면 null */
export const priceDrop = ({ product, priceMonthAgo }: ProductItem) => (priceMonthAgo && product.price ? priceMonthAgo - product.price : null)

/**
 * 목록의 조건과 순서 (#354). 같은 카드(productId)를 파는 판매처를 하나로 묶고, 묶음 안은 재고 있는 것부터 싼 순서다.
 * - 재고 있는 판매처가 하나도 없는 카드는 뒤에 두고, "재고 있는 것만"이면 뺀다.
 * - 체험 제품은 모델 요약에서 빠지므로, 요약보다 싼 값이 맨 위에 나오지 않게 늘 맨 뒤에 둔다.
 * - 들어온 때나 30일 전 가격을 모르는 카드는 아는 카드 뒤에 둔다. 같으면 싼 것부터다.
 * - 용량을 고르면 용량을 모르는 제품은 빠진다.
 */
export function arrange(items: ProductItem[], onlyInStock: boolean, sort: ListSort, memoryGb: number | null = null): ProductItem[][] {
  const groups = new Map<number, ProductItem[]>()
  for (const item of items) {
    if (memoryGb !== null && item.product.memoryGb !== memoryGb) continue
    groups.set(item.product.productId, [...(groups.get(item.product.productId) ?? []), item])
  }
  const price = (item: ProductItem) => item.product.price ?? Number.MAX_SAFE_INTEGER
  return [...groups.values()]
    .map((sellers) => {
      const inStock = sellers.filter((s) => isInStock(s.product))
      // 모두 작은 것이 앞이다
      const value = {
        price: 0,
        recent: Math.min(...sellers.map((s) => (s.restockedAt ? -Date.parse(s.restockedAt) : Infinity))),
        drop: Math.min(...inStock.map((s) => -(priceDrop(s) ?? -Infinity))),
      }[sort]
      return {
        sellers: sellers.toSorted((a, b) => Number(isInStock(b.product)) - Number(isInStock(a.product)) || price(a) - price(b)),
        order: [Number(sellers.some((s) => isTrialProduct(s.product.productUrl))), Number(!inStock.length), value, Math.min(...inStock.map(price))],
        soldOut: !inStock.length,
      }
    })
    .filter((card) => !onlyInStock || !card.soldOut)
    .toSorted((a, b) => {
      const at = a.order.findIndex((v, i) => v !== b.order[i])
      return at < 0 ? 0 : a.order[at] - b.order[at]
    })
    .map((card) => card.sellers)
}

/** 지난 시간: 방금, 12분 전, 3시간 전, 2일 전 */
export function timeAgo(value: string, now = Date.now()): string {
  const minutes = Math.floor((now - Date.parse(value)) / 60_000)
  if (minutes < 1) return '방금'
  if (minutes < 60) return `${minutes}분 전`
  const hours = Math.floor(minutes / 60)
  return hours < 24 ? `${hours}시간 전` : `${Math.floor(hours / 24)}일 전`
}

/** 14일 재고 그림을 글로. 예: 최근 14일 중 9일 재고 있음, 지금 재고 있음 */
export function stockDaysLabel(days: (number | null)[], now: string): string {
  const recorded = days.filter((d) => d !== null)
  const inStock = recorded.filter((d) => d > 0).length
  const period = recorded.length < days.length ? `기록이 있는 ${recorded.length}일` : `최근 ${days.length}일`
  return `${period} 중 ${inStock}일 재고 있음, 지금 ${now}`
}

/** 하루 최저가를 잇는 계단선 (가로 하루 10, 세로 0~66). 재고가 없던 날(null)은 선을 끊는다 */
export function trendPath(days: (number | null)[]): string {
  const known = days.filter((d) => d !== null)
  const min = Math.min(...known)
  const max = Math.max(...known)
  const y = (price: number) => (max === min ? 33 : Math.round(580 - ((price - min) / (max - min)) * 500) / 10)
  return days
    .map((price, i) => {
      if (price === null) return ''
      const start = i === 0 || days[i - 1] === null ? `M${i * 10} ${y(price)}` : `V${y(price)}`
      return `${start}H${(i + 1) * 10}`
    })
    .join('')
}

/** trendPath에서 가장 싼 날의 높이 */
export const trendLow = (days: (number | null)[]) => (new Set(days.filter((d) => d !== null)).size > 1 ? 58 : 33)

/** trendPath의 선 아래를 채우는 면 */
export const trendArea = (line: string) => line.replace(/M(\d+)[^M]*/g, (part, x) => `${part}V66H${x}Z`)

export type CardKind = 'dual' | 'triple' | 'white' | 'mini'

/** 제품 이름으로 고르는 카드 그림. 판매처 사진은 쓰지 않는다 (ADR 0006) */
export function cardKind(productName: string | null): CardKind {
  const name = productName ?? ''
  if (/화이트|white/i.test(name)) return 'white'
  if (/트리플/.test(name)) return 'triple'
  if (/미니|\bmini\b/i.test(name)) return 'mini'
  return 'dual'
}

export const formatWon = (price: number) => `₩${price.toLocaleString('ko-KR')}`
