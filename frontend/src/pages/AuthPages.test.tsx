import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

const guest = { memberId: null, role: 'GUEST' }
const member = { memberId: 'user1@test.com', role: 'MEMBER' }
const base: Routes = { 'GET /api/v1/auth/me': ok(guest) }

const calls = (fetchMock: ReturnType<typeof renderApp>, key: string) =>
  fetchMock.mock.calls.filter(([url, init]) => `${init?.method ?? 'GET'} ${url}` === key).map(([, init]) => JSON.parse(String(init?.body ?? 'null')))

describe('로그인', () => {
  it('성공하면 홈으로 가고 메뉴가 회원 메뉴로 바뀐다', async () => {
    const fetchMock = renderApp('/login', { ...base, 'POST /api/v1/auth/login': ok(member) })

    await userEvent.type(await screen.findByLabelText('이메일'), 'user1@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'pw')
    await userEvent.click(screen.getByRole('button', { name: '로그인' }))

    expect(await screen.findByRole('link', { name: '관심상품' })).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: 'PC 부품 재고·가격을 한곳에서' })).toBeInTheDocument()
    expect(calls(fetchMock, 'POST /api/v1/auth/login')).toEqual([{ memberId: 'user1@test.com', memberPw: 'pw', rememberMe: false }])
  })

  it('로그인 상태 유지는 기본이 꺼짐이고, 체크하면 일반 로그인과 소셜 로그인에 모두 적용된다', async () => {
    const fetchMock = renderApp('/login', { ...base, 'POST /api/v1/auth/login': ok(member) })
    const remember = await screen.findByRole('checkbox', { name: /로그인 상태 유지/ })
    expect(remember).not.toBeChecked()
    expect(remember).toHaveAccessibleDescription(/공용 PC에서는 쓰지 마세요/)

    await userEvent.click(remember)
    expect(screen.getByRole('link', { name: '네이버로 로그인' })).toHaveAttribute('href', '/oauth2/authorization/naver?remember=true')

    await userEvent.type(screen.getByLabelText('이메일'), 'user1@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'pw')
    await userEvent.click(screen.getByRole('button', { name: '로그인' }))
    await screen.findByRole('link', { name: '관심상품' })
    expect(calls(fetchMock, 'POST /api/v1/auth/login')).toEqual([{ memberId: 'user1@test.com', memberPw: 'pw', rememberMe: true }])
  })

  it('실패하면 서버 메시지를 보여 주고 그대로 있다', async () => {
    renderApp('/login', { ...base, 'POST /api/v1/auth/login': fail(401, 'ERR-027', '아이디 또는 비밀번호가 올바르지 않습니다.') })

    await userEvent.type(await screen.findByLabelText('이메일'), 'user1@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'bad')
    await userEvent.click(screen.getByRole('button', { name: '로그인' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('아이디 또는 비밀번호가 올바르지 않습니다.')
    expect(screen.getByRole('heading', { name: '로그인' })).toBeInTheDocument()
  })
})

describe('체험 계정 로그인 (#196)', () => {
  it('배포된 사이트에서는 버튼 한 번으로 로그인하고 보던 화면으로 돌아간다', async () => {
    vi.stubEnv('PROD', true)
    // 돌아간 화면이 로그인 여부를 다시 확인하므로, 로그인한 뒤에는 서버도 회원이라고 답해야 한다
    let me: object = guest
    const fetchMock = renderApp('/wishlist', {
      'GET /api/v1/auth/me': () => ok(me),
      'POST /api/v1/auth/demo-login': () => ok((me = { memberId: 'demo_0123456789ab', role: 'MEMBER' })),
      'GET /api/v1/members/me/notification-settings': ok({ emailNotification: true, smsNotification: false, discordNotification: false }),
      'GET /api/v1/members/me/interests?page=0': ok({ content: [], number: 0, totalPages: 0, totalElements: 0, first: true, last: true }),
    })

    await userEvent.click(await screen.findByRole('button', { name: '체험 계정으로 둘러보기' }))

    expect(await screen.findByRole('heading', { name: '관심상품' })).toBeInTheDocument()
    expect(calls(fetchMock, 'POST /api/v1/auth/demo-login')).toHaveLength(1)
  })

  it('배포된 사이트에는 쓸 수 없는 회원가입, 아이디 찾기, 네이버가 없다', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/login', base)
    expect(await screen.findByRole('link', { name: '구글로 로그인' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '디스코드로 로그인' })).toBeInTheDocument()
    for (const name of ['네이버로 로그인', '회원가입', '아이디 찾기']) {
      expect(screen.queryByRole('link', { name })).not.toBeInTheDocument()
    }
  })

  it('너무 많이 만들어 막히면 이유를 보여 준다', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/login', { ...base, 'POST /api/v1/auth/demo-login': fail(429, 'ERR-028', '체험 계정을 너무 많이 만들었습니다.') })
    await userEvent.click(await screen.findByRole('button', { name: '체험 계정으로 둘러보기' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('체험 계정을 너무 많이 만들었습니다.')
  })

  it('개발 화면에는 체험 버튼이 없고 가입할 수 있다', async () => {
    renderApp('/login', base)
    expect(await screen.findByRole('link', { name: '회원가입' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '체험 계정으로 둘러보기' })).not.toBeInTheDocument()
  })
})

describe('로그아웃', () => {
  it('메뉴의 로그아웃은 서버에 알리고 비로그인 메뉴로 바꾼다', async () => {
    const fetchMock = renderApp('/', { ...base, 'GET /api/v1/auth/me': ok(member), 'POST /api/v1/auth/logout': ok(null) })

    await userEvent.click(await screen.findByRole('button', { name: '로그아웃' }))

    expect(await screen.findByRole('link', { name: '로그인' })).toBeInTheDocument()
    expect(calls(fetchMock, 'POST /api/v1/auth/logout')).toHaveLength(1)
  })

  it('/logout 주소(옛 화면 링크)도 로그아웃 후 홈으로', async () => {
    const fetchMock = renderApp('/logout', { ...base, 'GET /api/v1/auth/me': ok(member), 'POST /api/v1/auth/logout': ok(null) })

    expect(await screen.findByRole('link', { name: '로그인' })).toBeInTheDocument()
    expect(calls(fetchMock, 'POST /api/v1/auth/logout').length).toBeGreaterThan(0)
  })
})

describe('회원가입', () => {
  const verifyRoutes: Routes = {
    'POST /api/v1/auth/email-codes': ok(null),
    'POST /api/v1/auth/email-codes/verify': ok(null),
    'POST /api/v1/auth/sms-codes': ok(null),
    'POST /api/v1/auth/sms-codes/verify': ok(null),
  }

  // 이메일·휴대폰 인증 칸은 같은 모양이라, 칸(입력 이름)으로 범위를 좁혀 누른다
  const box = (label: string) => within(screen.getByLabelText(label).closest('div.rounded') as HTMLElement)

  async function fillForm(pwConfirm = 'pw123456') {
    await userEvent.type(await screen.findByLabelText('이메일'), 'new@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'pw123456')
    await userEvent.type(screen.getByLabelText('비밀번호 확인'), pwConfirm)
    await userEvent.type(screen.getByLabelText('이름'), '새회원')
    await userEvent.type(screen.getByLabelText('휴대폰 번호'), '01012345678')
  }

  async function verifyBy(label: string, done: string, code = '123456') {
    await userEvent.click(box(label).getByRole('button', { name: '인증번호 받기' }))
    await userEvent.type(await box(label).findByLabelText('인증번호'), code)
    await userEvent.click(box(label).getByRole('button', { name: '확인' }))
    if (done) expect(await screen.findByText(done)).toBeInTheDocument()
  }

  const verifyEmail = () => verifyBy('이메일', '이메일 인증이 완료되었습니다.')
  const verifyPhone = () => verifyBy('휴대폰 번호', '휴대폰 인증이 완료되었습니다.')

  it('메일 인증 → 휴대폰 인증 → 가입하면 로그인 화면에서 완료 안내', async () => {
    const fetchMock = renderApp('/signup', { ...base, ...verifyRoutes, 'POST /api/v1/members': { status: 201, body: { success: true, data: null } } })
    await fillForm()

    await verifyEmail()
    expect(screen.getByLabelText('이메일')).toBeDisabled() // 인증 뒤 이메일 변경 금지
    await verifyPhone()
    expect(screen.getByLabelText('휴대폰 번호')).toBeDisabled() // 인증 뒤 번호 변경 금지

    await userEvent.click(screen.getByRole('button', { name: '가입하기' }))

    expect(await screen.findByText('회원가입이 완료되었습니다. 로그인해 주세요.')).toBeInTheDocument()
    expect(calls(fetchMock, 'POST /api/v1/auth/email-codes')).toEqual([{ email: 'new@test.com' }])
    expect(calls(fetchMock, 'POST /api/v1/auth/email-codes/verify')).toEqual([{ email: 'new@test.com', code: '123456' }])
    expect(calls(fetchMock, 'POST /api/v1/auth/sms-codes')).toEqual([{ phone: '01012345678' }])
    expect(calls(fetchMock, 'POST /api/v1/auth/sms-codes/verify')).toEqual([{ phone: '01012345678', code: '123456' }])
    expect(calls(fetchMock, 'POST /api/v1/members')).toEqual([
      { memberId: 'new@test.com', memberPw: 'pw123456', userName: '새회원', memberPhone: '01012345678' },
    ])
  })

  it('메일 인증 전에는 가입 요청을 보내지 않고, 인증을 진행하면 그 안내는 사라진다', async () => {
    const fetchMock = renderApp('/signup', { ...base, ...verifyRoutes })
    await fillForm()

    await userEvent.click(screen.getByRole('button', { name: '가입하기' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('이메일 인증을 먼저 완료해 주세요.')
    expect(calls(fetchMock, 'POST /api/v1/members')).toHaveLength(0)

    await userEvent.click(box('이메일').getByRole('button', { name: '인증번호 받기' }))
    expect(await screen.findByText('인증번호를 메일로 보냈습니다. 10분 안에 입력해 주세요.')).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('휴대폰 인증 전에는 가입 요청을 보내지 않는다', async () => {
    const fetchMock = renderApp('/signup', { ...base, ...verifyRoutes })
    await fillForm()
    await verifyEmail()

    await userEvent.click(screen.getByRole('button', { name: '가입하기' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('휴대폰 인증을 먼저 완료해 주세요.')
    expect(calls(fetchMock, 'POST /api/v1/members')).toHaveLength(0)
  })

  it('이미 가입한 이메일이면 인증번호를 받을 때 알려 준다', async () => {
    renderApp('/signup', { ...base, 'POST /api/v1/auth/email-codes': fail(409, 'ERR-022', '이미 존재하는 이메일입니다.') })
    await fillForm()

    await userEvent.click(box('이메일').getByRole('button', { name: '인증번호 받기' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('이미 존재하는 이메일입니다.')
    expect(screen.getByLabelText('이메일')).toBeEnabled()
  })

  it('비밀번호 확인이 다르면 막는다', async () => {
    renderApp('/signup', base)
    await fillForm('different')

    await userEvent.click(screen.getByRole('button', { name: '가입하기' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('비밀번호가 서로 다릅니다.')
  })

  it('비밀번호 규칙을 안내하고, 서버가 거절하면 그 메시지를 보여 준다', async () => {
    const rule = '비밀번호는 영문·숫자·특수문자 8~72자로, 영문과 숫자를 하나 이상 넣어 주세요. (공백·한글 불가)'
    renderApp('/signup', { ...base, ...verifyRoutes, 'POST /api/v1/members': fail(400, 'ERR-001', rule) })
    expect(await screen.findByText(/영문·숫자·특수문자 8~72자/)).toBeInTheDocument()
    expect(screen.getByLabelText('비밀번호')).toHaveAttribute('maxLength', '72')
    await fillForm()
    await verifyEmail()
    await verifyPhone()

    await userEvent.click(screen.getByRole('button', { name: '가입하기' }))
    expect(await screen.findByRole('alert')).toHaveTextContent(rule)
  })

  it('인증번호가 틀리면 서버 메시지를 보여 주고 인증되지 않는다', async () => {
    renderApp('/signup', {
      ...base,
      'POST /api/v1/auth/sms-codes': ok(null),
      'POST /api/v1/auth/sms-codes/verify': fail(400, 'ERR-026', '인증번호가 일치하지 않거나 만료되었습니다.'),
    })
    await fillForm()

    await verifyBy('휴대폰 번호', '', '000000')

    expect(await screen.findByRole('alert')).toHaveTextContent('인증번호가 일치하지 않거나 만료되었습니다.')
    expect(screen.getByLabelText('휴대폰 번호')).toBeEnabled()
  })
})

describe('소셜 로그인', () => {
  it('제공자별 버튼은 백엔드 OAuth2 시작 주소로 간다', async () => {
    renderApp('/login', base)
    expect(await screen.findByRole('link', { name: '네이버로 로그인' })).toHaveAttribute('href', '/oauth2/authorization/naver')
    expect(screen.getByRole('link', { name: '구글로 로그인' })).toHaveAttribute('href', '/oauth2/authorization/google')
    expect(screen.getByRole('link', { name: '디스코드로 로그인' })).toHaveAttribute('href', '/oauth2/authorization/discord')
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('실패하고 돌아오면 안내한다', async () => {
    renderApp('/login?error=oauth', base)
    expect(await screen.findByRole('alert')).toHaveTextContent('소셜 로그인에 실패했습니다.')
  })

  it('이메일이 기존 계정과 겹치면 로그인 후 연결하라고 안내한다', async () => {
    renderApp('/login?error=email_exists', base)
    expect(await screen.findByRole('alert')).toHaveTextContent('같은 이메일로 가입한 계정이 있습니다.')
  })
})
