import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, type Page } from './client'

/** 관심상품 (InterestProductResponseDto) */
export type Interest = {
  productStoreId: number
  productName: string
  category: string | null
  productUrl: string
  availability: number
}

export type NotificationSettings = {
  emailNotification: boolean
  smsNotification: boolean
  discordNotification: boolean
}

export function useInterests(page: number) {
  return useQuery({
    queryKey: ['interests', page],
    queryFn: () => api<Page<Interest>>(`/api/v1/members/me/interests?page=${page}`),
    placeholderData: keepPreviousData, // 페이지를 넘길 때 표가 비었다 채워지며 깜빡이지 않게
  })
}

export function useDeleteInterest() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (productStoreId: number) =>
      api<null>(`/api/v1/members/me/interests/${productStoreId}`, { method: 'DELETE' }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['interests'] }),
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
