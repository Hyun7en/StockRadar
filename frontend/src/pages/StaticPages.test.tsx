import { screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => vi.unstubAllGlobals())

const asGuest: Routes = {
  'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }),
  'POST /api/v1/auth/refresh': { status: 401 },
}

describe('정적 페이지', () => {
  it('소개는 API 없이 그린다', async () => {
    const fetchMock = renderApp('/about', asGuest)
    expect(await screen.findByRole('heading', { name: 'StockRadar 소개' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '재고 알림' })).toBeInTheDocument()
    expect(fetchMock.mock.calls.every(([url]) => String(url).startsWith('/api/v1/auth/'))).toBe(true)
  })

  it('개인정보 처리방침은 수집 항목과 처리를 맡기는 곳을 보여 준다', async () => {
    renderApp('/privacy', asGuest)
    expect(await screen.findByRole('heading', { name: '개인정보 처리방침' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '1. 수집하는 항목' })).toBeInTheDocument()
    expect(screen.getByText(/CoolSMS/)).toBeInTheDocument()
    expect(screen.getAllByRole('link', { name: '고객문의' })[0]).toHaveAttribute('href', '/inquiry')
  })
})
