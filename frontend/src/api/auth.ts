import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, ApiError } from './client'

export type Me = {
  memberId: string | null
  role: 'GUEST' | 'MEMBER' | 'ADMIN'
}

export const GUEST: Me = { memberId: null, role: 'GUEST' }

/**
 * 로그인 여부와 권한. 비로그인은 401이 아니라 role=GUEST (AuthApiController#me).
 * ACCESS_TOKEN이 만료돼도 GUEST로 오므로, 그때는 SESSION_ID로 한 번 갱신해 보고 다시 묻는다.
 * 세션이 없는 진짜 비로그인이면 갱신이 401로 끝나고 GUEST를 그대로 쓴다.
 */
export async function fetchMe(): Promise<Me> {
  const me = await api<Me>('/api/v1/auth/me')
  if (me.role !== 'GUEST') return me
  try {
    await api<null>('/api/v1/auth/refresh', { method: 'POST' })
  } catch (e) {
    if (e instanceof ApiError && e.status === 401) return me
    throw e
  }
  return api<Me>('/api/v1/auth/me')
}

export function useMe() {
  return useQuery({ queryKey: ['me'], queryFn: fetchMe })
}

export function isLoggedIn(me: Me | undefined): boolean {
  return me !== undefined && me.role !== 'GUEST'
}

const post = <T>(path: string, body?: unknown) =>
  api<T>(path, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) })

/** 성공하면 서버가 HttpOnly 쿠키를 붙이고, 메뉴가 바로 바뀌도록 me를 채운다 */
export function useLogin() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (form: { memberId: string; memberPw: string }) => post<Me>('/api/v1/auth/login', form),
    onSuccess: (me) => client.setQueryData(['me'], me),
  })
}

export function useLogout() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: () => post<null>('/api/v1/auth/logout'),
    // 회원 전용 데이터(관심상품 등)는 캐시에서 지운다. me는 지우면 화면의 구독이 끊기므로 GUEST로 바꾼다
    onSettled: () => {
      client.removeQueries({ predicate: (q) => q.queryKey[0] !== 'me' })
      client.setQueryData(['me'], GUEST)
    },
  })
}

export const sendSmsCode = (phone: string) => post<null>('/api/v1/auth/sms-codes', { phone })

export const verifySmsCode = (phone: string, code: string) => post<null>('/api/v1/auth/sms-codes/verify', { phone, code })

/** 가입용 이메일 소유 확인 (#82) */
export const sendEmailCode = (email: string) => post<null>('/api/v1/auth/email-codes', { email })

export const verifyEmailCode = (email: string, code: string) => post<null>('/api/v1/auth/email-codes/verify', { email, code })

export type SignupForm = { memberId: string; memberPw: string; userName: string; memberPhone: string }

export const signup = (form: SignupForm) => post<null>('/api/v1/members', form)

/** 아이디 찾기: 먼저 같은 번호로 SMS 인증을 마쳐야 한다. 가린 아이디 목록 */
export const findIds = (phone: string) => post<string[]>('/api/v1/auth/find-id', { phone })

/** 가입 여부와 상관없이 성공한다 (가입 여부를 드러내지 않음) */
export const sendPasswordResetMail = (email: string) => post<null>('/api/v1/auth/password-reset-mails', { email })

export const resetPassword = (token: string, newPassword: string) =>
  post<null>('/api/v1/auth/password-reset', { token, newPassword })
