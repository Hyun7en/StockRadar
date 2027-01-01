import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, type Schemas } from './client'
import type { Me } from './auth'
import { redirectTo } from './redirect'

/** 내 정보. linkedProviders: 연결한 소셜 계정 (google, discord) */
export type Profile = Schemas['ProfileResponse']

export type ProfileInput = Schemas['ProfileUpdateRequest']

/** enabled: 비로그인 화면에서는 부르지 않는다 (401이 된다, #230) */
export function useProfile({ enabled = true } = {}) {
  return useQuery({
    queryKey: ['profile'],
    queryFn: () => api<Profile>('/api/v1/members/me'),
    refetchOnWindowFocus: true, // 글쓰기 화면에서 새 탭으로 닉네임을 바꾸고 돌아왔을 때 (#199)
    enabled,
  })
}

/** 헤더 메뉴에 보이는 내 제품, 글, 댓글 수 (#322) */
export function useCounts() {
  return useQuery({ queryKey: ['counts'], queryFn: () => api<Schemas['MemberCountsDto']>('/api/v1/members/me/counts') })
}

export function useUpdateProfile() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (input: ProfileInput) =>
      api<Profile>('/api/v1/members/me', { method: 'PATCH', body: JSON.stringify(input) }),
    onSuccess: (profile) => {
      client.setQueryData(['profile'], profile)
      client.setQueryData<Me>(['me'], (me) => me && { ...me, nickname: profile.nickname }) // 헤더의 닉네임
    },
  })
}

/** 성공하면 다른 기기는 로그아웃되고 지금 쓰는 로그인은 유지된다 (#166) */
export function useChangePassword() {
  return useMutation({
    mutationFn: (input: Schemas['PasswordChangeRequest']) =>
      api<null>('/api/v1/members/me/password', { method: 'PUT', body: JSON.stringify(input) }),
  })
}

const confirmWrites = (enabled: boolean, password: string | null) =>
  api<Profile>('/api/v1/members/me/write-confirm', { method: 'PUT', body: JSON.stringify({ enabled, password }) })

/** 내 글과 댓글을 고칠 때도 비밀번호 확인 (#364). 끌 때는 계정 비밀번호를 함께 보내고, 그 비밀번호는 요청이 끝나면 잊는다 */
export function useConfirmWrites() {
  const client = useQueryClient()
  return useMutation({
    gcTime: 0,
    mutationFn: ({ enabled, password = null }: { enabled: boolean; password?: string | null }) => confirmWrites(enabled, password),
    onSuccess: (profile) => client.setQueryData(['profile'], profile),
  })
}

/** 비밀번호를 만들 때 쓸 인증번호를 내 이메일로 받는다 (#364) */
export function useSendPasswordCode() {
  return useMutation({ mutationFn: () => api<null>('/api/v1/members/me/password-codes', { method: 'POST' }) })
}

/** 비밀번호가 없는 회원이 비밀번호를 만들고 이어서 켠다. 만들기만 되고 켜지 못했으면 바뀐 내 정보를 받아 다시 켤 수 있다 (#364) */
export function useCreatePassword() {
  const client = useQueryClient()
  return useMutation({
    gcTime: 0,
    mutationFn: async (input: Schemas['PasswordCreateRequest']) => {
      await api<null>('/api/v1/members/me/password', { method: 'POST', body: JSON.stringify(input) })
      return confirmWrites(true, null)
    },
    onSuccess: (profile) => client.setQueryData(['profile'], profile),
    onError: () => client.invalidateQueries({ queryKey: ['profile'] }),
  })
}

export function useUnlinkSocial() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (provider: string) => api<Profile>(`/api/v1/members/me/social-links/${provider}`, { method: 'DELETE' }),
    onSuccess: (profile) => client.setQueryData(['profile'], profile),
  })
}

/** 이메일이 없는 소셜 계정의 탈퇴 본인 확인 (#366). 다녀오면 서버가 /profile/withdraw?social=confirmed(실패 시 다른 값)로 돌려보낸다 */
export function useStartWithdrawalCheck() {
  return useMutation({
    mutationFn: (provider: string) =>
      api<Schemas['SocialLinkResponse']>(`/api/v1/members/me/withdrawal/social/${provider}`, { method: 'POST' }),
    onSuccess: ({ authorizationUrl }) => redirectTo(authorizationUrl),
  })
}

/**
 * 회원 탈퇴 (#167). 비밀번호가 없는 회원(소셜 전용)은 본인 확인을 마친 뒤 null을 보낸다 (#366).
 * 끝나면 페이지를 새로 열어, 받아 둔 회원 데이터를 화면에서 모두 지운다
 */
export function useWithdraw() {
  return useMutation({
    mutationFn: (form: Schemas['WithdrawRequest']) =>
      api<null>('/api/v1/members/me', { method: 'DELETE', body: JSON.stringify(form) }),
    onSuccess: () => redirectTo('/login?withdrawn=true'),
  })
}

/**
 * 소셜 계정 연결 시작 (#80): 서버가 연결 요청 쿠키를 주면 제공자 인증 화면으로 페이지를 옮긴다.
 * 인증이 끝나면 서버가 /profile?linked={provider} (실패 시 ?link_error=)로 돌려보낸다
 */
export function useStartSocialLink() {
  return useMutation({
    mutationFn: (provider: string) =>
      api<Schemas['SocialLinkResponse']>(`/api/v1/members/me/social-links/${provider}`, { method: 'POST' }),
    onSuccess: ({ authorizationUrl }) => redirectTo(authorizationUrl),
  })
}
