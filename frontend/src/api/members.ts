import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from './client'
import { redirectTo } from './redirect'

/** 내 정보 (ProfileResponse) */
export type Profile = {
  memberId: string
  userName: string
  memberPhone: string | null
  /** 연결한 소셜 계정: naver, google, discord */
  linkedProviders: string[]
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

/**
 * 소셜 계정 연결 시작 (#80): 서버가 연결 요청 쿠키를 주면 제공자 인증 화면으로 페이지를 옮긴다.
 * 인증이 끝나면 서버가 /profile?linked={provider} (실패 시 ?link_error=)로 돌려보낸다
 */
export function useStartSocialLink() {
  return useMutation({
    mutationFn: (provider: string) =>
      api<{ authorizationUrl: string }>(`/api/v1/members/me/social-links/${provider}`, { method: 'POST' }),
    onSuccess: ({ authorizationUrl }) => redirectTo(authorizationUrl),
  })
}
