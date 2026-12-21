import { afterEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError, shouldRetry } from './client'

function json(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { 'Content-Type': 'application/json' } })
}

afterEach(() => vi.unstubAllGlobals())

describe('api', () => {
  it('성공하면 data를 돌려준다', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(json(200, { success: true, data: { id: 1 } })))

    await expect(api('/api/v1/x')).resolves.toEqual({ id: 1 })
  })

  it('실패하면 status·errorCode·message를 담은 ApiError를 던진다', async () => {
    vi.stubGlobal(
      'fetch',
      vi.fn().mockResolvedValue(json(404, { success: false, message: '없음', errorCode: 'ERR-010' })),
    )

    const error = await api('/api/v1/x').catch((e: unknown) => e)
    expect(error).toBeInstanceOf(ApiError)
    expect(error).toMatchObject({ status: 404, errorCode: 'ERR-010', message: '없음' })
  })

  it('본문 없는 403도 ApiError로 바꾼다', async () => {
    vi.stubGlobal('fetch', vi.fn().mockResolvedValue(new Response(null, { status: 403 })))

    await expect(api('/api/v1/admin/x')).rejects.toMatchObject({ status: 403, errorCode: null })
  })

  it('401이면 토큰을 갱신하고 한 번 다시 요청한다', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(json(200, { success: true, data: null }))
      .mockResolvedValueOnce(json(200, { success: true, data: 'ok' }))
    vi.stubGlobal('fetch', fetchMock)

    await expect(api('/api/v1/x')).resolves.toBe('ok')
    expect(fetchMock.mock.calls.map((c) => c[0])).toEqual(['/api/v1/x', '/api/v1/auth/refresh', '/api/v1/x'])
  })

  it('갱신도 실패하면 401 ApiError를 던진다', async () => {
    const fetchMock = vi
      .fn()
      .mockResolvedValueOnce(new Response(null, { status: 401 }))
      .mockResolvedValueOnce(json(401, { success: false, message: '세션이 없습니다.', errorCode: 'ERR-002' }))
    vi.stubGlobal('fetch', fetchMock)

    await expect(api('/api/v1/x')).rejects.toMatchObject({ status: 401 })
    expect(fetchMock).toHaveBeenCalledTimes(2)
  })

  it('본문이 있으면 JSON Content-Type을 붙인다', async () => {
    const fetchMock = vi.fn().mockResolvedValue(json(200, { success: true, data: null }))
    vi.stubGlobal('fetch', fetchMock)

    await api('/api/v1/x', { method: 'POST', body: JSON.stringify({ a: 1 }) })
    const headers = fetchMock.mock.calls[0][1].headers as Headers
    expect(headers.get('Content-Type')).toBe('application/json')
  })
})

describe('shouldRetry', () => {
  it('서버 오류와 네트워크 오류는 두 번까지 다시 시도한다', () => {
    for (const error of [new ApiError(503, '', null), new TypeError('Failed to fetch')]) {
      expect([0, 1, 2].map((failures) => shouldRetry(failures, error))).toEqual([true, true, false])
    }
  })

  it('4xx는 다시 보내도 같은 결과라 바로 포기한다', () => {
    for (const status of [400, 401, 404, 429]) {
      expect(shouldRetry(0, new ApiError(status, '', null))).toBe(false)
    }
  })
})
