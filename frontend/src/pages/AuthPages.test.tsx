import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

const guest = { memberId: null, role: 'GUEST' }
const member = { memberId: 'user1@test.com', role: 'MEMBER', nickname: '레이더' }
const base: Routes = { 'GET /api/v1/auth/me': ok(guest) }

const calls = (fetchMock: ReturnType<typeof renderApp>, key: string) =>
  fetchMock.mock.calls.filter(([url, init]) => `${init?.method ?? 'GET'} ${url}` === key).map(([, init]) => JSON.parse(String(init?.body ?? 'null')))

describe('로그인', () => {
  it('성공하면 홈으로 가고 메뉴가 회원 메뉴로 바뀐다', async () => {
    const fetchMock = renderApp('/login', { ...base, 'POST /api/v1/auth/login': ok(member) })

    await userEvent.type(await screen.findByLabelText('이메일'), 'user1@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'pw')
    await userEvent.click(screen.getByRole('button', { name: '로그인' }))

    expect(await screen.findByRole('button', { name: '레이더' })).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: /기다리던 그래픽카드/ })).toBeInTheDocument()
    expect(calls(fetchMock, 'POST /api/v1/auth/login')).toEqual([{ memberId: 'user1@test.com', memberPw: 'pw', rememberMe: false }])
  })

  it('로그인 상태 유지는 기본이 꺼짐이고, 체크하면 일반 로그인과 소셜 로그인에 모두 적용된다', async () => {
    const fetchMock = renderApp('/login', { ...base, 'POST /api/v1/auth/login': ok(member) })
    const remember = await screen.findByRole('checkbox', { name: /로그인 상태 유지/ })
    expect(remember).not.toBeChecked()
    expect(remember).toHaveAccessibleDescription(/공용 PC에서는 쓰지 마세요/)

    await userEvent.click(remember)
    expect(screen.getByRole('link', { name: '구글로 로그인' })).toHaveAttribute('href', '/oauth2/authorization/google?remember=true')

    await userEvent.type(screen.getByLabelText('이메일'), 'user1@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'pw')
    await userEvent.click(screen.getByRole('button', { name: '로그인' }))
    await screen.findByRole('button', { name: '레이더' })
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

describe('공개 사이트의 로그인 화면 (#196)', () => {
  it('배포된 사이트에는 회원가입이 있고, 문자가 필요한 아이디 찾기는 없다 (#361)', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/login', base)
    expect(await screen.findByRole('link', { name: '구글로 로그인' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '디스코드로 로그인' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '회원가입' })).toHaveAttribute('href', '/signup')
    expect(screen.queryByRole('link', { name: '아이디 찾기' })).not.toBeInTheDocument()
  })

  it('개발 화면에는 모두 있다', async () => {
    renderApp('/login', base)
    for (const name of ['회원가입', '아이디 찾기']) {
      expect(await screen.findByRole('link', { name })).toBeInTheDocument()
    }
  })
})

const agree = '이용약관에 동의하고, 만 14세 이상입니다'
const socialAccount = { provider: 'google', email: 'new@test.com', suggestedNickname: '회원123456' }

describe('약관 동의 (#281, #320)', () => {
  it.each(['/signup', '/signup/social'])('%s: 직접 체크해야 가입할 수 있고, 쓰던 입력이 남게 새 탭으로 연다', async (path) => {
    renderApp(path, { ...base, 'GET /api/v1/auth/social-signup': ok(socialAccount) })
    const main = within(await screen.findByRole('main'))
    const box = await main.findByRole('checkbox', { name: agree })
    expect(box).not.toBeChecked()
    expect(box).toBeRequired()
    const terms = main.getByRole('link', { name: '이용약관' })
    for (const [link, href] of [[terms, '/terms'], [main.getByRole('link', { name: '개인정보 처리방침 보기' }), '/privacy']] as const) {
      expect(link).toHaveAttribute('href', href)
      expect(link).toHaveAttribute('target', '_blank')
    }
  })
})

describe('로그아웃', () => {
  it('헤더의 닉네임 메뉴에서 로그아웃하면 서버에 알리고, 로그인 화면이 아니라 홈으로 간다 (#322, #340)', async () => {
    const fetchMock = renderApp('/wishlist', { ...base, 'GET /api/v1/auth/me': ok(member), 'POST /api/v1/auth/logout': ok(null) })

    await userEvent.click(await screen.findByRole('button', { name: '레이더' }))
    await userEvent.click(within(screen.getByRole('banner')).getByRole('link', { name: '로그아웃' }))

    expect(await screen.findByRole('link', { name: '로그인' })).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: /기다리던 그래픽카드/ })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '레이더' })).not.toBeInTheDocument()
    expect(calls(fetchMock, 'POST /api/v1/auth/logout')).toHaveLength(1)
  })

  it('/logout 주소로 바로 들어와도 로그아웃 후 홈으로', async () => {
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

  // 이메일·휴대폰 인증 칸은 같은 모양이라, 칸 이름으로 범위를 좁혀 누른다 (모양 클래스에 기대지 않게)
  const box = (label: string) => within(screen.getByRole('group', { name: `${label} 인증` }))

  async function fillForm(pwConfirm = 'pw123456', phone = '01012345678') {
    await userEvent.type(await screen.findByLabelText('이메일'), 'new@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'pw123456')
    await userEvent.type(screen.getByLabelText('비밀번호 확인'), pwConfirm)
    await userEvent.type(screen.getByLabelText('닉네임'), '새회원')
    if (phone) await userEvent.type(screen.getByLabelText('휴대폰 번호'), phone)
    await userEvent.click(screen.getByRole('checkbox', { name: agree }))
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
      { memberId: 'new@test.com', memberPw: 'pw123456', nickname: '새회원', memberPhone: '01012345678', agreed: true },
    ])
  })

  it('휴대폰 번호는 비워도 가입된다 (#361)', async () => {
    const fetchMock = renderApp('/signup', { ...base, ...verifyRoutes, 'POST /api/v1/members': { status: 201, body: { success: true, data: null } } })
    await fillForm('pw123456', '')
    await verifyEmail()
    await userEvent.click(screen.getByRole('button', { name: '가입하기' }))

    expect(await screen.findByText('회원가입이 완료되었습니다. 로그인해 주세요.')).toBeInTheDocument()
    expect(calls(fetchMock, 'POST /api/v1/members')).toEqual([
      { memberId: 'new@test.com', memberPw: 'pw123456', nickname: '새회원', memberPhone: null, agreed: true },
    ])
  })

  it('배포된 사이트에는 휴대폰 번호 칸이 없고 이메일 인증만으로 가입된다 (#361)', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/signup', { ...base, ...verifyRoutes, 'POST /api/v1/members': { status: 201, body: { success: true, data: null } } })
    expect(await screen.findByRole('button', { name: '가입하기' })).toBeInTheDocument()
    expect(screen.queryByLabelText('휴대폰 번호')).not.toBeInTheDocument()

    await fillForm('pw123456', '')
    await verifyEmail()
    await userEvent.click(screen.getByRole('button', { name: '가입하기' }))
    expect(await screen.findByText('회원가입이 완료되었습니다. 로그인해 주세요.')).toBeInTheDocument()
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

  it('휴대폰 번호를 적었으면 인증 전에는 가입 요청을 보내지 않는다', async () => {
    const fetchMock = renderApp('/signup', { ...base, ...verifyRoutes })
    await fillForm()
    await verifyEmail()

    await userEvent.click(screen.getByRole('button', { name: '가입하기' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('휴대폰 인증을 완료하거나 번호를 지워 주세요.')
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
    const fetchMock = renderApp('/signup', base)
    await fillForm('different')

    await userEvent.click(screen.getByRole('button', { name: '가입하기' }))

    expect(screen.getByText('비밀번호가 서로 다릅니다.')).toBeInTheDocument()
    expect(calls(fetchMock, 'POST /api/v1/members')).toHaveLength(0)
  })

  it('비밀번호 규칙을 안내하고, 서버가 거절하면 그 메시지를 보여 준다', async () => {
    const rule = '비밀번호는 영문·숫자·특수문자 8~72자로, 영문과 숫자를 하나 이상 넣어 주세요. (공백·한글 불가)'
    renderApp('/signup', { ...base, ...verifyRoutes, 'POST /api/v1/members': fail(400, 'ERR-001', rule) })
    expect(await screen.findByText(/영문·숫자·특수문자 8~72자/)).toBeInTheDocument()
    expect(screen.getByLabelText('비밀번호')).toHaveAttribute('maxLength', '72')
    expect(screen.getByLabelText('비밀번호')).toHaveAccessibleDescription(/영문·숫자·특수문자 8~72자.*공백·한글 불가/)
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

  /** 다음 요청 하나를 answer를 부를 때까지 기다리게 한다 */
  function holdNext(fetchMock: ReturnType<typeof renderApp>) {
    let answer = () => {}
    fetchMock.mockImplementationOnce(
      () => new Promise((resolve) => (answer = () => resolve(new Response(JSON.stringify({ success: true, data: null }))))),
    )
    return () => answer()
  }

  it('인증번호를 다시 받으면 칸은 그대로 있고, 넣었던 번호와 틀렸다는 오류가 지워진다', async () => {
    const fetchMock = renderApp('/signup', {
      ...base,
      'POST /api/v1/auth/sms-codes': ok(null),
      'POST /api/v1/auth/sms-codes/verify': fail(400, 'ERR-026', '인증번호가 일치하지 않거나 만료되었습니다.'),
    })
    await fillForm()
    await verifyBy('휴대폰 번호', '', '000000')
    expect(await screen.findByRole('alert')).toBeInTheDocument()

    const answer = holdNext(fetchMock)
    await userEvent.click(box('휴대폰 번호').getByRole('button', { name: '다시 받기' }))
    expect(screen.getByLabelText('인증번호')).toHaveValue('000000')

    answer()
    expect(await screen.findByText('인증번호를 보냈습니다. 3분 안에 입력해 주세요.')).toBeInTheDocument()
    expect(screen.getByLabelText('인증번호')).toHaveValue('')
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(calls(fetchMock, 'POST /api/v1/auth/sms-codes')).toHaveLength(2)
  })

  it('인증번호를 받는 중에 번호를 바꾸면 인증번호 칸이 나오지 않는다', async () => {
    const fetchMock = renderApp('/signup', { ...base, ...verifyRoutes })
    await fillForm()

    const answer = holdNext(fetchMock)
    await userEvent.click(box('휴대폰 번호').getByRole('button', { name: '인증번호 받기' }))
    await userEvent.type(screen.getByLabelText('휴대폰 번호'), '{Backspace}9')
    answer()

    // 바꾼 번호로 받을 수 있는 처음 상태다
    await waitFor(() => expect(box('휴대폰 번호').getByRole('button', { name: '인증번호 받기' })).toBeEnabled())
    expect(screen.queryByLabelText('인증번호')).not.toBeInTheDocument()
  })

  it('확인을 기다리는 사이에 번호를 바꾸면 바꾼 번호는 인증되지 않는다', async () => {
    const fetchMock = renderApp('/signup', { ...base, ...verifyRoutes })
    await fillForm()
    await userEvent.click(box('휴대폰 번호').getByRole('button', { name: '인증번호 받기' }))
    await userEvent.type(await screen.findByLabelText('인증번호'), '123456')

    const answer = holdNext(fetchMock)
    await userEvent.click(box('휴대폰 번호').getByRole('button', { name: '확인' }))
    // 기다리는 동안 다시 받으면 성공한 인증이 버려진다
    expect(box('휴대폰 번호').getByRole('button', { name: '다시 받기' })).toBeDisabled()
    await userEvent.type(screen.getByLabelText('휴대폰 번호'), '{Backspace}9')
    await act(async () => answer())

    expect(screen.queryByText('휴대폰 인증이 완료되었습니다.')).not.toBeInTheDocument()
    expect(screen.getByLabelText('휴대폰 번호')).toBeEnabled()
    expect(box('휴대폰 번호').getByRole('button', { name: '인증번호 받기' })).toBeEnabled()
  })

  it('이미 계정이 있으면 로그인 화면으로 갈 수 있다', async () => {
    renderApp('/signup', base)
    await userEvent.click(await within(screen.getByRole('main')).findByRole('link', { name: '로그인' }))
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
  })
})

describe('소셜 로그인', () => {
  it('제공자별 버튼은 백엔드 OAuth2 시작 주소로 간다', async () => {
    renderApp('/login', base)
    expect(await screen.findByRole('link', { name: '구글로 로그인' })).toHaveAttribute('href', '/oauth2/authorization/google')
    expect(screen.getByRole('link', { name: '디스코드로 로그인' })).toHaveAttribute('href', '/oauth2/authorization/discord')
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('처음 로그인하면 바로 가입되지 않고 가입 화면으로 간다고 알린다', async () => {
    renderApp('/login', base)
    expect(await screen.findByText('구글이나 디스코드로 처음 로그인하면 가입 화면으로 이어집니다.')).toBeInTheDocument()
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

describe('탈퇴한 지 30일이 안 된 소셜 계정 (#367)', () => {
  it('다시 가입할 수 있는 날을 알려 주고 홈으로 갈 수 있다', async () => {
    renderApp('/signup/blocked?until=2099-01-30', base)
    expect(await screen.findByRole('heading', { name: '아직 다시 가입할 수 없어요' })).toBeInTheDocument()
    expect(screen.getByText('탈퇴한 지 30일이 지나야 해요. 2099년 1월 30일부터 가입할 수 있어요.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '홈으로' })).toHaveAttribute('href', '/')
  })

  it('주소의 날짜가 날짜가 아니면 보여 주지 않는다', async () => {
    renderApp('/signup/blocked?until=아무말', base)
    expect(await screen.findByText('탈퇴한 지 30일이 지나야 해요.')).toBeInTheDocument()
  })
})

describe('소셜 가입 (#320)', () => {
  const GET = 'GET /api/v1/auth/social-signup'
  const POST = 'POST /api/v1/auth/social-signup'
  const expired = fail(400, 'ERR-051', '가입을 마칠 수 있는 시간(10분)이 지났습니다. 다시 로그인해 주세요.')
  const nickname = () => screen.findByLabelText('닉네임')
  const join = async () => {
    await userEvent.click(screen.getByRole('checkbox', { name: agree }))
    await userEvent.click(screen.getByRole('button', { name: '가입하기' }))
  }

  it('추천 닉네임 그대로 동의만 하면 가입되고, 로그인된 채 홈으로 간다', async () => {
    const fetchMock = renderApp('/signup/social', { ...base, [GET]: ok(socialAccount), [POST]: ok(member) })
    expect(await nickname()).toHaveValue('회원123456')
    expect(screen.getByText(/구글 계정으로 가입합니다/)).toHaveTextContent('new@test.com')

    await join()

    expect(await screen.findByRole('button', { name: '레이더' })).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: /기다리던 그래픽카드/ })).toBeInTheDocument()
    expect(calls(fetchMock, POST)).toEqual([{ nickname: '회원123456', agreed: true }])
    expect(calls(fetchMock, GET)).toHaveLength(1) // 가입한 뒤 다시 물으면 만료됐다는 안내가 잠깐 보인다
  })

  it('동의하지 않으면 요청을 보내지 않는다', async () => {
    const fetchMock = renderApp('/signup/social', { ...base, [GET]: ok(socialAccount), [POST]: ok(member) })
    await nickname()
    await userEvent.click(screen.getByRole('button', { name: '가입하기' }))
    expect(calls(fetchMock, POST)).toHaveLength(0)
  })

  it('닉네임이 겹치면 알려 주고, 바꿔서 다시 가입할 수 있다', async () => {
    const fetchMock = renderApp('/signup/social', {
      ...base,
      [GET]: ok({ provider: 'discord', email: null, suggestedNickname: '회원123456' }),
      [POST]: (init) => (JSON.parse(String(init?.body)).nickname === '레이더' ? ok(member) : fail(409, 'ERR-034', '이미 쓰고 있는 닉네임입니다. 다른 닉네임을 써 주세요.')),
    })
    await nickname()
    expect(screen.getByText('디스코드 계정으로 가입합니다.')).toBeInTheDocument()
    await join()
    expect(await screen.findByRole('alert')).toHaveTextContent('이미 쓰고 있는 닉네임입니다. 다른 닉네임을 써 주세요.')

    await userEvent.clear(await nickname())
    expect(await nickname()).toHaveValue('') // 지우면 추천 닉네임이 다시 채워지지 않는다
    await userEvent.type(await nickname(), '레이더')
    await userEvent.click(screen.getByRole('button', { name: '가입하기' }))

    expect(await screen.findByRole('button', { name: '레이더' })).toBeInTheDocument()
    expect(calls(fetchMock, POST)).toEqual([{ nickname: '회원123456', agreed: true }, { nickname: '레이더', agreed: true }])
  })

  it.each([
    ['화면을 열 때', { [GET]: expired }],
    ['가입할 때', { [GET]: ok(socialAccount), [POST]: expired }],
  ])('%s 시간이 지났으면 입력칸 대신 다시 로그인하라고 안내한다', async (when, routes: Routes) => {
    renderApp('/signup/social', { ...base, ...routes })
    if (when === '가입할 때') {
      await nickname()
      await join()
    }
    expect(await screen.findByRole('alert')).toHaveTextContent('시간(10분)이 지났습니다. 다시 로그인해 주세요.')
    expect(screen.queryByLabelText('닉네임')).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('link', { name: '로그인으로 돌아가기' }))
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
  })

  it('서버가 잠깐 끊겨 못 불러왔으면 다시 시도할 수 있다', async () => {
    let up = false
    renderApp('/signup/social', { ...base, [GET]: () => (up ? ok(socialAccount) : { status: 503 }) })
    const retry = await screen.findByRole('button', { name: '다시 시도' })
    up = true
    await userEvent.click(retry)
    expect(await nickname()).toHaveValue('회원123456')
  })
})
