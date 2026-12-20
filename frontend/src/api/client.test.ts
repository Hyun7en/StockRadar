import { afterEach, describe, expect, it, vi } from 'vitest'
import { api, ApiError } from './client'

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
