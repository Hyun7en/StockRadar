import { screen, within } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { legal } from '../legal'
import { ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
  Object.assign(legal, { email: '', effectiveDate: '', serverCompany: '' })
})

const asGuest: Routes = {
  'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }),
}

describe('정적 페이지', () => {
  it('소개는 API 없이 그린다', async () => {
    const fetchMock = renderApp('/about', asGuest)
    expect(await screen.findByRole('heading', { name: 'StockRadar 소개' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '알림을 받는 방법' })).toBeInTheDocument()
    expect(within(screen.getByRole('main')).queryByRole('img')).not.toBeInTheDocument() // 예시 띠가 실제 재고처럼 읽히지 않는다
    expect(fetchMock.mock.calls.every(([url]) => String(url).startsWith('/api/v1/auth/'))).toBe(true)
  })

  it('개인정보 처리방침은 수집 항목과 처리를 맡기는 곳을 보여 준다', async () => {
    renderApp('/privacy', asGuest)
    expect(await screen.findByRole('heading', { name: '개인정보 처리방침' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '1. 수집하는 항목' })).toBeInTheDocument()
    expect(screen.getByText(/CoolSMS/)).toBeInTheDocument()
    expect(screen.getAllByRole('link', { name: '고객문의' })[0]).toHaveAttribute('href', '/inquiry')
  })

  it('개인정보 처리방침은 비회원의 수집 항목, IP 보관 기간, 비밀번호로 고치고 지우는 방법을 알려 준다 (#230)', async () => {
    renderApp('/privacy', asGuest)
    expect(await screen.findByText(/비회원\): 닉네임, 비밀번호\(암호화해 저장\), 작성 IP/)).toBeInTheDocument()
    expect(screen.getByText(/비회원의 작성 IP: 쓴 날부터 3개월 뒤 지웁니다.*백업에 남은 사본은 그 뒤 16일 안에/)).toBeInTheDocument()
    expect(screen.getByText(/삭제한 댓글은 화면에서 바로 사라지지만, 그 게시글이 완전히 지워질 때까지 보관합니다/)).toBeInTheDocument()
    expect(screen.getByText(/비회원 게시글·댓글은 쓸 때 정한 비밀번호로 고치거나 지울 수 있습니다\./)).toHaveTextContent(
      '비밀번호를 잊었으면 로그인한 뒤 고객문의로 알려 주세요.',
    )
  })
})

describe('이용약관과 개인정보 처리방침 (#281)', () => {
  it('이용약관은 비회원 글과 댓글을 비밀번호로 고치거나 지운다고 알려 준다 (#387)', async () => {
    renderApp('/terms', asGuest)
    expect(await screen.findByText(/비회원 글과 댓글은 쓸 때 정한 비밀번호로 고치거나 지웁니다\. 비회원은 링크와 사진을/)).toBeInTheDocument()
  })

  const headings = async (path: string, title: string) => {
    renderApp(path, asGuest)
    await screen.findByRole('heading', { name: title, level: 1 })
    return screen.getAllByRole('heading', { level: 2 }).map((heading) => heading.textContent)
  }

  it('처리방침에 법에서 정한 항목이 모두 있다', async () => {
    expect(await headings('/privacy', '개인정보 처리방침')).toEqual([
      '1. 수집하는 항목',
      '2. 이용 목적과 근거',
      '3. 처리를 맡기는 곳',
      '4. 국외 이전',
      '5. 보관 기간',
      '6. 파기 절차와 방법',
      '7. 안전성 확보 조치',
      '8. 쿠키',
      '9. 이용자의 권리',
      '10. 담당 부서와 연락처',
    ])
  })

  it('동의 없이 처리하는 항목과 법적 근거를 적고, 횟수를 셀 때 이메일도 쓴다는 것을 알린다', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/privacy', asGuest)
    expect(await screen.findByText(/동의를 따로 받지 않습니다\(개인정보 보호법 제15조 제1항 제4호, 계약 이행\): 회원 정보/)).toBeInTheDocument()
    expect(screen.getByText(/같은 항 제6호, 정당한 이익\): 비회원의 작성 IP, 횟수를 세는 접속 IP와 이메일/)).toBeInTheDocument()
    expect(screen.getByText(/^횟수를 세는 접속 IP와 이메일: 로그인 실패, 인증번호 요청, 비밀번호 확인과 재설정/)).toBeInTheDocument()
    expect(screen.getByText(/^횟수를 세는 접속 IP와 이메일: 길어야 하루 쓰고, 서버 파일에서도 이틀 안에/)).toBeInTheDocument()
  })

  it('보낸 메일의 사본을 지우는 때와 관리자 접속기록을 남긴다는 것을 알린다 (#283)', async () => {
    renderApp('/privacy', asGuest)
    expect(await screen.findByText(/^보낸 메일의 사본: .*매달 지우므로 길어도 두 달 안에 없어집니다/)).toBeInTheDocument()
    expect(screen.getByText('관리자가 문의, 신고, 비회원의 작성 IP를 본 기록을 1년 동안 남깁니다.')).toBeInTheDocument()
  })

  it('이메일로 보낸 요청의 항목, 근거, 맡기는 곳, 지우는 때와 방법을 적는다 (#285)', async () => {
    renderApp('/privacy', asGuest)
    expect(await screen.findByText('이메일로 보낸 요청: 보낸 사람의 이메일과 내용')).toBeInTheDocument()
    expect(screen.getByText(/제4호, 계약 이행\): .*이메일로 보낸 문의/)).toBeInTheDocument()
    expect(screen.getByText(/같은 항 제2호, 법에서 정한 의무\): 요청한 사람의 이메일과 내용/)).toBeInTheDocument()
    expect(screen.getByText(/^Google\(Gmail\): .*이메일로 보낸 요청 받기/)).toBeInTheDocument()
    expect(screen.getByText(/^보내는 항목: 주고받는 사람의 이메일/)).toBeInTheDocument()
    expect(screen.getByText(/^이메일로 보낸 요청: 처리가 끝난 것을 매달 지우므로, 끝난 뒤 길어도 두 달 안에/)).toBeInTheDocument()
    expect(screen.getByText('보낸 메일의 사본과 처리가 끝난 받은 메일은 운영자가 매달 직접 지우고 휴지통도 비웁니다.')).toBeInTheDocument()
  })

  it('가입을 마치기 전의 정보와 쿠키를 적는다 (#320, #361)', async () => {
    renderApp('/privacy', asGuest)
    expect(await screen.findByText(/^가입을 마치지 않은 이메일과 소셜 계정 고유 ID: 길어도 20분만/)).toBeInTheDocument()
    expect(screen.getByText(/^SOCIAL_SIGNUP: .*길어야 10분/)).toBeInTheDocument()
  })

  it('외국 회사마다 연락처, 보내는 항목, 나라, 목적, 보관 기간, 거부하는 방법을 적는다', async () => {
    renderApp('/privacy', asGuest)
    for (const [name, contact] of [
      ['Vercel Inc.', 'privacy@vercel.com'],
      ['Google LLC (Gmail)', 'googlekrsupport@google.com'],
      ['Discord Inc.', 'dpo@discord.com'],
    ]) {
      const company = within((await screen.findByRole('heading', { name })).parentElement!)
      expect(company.getByText(`연락처: ${contact}`)).toBeInTheDocument()
      for (const label of ['보내는 항목', '나라, 시기, 방법', '목적', '보관 기간', '거부하는 방법']) {
        expect(company.getByText(new RegExp(`^${label}:`))).toBeInTheDocument()
      }
      expect(company.getByRole('link')).toHaveAttribute('target', '_blank')
    }
  })

  it('이용약관은 거래, 정보의 한계, 신고 처리, 바뀔 때를 알려 준다. 하지 않는 일은 적지 않는다', async () => {
    expect(await headings('/terms', '이용약관')).toEqual([
      '1. 서비스가 하는 일',
      '2. 재고, 가격, 추천, 뉴스',
      '3. 회원과 비회원',
      '4. 글, 댓글, 사진',
      '5. 신고와 처리',
      '6. 약관이 바뀔 때',
      '7. 문의',
    ])
    expect(screen.getByText(/판매처의 지금 값과 다를 수 있습니다/)).toBeInTheDocument()
    expect(screen.getByText(/불리하게 바뀌면 30일 전부터/)).toBeInTheDocument()
    expect(screen.queryByText(/글쓴이에게/)).not.toBeInTheDocument()
    expect(screen.queryByText(/예시 데이터/)).not.toBeInTheDocument()
  })

  it.each(['/terms', '/privacy'])('%s: 아직 정하지 않은 시행일과 이메일은 그렇다고 적는다', async (path) => {
    renderApp(path, asGuest)
    expect(await screen.findByText('시행일: 공개 전에 정합니다')).toBeInTheDocument()
    expect(screen.getByText('이메일: 공개 전에 정합니다')).toBeInTheDocument()
    if (path === '/privacy') expect(screen.getByText(/^서버 업체\(공개 전에 정합니다\):/)).toBeInTheDocument()
  })

  it.each(['/terms', '/privacy'])('%s: 값을 채우면 그 값이 나온다', async (path) => {
    Object.assign(legal, { email: 'help@example.com', effectiveDate: '2027년 1월 10일', serverCompany: '예시서버' })
    renderApp(path, asGuest)
    expect(await screen.findByText('시행일: 2027년 1월 10일')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'help@example.com' })).toHaveAttribute('href', 'mailto:help@example.com')
    if (path === '/privacy') expect(screen.getByText(/^예시서버:/)).toBeInTheDocument()
    expect(screen.queryByText(/공개 전에 정합니다/)).not.toBeInTheDocument()
  })

  it('배포된 사이트의 처리방침에는 받지 않는 정보와 쓰지 않는 회사가 없다', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/privacy', asGuest)
    expect(await screen.findByText(/^소셜 로그인\(구글·Discord\)/)).toBeInTheDocument()
    expect(screen.getByRole('main')).not.toHaveTextContent(/SMS|문자|휴대폰|네이버/)
    // 공개 사이트에서도 이메일로 가입한다 (#361)
    expect(screen.getByText('이메일로 가입: 이메일(아이디), 비밀번호(암호화해 저장), 닉네임')).toBeInTheDocument()
    expect(screen.getByText(/^횟수를 세는 접속 IP와 이메일: 로그인 실패, 인증번호 요청/)).toBeInTheDocument()
    expect(screen.getByText(/^Google\(Gmail\): 가입 인증/)).toBeInTheDocument()
  })

  it('배포된 사이트의 이용약관은 모두 예시라는 것을 맨 먼저 알린다', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/terms', asGuest)
    const main = within(await screen.findByRole('main'))
    expect((await main.findAllByRole('listitem'))[0]).toHaveTextContent('제품, 판매처, 가격, 재고는 모두 예시')
    expect(main.queryByText(/판매처의 지금 값/)).not.toBeInTheDocument()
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
    const card = within((await screen.findByRole('heading', { name: '2. 받을 곳 정하기' })).parentElement!)
    expect(card.getByText(/이메일이나 디스코드 DM으로/)).toBeInTheDocument()
    expect(card.queryByText(/SMS|문자/)).not.toBeInTheDocument()
    expect(screen.getByText(/StockRadar 봇과 같은 디스코드 서버/)).toBeInTheDocument()
  })

  it('개발 화면에는 안내가 없다', async () => {
    renderApp('/about', asGuest)
    expect(await screen.findByRole('heading', { name: 'StockRadar 소개' })).toBeInTheDocument()
    expect(screen.queryByText(/예시 데이터/)).not.toBeInTheDocument()
  })
})
