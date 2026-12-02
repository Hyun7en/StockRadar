import { useQuery } from '@tanstack/react-query'
import { api, ApiError } from './client'

export type Me = {
  memberId: string | null
  role: 'GUEST' | 'MEMBER' | 'ADMIN'
}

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
