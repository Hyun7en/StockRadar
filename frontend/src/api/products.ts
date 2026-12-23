import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, type Schemas } from './client'

export type ProductModel = Schemas['ProductModelDto']

/** 크롤러가 보내는 분류 키(category_name) → 화면 이름 (#123). 모르는 키는 그대로 보여 준다 */
const PRODUCT_CATEGORIES: Record<string, string> = {
  GraphicsCard: '그래픽카드',
}

export const productCategoryLabel = (category: string) => PRODUCT_CATEGORIES[category] ?? category

/** 판매처별 상품. 품절이면 price가 null일 수 있다 */
export type Product = Schemas['ProductResponseDto']

export function useProductModels() {
  return useQuery({
    queryKey: ['product-models'],
    queryFn: () => api<ProductModel[]>('/api/v1/product-models'),
  })
}

export type RestockBoard = Schemas['RestockBoardDto']
export type RestockItem = Schemas['RestockItemDto']

/** 최근 14일에 다시 들어온 상품. 하나도 없으면 available에 지금 살 수 있는 상품이 온다 (#235) */
export function useRestocks() {
  return useQuery({
    queryKey: ['restocks'],
    queryFn: () => api<RestockBoard>('/api/v1/restocks'),
  })
}

export function useProducts(slug: string) {
  return useQuery({
    queryKey: ['products', slug],
    queryFn: () => api<Product[]>(`/api/v1/products?model=${encodeURIComponent(slug)}`),
  })
}

/** 관심상품 등록 (재고가 바뀌면 알림) */
export function useTrackProduct() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (productStoreId: number) =>
      api<null>('/api/v1/members/me/interests', { method: 'POST', body: JSON.stringify({ productStoreId }) }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['interests'] }), // 관심상품 화면이 새 목록을 받도록
  })
}

/** 화면에 보여 줄 재고. 오래 확인되지 않은 상품은 마지막 재고를 믿을 수 없다 (#142) */
export function stockLabel(p: { availability: number | null; stale: boolean }) {
  if (p.stale) return { text: '확인 안 됨', className: 'text-silk-dim' }
  return (p.availability ?? 0) > 0
    ? { text: '재고 있음', className: 'text-gold' }
    : { text: '품절', className: 'text-silk-dim' }
}

export const isInStock = (p: Product) => (p.availability ?? 0) > 0 && !p.stale

/** 크롤러가 이 목록을 마지막으로 확인한 시각 */
export function lastChecked(products: Product[]): string | null {
  const times = products.flatMap((p) => (p.lastUpdated ? [Date.parse(p.lastUpdated)] : []))
  return times.length === 0
    ? null
    : new Date(Math.max(...times)).toLocaleString('ko-KR', { month: 'long', day: 'numeric', hour: 'numeric', minute: '2-digit' })
}

/** 지난 시간: 방금, 12분 전, 3시간 전, 2일 전 */
export function timeAgo(value: string, now = Date.now()): string {
  const minutes = Math.floor((now - Date.parse(value)) / 60_000)
  if (minutes < 1) return '방금'
  if (minutes < 60) return `${minutes}분 전`
  const hours = Math.floor(minutes / 60)
  return hours < 24 ? `${hours}시간 전` : `${Math.floor(hours / 24)}일 전`
}

export const formatWon = (price: number) => `₩${price.toLocaleString('ko-KR')}`

/** 재고 있고 가격이 있는 상품 중 최저가 */
export function lowestInStock(products: Product[]): Product | undefined {
  return products
    .filter((p) => isInStock(p) && (p.price ?? 0) > 0)
    .reduce<Product | undefined>((low, p) => (low === undefined || p.price! < low.price! ? p : low), undefined)
}
