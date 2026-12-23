import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

const asGuest: Routes = {
  'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }),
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

  it('개인정보 처리방침은 비회원의 수집 항목, IP 보관 기간, 비밀번호로 지우는 방법을 알려 준다 (#230)', async () => {
    renderApp('/privacy', asGuest)
    expect(await screen.findByText(/비회원\): 닉네임, 비밀번호\(암호화해 저장\), 작성 IP/)).toBeInTheDocument()
    expect(screen.getByText(/비회원의 작성 IP: 쓴 날부터 3개월 뒤 지웁니다.*백업에 남은 사본은 그 뒤 16일 안에/)).toBeInTheDocument()
    expect(screen.getByText(/삭제한 댓글은 화면에서 바로 사라지지만, 그 게시글이 완전히 지워질 때까지 보관합니다/)).toBeInTheDocument()
    expect(screen.getByText(/비회원 게시글·댓글은 쓸 때 정한 비밀번호로 지울 수 있습니다/)).toHaveTextContent(
      '비밀번호를 잊었으면 로그인한 뒤 고객문의로 알려 주세요.',
    )
  })
})

describe('예시 데이터 안내 (#193)', () => {
  it('배포된 사이트는 모든 화면 위에 안내를 보여 주고, 소개에서 자세히 설명한다', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/about', asGuest)
    expect(await screen.findByText(/예시 데이터로 운영하는 체험 사이트/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '자세히' })).toHaveAttribute('href', '/about')
    expect(screen.getByRole('heading', { name: '예시 데이터 안내' })).toBeInTheDocument()
  })

  it('배포된 사이트의 알림 소개에는 SMS가 없고, 디스코드 DM 조건을 알려 준다 (#213)', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/about', asGuest)
    const card = within((await screen.findByRole('heading', { name: '재고 알림' })).parentElement!)
    expect(card.getByText(/이메일·Discord 중/)).toBeInTheDocument()
    expect(card.queryByText(/SMS/)).not.toBeInTheDocument()
    expect(screen.getByText(/StockRadar 봇과 같은 디스코드 서버/)).toBeInTheDocument()
  })

  it('개발 화면에는 안내가 없다', async () => {
    renderApp('/about', asGuest)
    expect(await screen.findByRole('heading', { name: 'StockRadar 소개' })).toBeInTheDocument()
    expect(screen.queryByText(/예시 데이터/)).not.toBeInTheDocument()
  })
})
