import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from './client'

/** 내 정보 (ProfileResponse) */
export type Profile = {
  memberId: string
  userName: string
  memberPhone: string | null
}

export type ProfileInput = { userName: string; memberPhone: string }

export function useProfile() {
  return useQuery({ queryKey: ['profile'], queryFn: () => api<Profile>('/api/v1/members/me') })
}

export function useUpdateProfile() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (input: ProfileInput) =>
      api<Profile>('/api/v1/members/me', { method: 'PATCH', body: JSON.stringify(input) }),
    onSuccess: (profile) => client.setQueryData(['profile'], profile),
  })
}
