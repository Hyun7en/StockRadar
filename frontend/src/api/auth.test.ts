import { afterEach, describe, expect, it, vi } from 'vitest'
import { fetchMe } from './auth'

const ok = (data: unknown) => new Response(JSON.stringify({ success: true, data }), { status: 200 })
const guest = { memberId: null, role: 'GUEST', refreshable: false }
const expired = { memberId: null, role: 'GUEST', refreshable: true }
const member = { memberId: 'user1', role: 'MEMBER' }

afterEach(() => vi.unstubAllGlobals())

describe('fetchMe', () => {
  it('로그인 상태면 갱신 없이 돌려준다', async () => {
    const fetchMock = vi.fn().mockResolvedValue(ok(member))
    vi.stubGlobal('fetch', fetchMock)

    await expect(fetchMe()).resolves.toEqual(member)
    expect(fetchMock).toHaveBeenCalledTimes(1)
  })

  it('ACCESS_TOKEN이 만료돼 GUEST로 오면 갱신하고 다시 묻는다', async () => {
    const fetchMock = vi.fn().mockResolvedValueOnce(ok(expired)).mockResolvedValueOnce(ok(null)).mockResolvedValueOnce(ok(member))
    vi.stubGlobal('fetch', fetchMock)

    await expect(fetchMe()).resolves.toEqual(member)
    expect(fetchMock.mock.calls.map((c) => c[0])).toEqual(['/api/v1/auth/me', '/api/v1/auth/refresh', '/api/v1/auth/me'])
  })

  it('세션이 없는 비로그인은 갱신을 시도하지 않는다 (#105)', async () => {
    const fetchMock = vi.fn().mockResolvedValue(ok(guest))
    vi.stubGlobal('fetch', fetchMock)

    await expect(fetchMe()).resolves.toEqual(guest)
    expect(fetchMock.mock.calls.map((c) => c[0])).toEqual(['/api/v1/auth/me'])
  })

  it('갱신 직전에 세션이 사라졌으면 GUEST 그대로', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(ok(expired))
      .mockResolvedValueOnce(new Response(JSON.stringify({ success: false, message: '세션이 없습니다.', errorCode: 'ERR-002' }), { status: 401 }))
    vi.stubGlobal('fetch', fetchMock)

    await expect(fetchMe()).resolves.toEqual(expired)
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })
})
