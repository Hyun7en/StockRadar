import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useMemo } from 'react'
import { isLoggedIn, useMe } from './auth'
import { api, ApiError, type Page, type Schemas } from './client'

export type Interest = Schemas['InterestProductResponseDto']

export type NotificationSettings = Schemas['NotificationSettingsDto']

export function useInterests(page: number) {
  return useQuery({
    queryKey: ['interests', page],
    queryFn: () => api<Page<Interest>>(`/api/v1/members/me/interests?page=${page}`),
    placeholderData: keepPreviousData, // 페이지를 넘길 때 표가 비었다 채워지며 깜빡이지 않게
  })
}

type Tracked = Schemas['TrackedProductDto']

const SUMMARY = ['interests', 'summary']

/** 다른 곳에서 이미 해제됐으면(404) 목록도 다시 받아 줄을 없앤다. 다른 실패는 목록에 쓰던 값을 건드리지 않는다 */
const staleKey = (error: Error) => ({ queryKey: error instanceof ApiError && error.status === 404 ? ['interests'] : SUMMARY })

/** 알림 받기 버튼들이 함께 쓰는 상태 (#247) */
export type Tracking = {
  /** 로그인했는지, 무엇을 받는지 알게 됐는지. 그 전에는 버튼을 누를 수 없다 */
  ready: boolean
  loggedIn: boolean
  /** 알림 받는 제품 번호 → 목표가 (정하지 않았으면 null) */
  targets: Map<number, number | null>
}

/** 목록이 있는 화면에서 한 번만 부르고 버튼에 넘긴다. 줄마다 부르면 같은 요청이 여러 번 나간다 (#106) */
export function useTracking(): Tracking {
  const { data: me, isPending: mePending } = useMe({ keepFresh: true })
  const loggedIn = isLoggedIn(me)
  const { data, isPending } = useQuery({
    queryKey: SUMMARY,
    queryFn: () => api<Tracked[]>('/api/v1/members/me/interests/summary'),
    enabled: loggedIn,
  })
  const targets = useMemo(() => new Map(data?.map((t) => [t.productStoreId, t.targetPrice])), [data])
  return { ready: !mePending && !(loggedIn && isPending), loggedIn, targets }
}

/** 관심 제품 등록 (재고가 바뀌면 알림). 목표가를 함께 정할 수 있고, 거절되면 등록도 되지 않는다 */
export function useTrackProduct() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (body: { productStoreId: number; targetPrice?: number }) =>
      api<null>('/api/v1/members/me/interests', { method: 'POST', body: JSON.stringify(body) }),
    onSuccess: (_, { productStoreId, targetPrice = null }) => {
      client.setQueryData<Tracked[]>(SUMMARY, (old) => [...(old ?? []), { productStoreId, targetPrice }])
      return client.invalidateQueries({ queryKey: ['interests'] }) // 내 제품 화면이 새 목록을 받도록
    },
    // 다른 곳에서 이미 등록했거나 해제됐을 수 있다. 버튼이 실제 상태를 보이게 다시 받는다
    onError: () => client.invalidateQueries({ queryKey: SUMMARY }),
  })
}

export function useDeleteInterest() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (productStoreId: number) =>
      api<null>(`/api/v1/members/me/interests/${productStoreId}`, { method: 'DELETE' }),
    onSuccess: (_, productStoreId) => {
      client.setQueryData<Tracked[]>(SUMMARY, (old) => old?.filter((t) => t.productStoreId !== productStoreId))
      return client.invalidateQueries({ queryKey: ['interests'] })
    },
    onError: (error) => client.invalidateQueries(staleKey(error)),
  })
}

/** 목표가(원)를 정한다. null이면 끈다 */
export function useSetTargetPrice(productStoreId: number) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (targetPrice: number | null) =>
      api<null>(`/api/v1/members/me/interests/${productStoreId}/target-price`, {
        method: 'PUT',
        body: JSON.stringify({ targetPrice }),
      }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['interests'] }),
    onError: (error) => client.invalidateQueries(staleKey(error)),
  })
}

export function useNotificationSettings() {
  return useQuery({
    queryKey: ['notification-settings'],
    queryFn: () => api<NotificationSettings>('/api/v1/members/me/notification-settings'),
  })
}

export function useSaveNotificationSettings() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (settings: NotificationSettings) =>
      api<null>('/api/v1/members/me/notification-settings', { method: 'PUT', body: JSON.stringify(settings) }),
    onSuccess: (_, settings) => client.setQueryData(['notification-settings'], settings),
  })
}
