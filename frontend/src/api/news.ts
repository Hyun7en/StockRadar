import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, type Page, type Schemas } from './client'

/** 다른 매체의 기사를 소개하는 뉴스 하나 (#271). publishedOn은 기사가 나온 날짜, createdAt은 올린 때다 */
export type News = Schemas['NewsDto']

export type NewsCategory = News['category']

export type NewsInput = Required<Schemas['NewsRequestDto']>

/** 뉴스 화면의 응답. 생성된 타입은 크게 보이는 뉴스가 없을 때의 null을 담지 못해 여기서 더한다 */
type NewsList = Omit<Schemas['NewsListDto'], 'featured' | 'news'> & { featured: News | null; news: Page<News> }

/** 분류 이름은 여기에만 둔다. 백엔드(NewsCategory)에 값이 늘면 타입 오류가 난다 */
export const NEWS_CATEGORY_NAMES: Record<NewsCategory, string> = { NEWS: '소식', GUIDE: '가이드', COMPARE: '비교', AI: 'AI' }

export const NEWS_CATEGORIES = Object.keys(NEWS_CATEGORY_NAMES) as NewsCategory[]

/** 분류와 쪽, 모델로 받는 뉴스. 크게 보이는 뉴스는 분류나 쪽과 관계없이 같고 목록에는 없다. 모델로 찾으면 목록에 들어 있다 */
function newsQuery(category: NewsCategory | undefined, page: number, model?: string) {
  const query = new URLSearchParams({ page: String(page) })
  if (category) query.set('category', category)
  if (model) query.set('model', model)
  return {
    queryKey: ['news', query.toString()],
    queryFn: () => api<NewsList>(`/api/v1/news?${query}`),
  }
}

export function useNews(category?: NewsCategory, page = 0) {
  return useQuery({ ...newsQuery(category, page), placeholderData: keepPreviousData })
}

/** 홈에 보일 최신 뉴스 3개. 크게 보이는 뉴스도 올린 순서대로 넣는다. 뉴스가 늦어도 커뮤니티를 오래 붙잡지 않게 다시 시도하지 않는다 */
export function useLatestNews() {
  return useQuery({
    ...newsQuery(undefined, 0),
    retry: false,
    select: ({ featured, news }) => [...(featured ? [featured] : []), ...news.content].sort((a, b) => b.newsId - a.newsId).slice(0, 3),
  })
}

/** 제품 상세에 보일 그 모델의 최신 뉴스 2개. 없어도 되는 칸이라 다시 시도하지 않는다 (#360) */
export function useModelNews(slug: string) {
  return useQuery({ ...newsQuery(undefined, 0, slug), retry: false, select: ({ news }) => news.content.slice(0, 2) })
}

/** 관리자가 보는 모든 뉴스 */
export function useAdminNews(page: number) {
  return useQuery({
    queryKey: ['news', 'admin', page],
    queryFn: () => api<Page<News>>(`/api/v1/admin/news?page=${page}`),
    placeholderData: keepPreviousData,
  })
}

/** 올리거나 고치거나 지우면 홈, 뉴스 화면, 관리자 목록을 모두 다시 받는다. 실패해도 다른 창에서 바뀌었을 수 있어 다시 받는다 */
function useNewsMutation<T>(mutationFn: (input: T) => Promise<unknown>) {
  const client = useQueryClient()
  return useMutation({ mutationFn, onSettled: () => void client.invalidateQueries({ queryKey: ['news'] }) })
}

export const useAddNews = () =>
  useNewsMutation((input: NewsInput) => api<News>('/api/v1/admin/news', { method: 'POST', body: JSON.stringify(input) }))

export const useEditNews = (newsId: number) =>
  useNewsMutation((input: NewsInput) => api<null>(`/api/v1/admin/news/${newsId}`, { method: 'PUT', body: JSON.stringify(input) }))

export const useFeatureNews = (newsId: number) =>
  useNewsMutation((featured: boolean) => api<null>(`/api/v1/admin/news/${newsId}/featured`, { method: 'PUT', body: JSON.stringify({ featured }) }))

export const useDeleteNews = () => useNewsMutation((newsId: number) => api<null>(`/api/v1/admin/news/${newsId}`, { method: 'DELETE' }))
