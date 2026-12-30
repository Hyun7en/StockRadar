import { afterEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError, isServerDown, shouldRetry } from './client'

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

  it('본문이 있으면 JSON Content-Type을 붙인다', async () => {
    const fetchMock = vi.fn().mockResolvedValue(json(200, { success: true, data: null }))
    vi.stubGlobal('fetch', fetchMock)

    await api('/api/v1/x', { method: 'POST', body: JSON.stringify({ a: 1 }) })
    const headers = fetchMock.mock.calls[0][1].headers as Headers
    expect(headers.get('Content-Type')).toBe('application/json')
  })
})

describe('isServerDown', () => {
  it('연결하지 못했거나 프록시가 502~504로 답한 것만 서버가 꺼진 것으로 본다', () => {
    expect(isServerDown(new TypeError('Failed to fetch'))).toBe(true)
    expect([502, 503, 504].map((status) => isServerDown(new ApiError(status, '', null)))).toEqual([true, true, true])
    expect([400, 401, 403, 404, 429, 500].some((status) => isServerDown(new ApiError(status, '', null)))).toBe(false)
    expect(isServerDown(null)).toBe(false)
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
