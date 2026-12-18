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
    staleTime: Infinity, // 추적 모델은 배포 때만 바뀐다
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

export const isInStock = (p: Product) => (p.availability ?? 0) > 0

export const formatWon = (price: number) => `₩${price.toLocaleString('ko-KR')}`

/** 재고 있고 가격이 있는 상품 중 최저가 */
export function lowestInStock(products: Product[]): Product | undefined {
  return products
    .filter((p) => isInStock(p) && (p.price ?? 0) > 0)
    .reduce<Product | undefined>((low, p) => (low === undefined || p.price! < low.price! ? p : low), undefined)
}

export const modelImage = (slug: string) => (slug === 'rtx3050' ? '/images/rtx3050.jpeg' : '/images/gpu.jpg')
