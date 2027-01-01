import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { redirectTo } from '../api/redirect'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

vi.mock('../api/redirect', () => ({ redirectTo: vi.fn() }))

afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

const member = { memberId: 'user1@test.com', nickname: '홍길동', role: 'MEMBER' }
const asMember: Routes = { 'GET /api/v1/auth/me': ok(member) }

const calls = (fetchMock: ReturnType<typeof renderApp>, key: string) =>
  fetchMock.mock.calls.filter(([url, init]) => `${init?.method ?? 'GET'} ${url}` === key)
const bodies = (fetchMock: ReturnType<typeof renderApp>, key: string) =>
  calls(fetchMock, key).map(([, init]) => JSON.parse(init!.body as string))

describe('회원 정보', () => {
  const profile = { memberId: 'user1@test.com', nickname: '홍길동', memberPhone: '01011112222', linkedProviders: ['discord'], hasPassword: true }
  const patch = (init?: RequestInit) => ok({ ...profile, ...JSON.parse(init!.body as string) })

  const saveNickname = async (question: string) => {
    await userEvent.click(screen.getByRole('button', { name: '저장' }))
    await userEvent.click(within(screen.getByRole('dialog', { name: question })).getByRole('button', { name: '바꾸기' }))
  }

  it('비로그인은 로그인 화면으로 간다', async () => {
    renderApp('/profile', { 'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }) })
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
  })

  it('번호를 그대로 두면 인증 없이 닉네임만 바꾼다', async () => {
    const fetchMock = renderApp('/profile', { ...asMember, 'GET /api/v1/members/me': ok(profile), 'PATCH /api/v1/members/me': patch })

    const name = await screen.findByLabelText('닉네임')
    expect(screen.getByLabelText('이메일')).toHaveValue('user1@test.com')
    expect(screen.getByLabelText('휴대폰 번호')).toHaveValue('01011112222')
    expect(screen.queryByRole('button', { name: '인증번호 받기' })).not.toBeInTheDocument()
    await userEvent.clear(name)
    await userEvent.type(name, '새닉네임')
    await saveNickname("닉네임을 '새닉네임'으로 바꿀까요?")

    expect(await screen.findByText('회원정보를 수정했습니다.')).toBeInTheDocument()
    expect(bodies(fetchMock, 'PATCH /api/v1/members/me')).toEqual([{ nickname: '새닉네임', memberPhone: '01011112222' }])
    expect(screen.getByRole('button', { name: '새닉네임' })).toBeInTheDocument() // 헤더도 바로 바뀐다 (#322)
  })

  it('닉네임을 바꾸기 전에 묻고, 취소하면 보내지 않는다 (#362)', async () => {
    const fetchMock = renderApp('/profile', { ...asMember, 'GET /api/v1/members/me': ok(profile), 'PATCH /api/v1/members/me': patch })
    const name = await screen.findByLabelText('닉네임')
    expect(name).toHaveAccessibleDescription(/^한 번 바꾸면 30일 뒤에 다시 바꿀 수 있습니다/)
    await userEvent.type(name, '님')
    await userEvent.click(screen.getByRole('button', { name: '저장' }))
    const dialog = within(screen.getByRole('dialog', { name: "닉네임을 '홍길동님'으로 바꿀까요?" }))
    expect(dialog.getByText('30일 뒤에 다시 바꿀 수 있습니다.')).toBeInTheDocument()
    await userEvent.click(dialog.getByRole('button', { name: '취소' }))

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(name).toHaveValue('홍길동님')
    expect(calls(fetchMock, 'PATCH /api/v1/members/me')).toHaveLength(0)
  })

  const locked = { ...profile, nicknameChangeableAt: '2027-01-30T00:00:00' }
  it.each([
    ['오늘', new Date(2026, 11, 31, 15), '오늘 바꿨습니다. 2027년 1월 30일부터 다시 바꿀 수 있습니다.'],
    ['해가 바뀐 뒤', new Date(2027, 0, 5), '2026년 12월 31일에 바꿨습니다. 1월 30일부터 다시 바꿀 수 있습니다.'],
  ])('바꾼 지 30일이 안 됐으면 닉네임은 읽기만 되고, 번호는 고칠 수 있다: %s (#362)', async (_, today, note) => {
    vi.useFakeTimers({ now: today, toFake: ['Date'] })
    const fetchMock = renderApp('/profile', { ...asMember, 'GET /api/v1/members/me': ok(locked), 'PATCH /api/v1/members/me': patch })
    const name = await screen.findByLabelText('닉네임')
    expect(name).toHaveAttribute('readonly')
    expect(name).toHaveAccessibleDescription(note)

    await userEvent.clear(screen.getByLabelText('휴대폰 번호'))
    await userEvent.click(screen.getByRole('button', { name: '저장' }))
    expect(await screen.findByText('회원정보를 수정했습니다.')).toBeInTheDocument()
    expect(bodies(fetchMock, 'PATCH /api/v1/members/me')).toEqual([{ nickname: '홍길동', memberPhone: '' }])
  })

  it('배포된 사이트에서 닉네임이 잠겨 있으면 저장할 것이 없어 저장 버튼도 없다 (#362)', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/profile', { ...asMember, 'GET /api/v1/members/me': ok(locked) })
    expect(await screen.findByLabelText('닉네임')).toHaveAttribute('readonly')
    expect(screen.queryByRole('button', { name: '저장' })).not.toBeInTheDocument()
  })

  it('배포된 사이트는 문자를 보내지 않아 휴대폰 번호 칸이 없고, 저장해도 번호는 그대로다 (#213)', async () => {
    vi.stubEnv('PROD', true)
    const fetchMock = renderApp('/profile', { ...asMember, 'GET /api/v1/members/me': ok(profile), 'PATCH /api/v1/members/me': patch })

    await screen.findByLabelText('닉네임')
    expect(screen.queryByLabelText('휴대폰 번호')).not.toBeInTheDocument()
    expect(screen.queryByText(/재고 알림 문자/)).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '저장' }))

    expect(await screen.findByText('회원정보를 수정했습니다.')).toBeInTheDocument()
    expect(bodies(fetchMock, 'PATCH /api/v1/members/me')).toEqual([{ nickname: '홍길동', memberPhone: '01011112222' }])
  })

  it('디스코드 DM을 받는 조건을 알려 준다 (#213)', async () => {
    renderApp('/profile', { ...asMember, 'GET /api/v1/members/me': ok(profile) })
    expect(await screen.findByText(/StockRadar 봇과 같은 디스코드 서버/)).toBeInTheDocument()
  })

  it('남이 쓰는 닉네임이면 알려 주고, 규칙에 안 맞으면 보내지 않는다 (#199)', async () => {
    const fetchMock = renderApp('/profile', {
      ...asMember,
      'GET /api/v1/members/me': ok(profile),
      'PATCH /api/v1/members/me': fail(409, 'ERR-034', '이미 쓰고 있는 닉네임입니다. 다른 닉네임을 써 주세요.'),
    })

    const name = await screen.findByLabelText('닉네임')
    await userEvent.clear(name)
    await userEvent.type(name, '홍 길동')
    await userEvent.click(screen.getByRole('button', { name: '저장' }))
    expect(name).toBeInvalid()
    expect(calls(fetchMock, 'PATCH /api/v1/members/me')).toHaveLength(0)

    await userEvent.clear(name)
    await userEvent.type(name, '레이더')
    await saveNickname("닉네임을 '레이더'로 바꿀까요?")
    expect(await screen.findByRole('alert')).toHaveTextContent('이미 쓰고 있는 닉네임입니다.')
    expect(name).toHaveValue('레이더')
  })

  it('번호를 바꾸면 인증을 마쳐야 저장된다', async () => {
    const fetchMock = renderApp('/profile', {
      ...asMember,
      'GET /api/v1/members/me': ok(profile),
      'POST /api/v1/auth/sms-codes': ok(null),
      'POST /api/v1/auth/sms-codes/verify': ok(null),
      'PATCH /api/v1/members/me': patch,
    })

    const phone = await screen.findByLabelText('휴대폰 번호')
    await userEvent.clear(phone)
    await userEvent.type(phone, '01033334444')
    await userEvent.click(screen.getByRole('button', { name: '저장' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('바꾼 휴대폰 번호를 먼저 인증해 주세요.')
    expect(calls(fetchMock, 'PATCH /api/v1/members/me')).toHaveLength(0)

    await userEvent.click(screen.getByRole('button', { name: '인증번호 받기' }))
    await userEvent.type(await screen.findByLabelText('인증번호'), '123456')
    await userEvent.click(screen.getByRole('button', { name: '확인' }))
    await screen.findByText('휴대폰 인증이 완료되었습니다.')
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '저장' }))

    expect(await screen.findByText('회원정보를 수정했습니다.')).toBeInTheDocument()
    expect(bodies(fetchMock, 'POST /api/v1/auth/sms-codes/verify')).toEqual([{ phone: '01033334444', code: '123456' }])
    expect(bodies(fetchMock, 'PATCH /api/v1/members/me')).toEqual([{ nickname: '홍길동', memberPhone: '01033334444' }])
    // 저장 뒤에는 새 번호가 현재 번호라 다시 인증 버튼이 없다
    expect(screen.getByLabelText('휴대폰 번호')).toHaveValue('01033334444')
    expect(screen.getByLabelText('휴대폰 번호')).toBeEnabled()
    expect(screen.queryByRole('button', { name: '인증번호 받기' })).not.toBeInTheDocument()
  })

  describe('모든 기기에서 로그아웃 (#363)', () => {
    const LOGOUT_ALL = 'POST /api/v1/auth/logout-all'
    const open = async () => {
      await userEvent.click(await screen.findByRole('button', { name: '모든 기기에서 로그아웃' }))
      return within(screen.getByRole('dialog', { name: '모든 기기에서 로그아웃할까요?' }))
    }

    it('묻고 나서 끊고, 로그아웃한 채로 홈으로 간다', async () => {
      const fetchMock = renderApp('/profile', {
        ...asMember,
        'GET /api/v1/members/me': ok(profile),
        [LOGOUT_ALL]: ok(null),
        'POST /api/v1/auth/logout': ok(null),
      })
      const dialog = await open()
      expect(dialog.getByText('지금 쓰는 기기도 함께 로그아웃됩니다.')).toBeInTheDocument()
      await userEvent.click(dialog.getByRole('button', { name: '취소' }))
      expect(calls(fetchMock, LOGOUT_ALL)).toHaveLength(0)

      await userEvent.click((await open()).getByRole('button', { name: '모두 로그아웃' }))
      expect(await screen.findByRole('heading', { name: /기다리던 그래픽카드/ })).toBeInTheDocument()
      expect(screen.getByRole('link', { name: '로그인' })).toBeInTheDocument()
      expect(calls(fetchMock, LOGOUT_ALL)).toHaveLength(1)
    })

    it('실패하면 이유를 보여 주고 로그인은 그대로다', async () => {
      renderApp('/profile', {
        ...asMember,
        'GET /api/v1/members/me': ok(profile),
        [LOGOUT_ALL]: fail(503, 'ERR-033', '서버가 잠시 응답하지 못합니다. 잠시 후 다시 시도해주세요.'),
      })
      await userEvent.click((await open()).getByRole('button', { name: '모두 로그아웃' }))
      expect(await screen.findByRole('alert')).toHaveTextContent('서버가 잠시 응답하지 못합니다.')
      expect(screen.getByRole('button', { name: '홍길동' })).toBeInTheDocument()
    })
  })

  it('연결한 소셜 계정을 보여 주고, 연결을 누르면 제공자 인증 화면으로 간다', async () => {
    const fetchMock = renderApp('/profile', {
      ...asMember,
      'GET /api/v1/members/me': ok(profile),
      'POST /api/v1/members/me/social-links/google': ok({ authorizationUrl: '/oauth2/authorization/google' }),
    })

    const list = within(await screen.findByRole('list'))
    expect(list.getByText('연결됨')).toBeInTheDocument()
    expect(list.queryByRole('button', { name: '디스코드 연결' })).not.toBeInTheDocument()
    await userEvent.click(list.getByRole('button', { name: '구글 연결' }))

    await vi.waitFor(() => expect(redirectTo).toHaveBeenCalledWith('/oauth2/authorization/google'))
    expect(calls(fetchMock, 'POST /api/v1/members/me/social-links/google')).toHaveLength(1)
  })

  it('연결하고 돌아오면 결과를 알린다', async () => {
    renderApp('/profile?linked=discord', { ...asMember, 'GET /api/v1/members/me': ok(profile) })
    expect(await screen.findByText('디스코드 계정을 연결했습니다.')).toBeInTheDocument()
  })

  it('다른 회원에 연결된 소셜 계정이면 알린다', async () => {
    renderApp('/profile?link_error=already_linked', { ...asMember, 'GET /api/v1/members/me': ok(profile) })
    expect(await screen.findByRole('alert')).toHaveTextContent('이 소셜 계정은 이미 다른 회원에 연결되어 있습니다.')
  })

  it('현재 비밀번호를 확인하고 새 비밀번호로 바꾼다', async () => {
    const fetchMock = renderApp('/profile', {
      ...asMember,
      'GET /api/v1/members/me': ok(profile),
      'PUT /api/v1/members/me/password': (init) =>
        JSON.parse(init!.body as string).currentPassword === 'old-pw12' ? ok(null) : fail(400, 'ERR-017', '현재 비밀번호가 올바르지 않습니다.'),
    })

    await userEvent.click(await screen.findByRole('button', { name: '비밀번호 변경' }))
    const form = within(screen.getByRole('form', { name: '비밀번호 변경' }))
    await userEvent.type(form.getByLabelText('현재 비밀번호'), 'wrong')
    await userEvent.type(form.getByLabelText('새 비밀번호'), 'new-pw12')
    await userEvent.type(form.getByLabelText('새 비밀번호 확인'), 'new-pw13')
    await userEvent.click(form.getByRole('button', { name: '바꾸기' }))
    expect(form.getByText('비밀번호가 서로 다릅니다.')).toBeInTheDocument()
    expect(calls(fetchMock, 'PUT /api/v1/members/me/password')).toHaveLength(0)

    await userEvent.type(form.getByLabelText('새 비밀번호 확인'), '{Backspace}2')
    await userEvent.click(form.getByRole('button', { name: '바꾸기' }))
    expect(await form.findByText('현재 비밀번호가 올바르지 않습니다.')).toBeInTheDocument()

    await userEvent.clear(form.getByLabelText('현재 비밀번호'))
    await userEvent.type(form.getByLabelText('현재 비밀번호'), 'old-pw12')
    await userEvent.click(form.getByRole('button', { name: '바꾸기' }))
    expect(await screen.findByText('비밀번호를 바꿨습니다. 다른 기기는 모두 로그아웃됐습니다.')).toBeInTheDocument()
    expect(screen.queryByRole('form', { name: '비밀번호 변경' })).not.toBeInTheDocument()
    expect(bodies(fetchMock, 'PUT /api/v1/members/me/password').at(-1)).toEqual({ currentPassword: 'old-pw12', newPassword: 'new-pw12' })
  })

  it('소셜 계정 연결을 해제하면 다시 연결할 수 있다', async () => {
    renderApp('/profile?linked=discord', {
      ...asMember,
      'GET /api/v1/members/me': ok(profile),
      'DELETE /api/v1/members/me/social-links/discord': ok({ ...profile, linkedProviders: [] }),
    })

    await userEvent.click(await screen.findByRole('button', { name: '디스코드 연결 해제' }))
    expect(await screen.findByText('디스코드 계정 연결을 해제했습니다.')).toBeInTheDocument()
    expect(screen.queryByText('디스코드 계정을 연결했습니다.')).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: '디스코드 연결' })).toBeInTheDocument()
  })

  it('비밀번호가 없는 회원은 만드는 방법을 안내받고, 마지막 소셜 계정은 해제할 수 없다', async () => {
    renderApp('/profile', { ...asMember, 'GET /api/v1/members/me': ok({ ...profile, hasPassword: false }) })

    expect(await screen.findByRole('link', { name: '재설정 메일' })).toHaveAttribute('href', '/password-reset')
    expect(screen.queryByRole('button', { name: '비밀번호 변경' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '디스코드 연결 해제' })).not.toBeInTheDocument()
    expect(screen.getByText(/마지막 소셜 계정은 해제할 수 없습니다/)).toBeInTheDocument()
  })
})

describe('고칠 때도 비밀번호 확인 (#364)', () => {
  const profile = { memberId: 'user1@test.com', nickname: '홍길동', memberPhone: null, linkedProviders: ['google'], hasPassword: true, confirmWrites: false }
  const social = { ...profile, hasPassword: false }
  const PUT = 'PUT /api/v1/members/me/write-confirm'
  const CREATE = 'POST /api/v1/members/me/password'
  const box = () => screen.findByRole('checkbox', { name: '내 글과 댓글을 고칠 때도 비밀번호 확인' })

  it('켜는 것은 바로 되고, 끌 때는 비밀번호가 맞아야 한다', async () => {
    const fetchMock = renderApp('/profile', {
      ...asMember,
      'GET /api/v1/members/me': ok(profile),
      [PUT]: (init) => {
        const { enabled, password } = JSON.parse(init!.body as string)
        return enabled || password === 'my-pw12' ? ok({ ...profile, confirmWrites: enabled }) : fail(400, 'ERR-017', '현재 비밀번호가 올바르지 않습니다.')
      },
    })
    expect(await box()).not.toBeChecked()
    await userEvent.click(await box())
    await vi.waitFor(async () => expect(await box()).toBeChecked())
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()

    await userEvent.click(await box())
    const dialog = within(await screen.findByRole('dialog', { name: '비밀번호 확인 끄기' }))
    await userEvent.type(dialog.getByLabelText('비밀번호'), 'wrong{Enter}')
    expect(await dialog.findByRole('alert')).toHaveTextContent('현재 비밀번호가 올바르지 않습니다.')
    await userEvent.click(dialog.getByRole('button', { name: '취소' }))
    expect(await box()).toBeChecked()

    await userEvent.click(await box())
    await userEvent.type(within(await screen.findByRole('dialog')).getByLabelText('비밀번호'), 'my-pw12{Enter}')
    await vi.waitFor(async () => expect(await box()).not.toBeChecked())
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(bodies(fetchMock, PUT)).toEqual([
      { enabled: true, password: null },
      { enabled: false, password: 'wrong' },
      { enabled: false, password: 'my-pw12' },
    ])
  })

  it('비밀번호가 없는 회원은 이메일 인증번호로 비밀번호를 만들고 켠다', async () => {
    const fetchMock = renderApp('/profile', {
      ...asMember,
      'GET /api/v1/members/me': ok(social),
      'POST /api/v1/members/me/password-codes': ok(null),
      [CREATE]: (init) => (JSON.parse(init!.body as string).code === '123456' ? ok(null) : fail(400, 'ERR-018', '인증번호가 올바르지 않습니다.')),
      [PUT]: ok({ ...profile, confirmWrites: true }),
    })
    await userEvent.click(await box())
    expect(calls(fetchMock, PUT)).toHaveLength(0)
    const form = within(screen.getByRole('form', { name: '비밀번호 만들기' }))
    expect(form.getByText(/user1@test.com 주소로/)).toBeInTheDocument()
    await userEvent.click(form.getByRole('button', { name: '인증번호 받기' }))
    await userEvent.type(await form.findByLabelText('인증번호'), '000000')
    await userEvent.type(form.getByLabelText('새 비밀번호'), 'new-pw12')
    await userEvent.type(form.getByLabelText('새 비밀번호 확인'), 'new-pw12')
    await userEvent.click(form.getByRole('button', { name: '만들고 켜기' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('인증번호가 올바르지 않습니다.')
    expect(calls(fetchMock, PUT)).toHaveLength(0)

    await userEvent.clear(form.getByLabelText('인증번호'))
    await userEvent.type(form.getByLabelText('인증번호'), '123456')
    await userEvent.click(form.getByRole('button', { name: '만들고 켜기' }))
    await vi.waitFor(async () => expect(await box()).toBeChecked())
    expect(await box()).toHaveFocus()
    expect(screen.queryByRole('form', { name: '비밀번호 만들기' })).not.toBeInTheDocument()
    expect(screen.getByText('비밀번호를 만들고 켰습니다. 다른 기기는 모두 로그아웃됐습니다.')).toBeInTheDocument()
    expect(bodies(fetchMock, CREATE)[1]).toEqual({ code: '123456', newPassword: 'new-pw12' })
  })

  it('이메일이 없는 소셜 계정은 켤 수 없고 까닭이 보인다', async () => {
    renderApp('/profile', { ...asMember, 'GET /api/v1/members/me': ok({ ...social, memberId: 'discord_12345' }) })
    expect(await box()).toBeDisabled()
    expect(await box()).toHaveAccessibleDescription('이메일이 없는 계정은 쓸 수 없습니다.')
  })
})

describe('회원 탈퇴', () => {
  const profile = { memberId: 'user1@test.com', nickname: '홍길동', memberPhone: null, linkedProviders: ['google'], hasPassword: true }

  it('내용을 확인하고 비밀번호가 맞아야 탈퇴되고, 끝나면 페이지를 새로 연다', async () => {
    const fetchMock = renderApp('/profile', {
      ...asMember,
      'GET /api/v1/members/me': ok(profile),
      'DELETE /api/v1/members/me': (init) =>
        JSON.parse(init!.body as string).password === 'my-pw12' ? ok(null) : fail(400, 'ERR-017', '현재 비밀번호가 올바르지 않습니다.'),
    })

    await userEvent.click(await screen.findByRole('link', { name: '탈퇴 안내 보기' }))
    await userEvent.type(await screen.findByLabelText('비밀번호'), 'wrong')
    expect(screen.getByRole('button', { name: '탈퇴하기' })).toBeDisabled()
    await userEvent.click(screen.getByRole('checkbox', { name: /user1@test.com 계정을 탈퇴합니다/ }))
    await userEvent.click(screen.getByRole('button', { name: '탈퇴하기' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('현재 비밀번호가 올바르지 않습니다.')
    expect(redirectTo).not.toHaveBeenCalledWith('/login?withdrawn=true')

    await userEvent.clear(screen.getByLabelText('비밀번호'))
    await userEvent.type(screen.getByLabelText('비밀번호'), 'my-pw12')
    await userEvent.click(screen.getByRole('button', { name: '탈퇴하기' }))
    await vi.waitFor(() => expect(redirectTo).toHaveBeenCalledWith('/login?withdrawn=true'))
    expect(bodies(fetchMock, 'DELETE /api/v1/members/me')).toEqual(['wrong', 'my-pw12'].map((password) => ({ password, leaveDiscordServer: false })))
  })

  const DELETE = 'DELETE /api/v1/members/me'
  const social = { ...profile, hasPassword: false }
  const withoutEmail = { ...social, memberId: 'discord_12345', linkedProviders: ['google', 'discord'] }
  const withdrawButton = () => screen.findByRole('button', { name: '탈퇴하기' })

  it('비밀번호가 없는 회원은 이메일로 받은 번호를 확인해야 탈퇴할 수 있다 (#366)', async () => {
    const answers = [fail(403, 'ERR-059', '본인 확인을 먼저 해 주세요.'), ok(null)]
    const fetchMock = renderApp('/profile/withdraw', {
      ...asMember,
      'GET /api/v1/members/me': ok(social),
      'POST /api/v1/members/me/withdrawal/code': ok(null),
      'POST /api/v1/members/me/withdrawal/code/verify': (init) =>
        JSON.parse(init!.body as string).code === '123456' ? ok(null) : fail(400, 'ERR-018', '인증번호가 올바르지 않습니다.'),
      [DELETE]: () => answers.shift()!,
    })
    await userEvent.click(await screen.findByRole('checkbox'))
    expect(screen.queryByLabelText('비밀번호')).not.toBeInTheDocument()
    expect(screen.getByText('비밀번호가 없는 계정이라 이메일로 확인합니다.')).toBeInTheDocument()
    expect(screen.getByText('탈퇴가 끝나면 가입한 이메일로 알려 드립니다.')).toBeInTheDocument()
    expect(screen.getByText(/30일 동안은 같은 이메일이나 소셜 계정으로 다시 가입할 수 없습니다/)).toBeInTheDocument()
    expect(await withdrawButton()).toBeDisabled()

    await userEvent.click(screen.getByRole('button', { name: '인증번호 받기' }))
    await userEvent.type(await screen.findByLabelText('인증번호'), '000000')
    await userEvent.click(screen.getByRole('button', { name: '확인' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('인증번호가 올바르지 않습니다.')
    expect(await withdrawButton()).toBeDisabled()

    const confirm = async () => {
      await userEvent.clear(screen.getByLabelText('인증번호'))
      await userEvent.type(screen.getByLabelText('인증번호'), '123456')
      await userEvent.click(screen.getByRole('button', { name: '확인' }))
      expect(await screen.findByText('본인 확인을 마쳤습니다.')).toBeInTheDocument()
    }
    await confirm()
    expect(screen.queryByRole('button', { name: '다시 받기' })).not.toBeInTheDocument()
    await userEvent.click(await withdrawButton())

    // 확인한 지 10분이 지났으면 다시 확인한다
    expect(await screen.findByText('본인 확인을 먼저 해 주세요.')).toBeInTheDocument()
    expect(await withdrawButton()).toBeDisabled()
    await userEvent.click(screen.getByRole('button', { name: '다시 받기' }))
    await confirm()
    expect(screen.queryByText('본인 확인을 먼저 해 주세요.')).not.toBeInTheDocument()
    await userEvent.click(await withdrawButton())
    await vi.waitFor(() => expect(bodies(fetchMock, DELETE)).toEqual(Array(2).fill({ password: null, leaveDiscordServer: false })))
  })

  it('이메일이 없는 소셜 계정은 연결한 계정으로 다시 로그인해서 확인한다 (#366)', async () => {
    renderApp('/profile/withdraw', {
      ...asMember,
      'GET /api/v1/members/me': ok(withoutEmail),
      'POST /api/v1/members/me/withdrawal/social/discord': ok({ authorizationUrl: '/oauth2/authorization/discord?for=withdraw' }),
    })
    expect(await screen.findByText('이메일이 없는 계정이라 다시 로그인해서 확인합니다.')).toBeInTheDocument()
    expect(screen.queryByText(/가입한 이메일로 알려 드립니다/)).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('checkbox'))
    expect(await withdrawButton()).toBeDisabled()
    expect(screen.getByRole('button', { name: '구글로 확인' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '디스코드로 확인' }))
    await vi.waitFor(() => expect(redirectTo).toHaveBeenCalledWith('/oauth2/authorization/discord?for=withdraw'))
  })

  it.each([
    ['not_linked', '이 계정에 연결된 소셜 계정이 아닙니다.'],
    ['failed', '본인 확인을 하지 못했습니다. 다시 시도해 주세요.'],
    ['expired', '본인 확인을 하지 못했습니다. 다시 시도해 주세요.'],
  ])('다녀온 결과가 %s이면 까닭을 알리고 다시 확인할 수 있다', async (result, message) => {
    renderApp(`/profile/withdraw?social=${result}`, { ...asMember, 'GET /api/v1/members/me': ok(withoutEmail) })
    expect(await screen.findByRole('alert')).toHaveTextContent(message)
    expect(screen.getByRole('button', { name: '구글로 확인' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('checkbox'))
    expect(await withdrawButton()).toBeDisabled()
  })

  it('소셜 계정으로 확인하고 돌아오면 탈퇴할 수 있다', async () => {
    const fetchMock = renderApp('/profile/withdraw?social=confirmed', { ...asMember, 'GET /api/v1/members/me': ok(withoutEmail), [DELETE]: ok(null) })
    expect(await screen.findByText('본인 확인을 마쳤습니다.')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('checkbox'))
    await userEvent.click(await withdrawButton())
    await vi.waitFor(() => expect(bodies(fetchMock, DELETE)).toEqual([{ password: null, leaveDiscordServer: false }]))
  })

  it('디스코드 서버에서 나갈 수 있는 회원에게만 고르는 칸이 꺼진 채로 보이고, 고르면 함께 보낸다 (#368)', async () => {
    const fetchMock = renderApp('/profile/withdraw?social=confirmed', {
      ...asMember,
      'GET /api/v1/members/me': ok({ ...withoutEmail, canLeaveDiscordServer: true }),
      [DELETE]: ok(null),
    })
    const leave = await screen.findByRole('checkbox', { name: /디스코드 서버에서도 나가기/ })
    expect(leave).not.toBeChecked()
    await userEvent.click(leave)
    expect(await withdrawButton()).toBeDisabled() // 탈퇴 동의와는 따로다
    await userEvent.click(screen.getByRole('checkbox', { name: /계정을 탈퇴합니다/ }))
    await userEvent.click(await withdrawButton())
    await vi.waitFor(() => expect(bodies(fetchMock, DELETE)).toEqual([{ password: null, leaveDiscordServer: true }]))
  })

  it('탈퇴하고 열린 로그인 화면에서 결과를 알린다', async () => {
    renderApp('/login?withdrawn=true', { 'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }) })
    expect(await screen.findByText(/탈퇴했습니다/)).toBeInTheDocument()
  })
})

describe('고객문의', () => {
  const guest: Routes = { 'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }) }

  it('로그인하지 않아도 자주 묻는 질문이 모두 접힌 채 보이고, 누르면 답이 펼쳐진다 (#327)', async () => {
    renderApp('/inquiry', guest)

    const list = within(await screen.findByRole('list', { name: '자주 묻는 질문' }))
    expect(list.getAllByRole('listitem').length).toBeGreaterThan(3)
    expect(list.getByText('StockRadar 봇과 같은 디스코드 서버에 있어야 받을 수 있습니다.')).not.toBeVisible()

    await userEvent.click(list.getByText('디스코드 DM이 안 와요'))
    expect(list.getByText('StockRadar 봇과 같은 디스코드 서버에 있어야 받을 수 있습니다.')).toBeVisible()
    await userEvent.click(list.getByText('재입고 알림이 안 와요'))
    expect(list.getByRole('link', { name: '내 제품' })).toHaveAttribute('href', '/wishlist')
  })

  it('분류를 고르면 그 분류의 질문만 보인다', async () => {
    renderApp('/inquiry', guest)

    await userEvent.click(await screen.findByRole('button', { name: '커뮤니티' }))
    expect(screen.getByRole('button', { name: '커뮤니티' })).toHaveAttribute('aria-pressed', 'true')
    const list = within(screen.getByRole('list', { name: '자주 묻는 질문' }))
    expect(list.getAllByRole('listitem')).toHaveLength(1)
    expect(list.getByText('비회원 글 비밀번호를 잊었어요')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: '전체' }))
    expect(list.getAllByRole('listitem').length).toBeGreaterThan(1)
  })

  it.each([true, false])('체험 제품과 예시 데이터 질문은 배포한 사이트에서만 나온다: %s', async (shown) => {
    vi.stubEnv('PROD', shown)
    renderApp('/inquiry', guest)

    await screen.findByText('재입고 알림이 안 와요')
    expect(!!screen.queryByText('알림이 한 번 오고 꺼졌어요')).toBe(shown)
    expect(!!screen.queryByText('보이는 가격이 실제 가격인가요?')).toBe(shown)
    expect(!!screen.queryByRole('button', { name: '제품과 가격' })).toBe(shown)
  })

  it('문의하기는 로그인해야 쓰고, 로그인하면 돌아온다', async () => {
    let loggedIn = false
    renderApp('/inquiry', {
      'GET /api/v1/auth/me': () => ok(loggedIn ? member : { memberId: null, role: 'GUEST' }),
      'POST /api/v1/auth/login': () => {
        loggedIn = true
        return ok(member)
      },
    })

    await userEvent.click((await screen.findAllByRole('link', { name: '문의하기' }))[0])
    await userEvent.type(await screen.findByLabelText('이메일'), 'user1@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'pass1234')
    await userEvent.click(screen.getByRole('button', { name: '로그인' }))
    expect(await screen.findByRole('heading', { name: '문의하기' })).toBeInTheDocument()
  })

  it('분류, 제목, 내용을 보내면 잘 받았다고 알리고 내 문의로 이어 준다', async () => {
    const fetchMock = renderApp('/inquiry/new', {
      ...asMember,
      'POST /api/v1/inquiries': { status: 201, body: { success: true, data: { inquiryId: 12 } } },
    })

    await userEvent.selectOptions(await screen.findByLabelText('분류'), '계정')
    await userEvent.type(screen.getByLabelText('제목'), ' 환불 ')
    await userEvent.type(screen.getByLabelText('내용'), '환불해 주세요')
    expect(screen.getByText('7/255')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '문의하기' }))

    expect(await screen.findByRole('heading', { name: '문의를 잘 받았어요' })).toHaveFocus()
    expect(bodies(fetchMock, 'POST /api/v1/inquiries')).toEqual([{ title: '환불', category: 3, content: '환불해 주세요' }])
    expect(screen.getByRole('link', { name: '내 문의 보기' })).toHaveAttribute('href', '/profile/inquiries')
  })

  it('보내는 동안 버튼이 "보내는 중…"이고 다시 누를 수 없다 (#336)', async () => {
    let release = () => {}
    const fetchMock = renderApp('/inquiry/new', asMember)
    const reply = fetchMock.getMockImplementation()!
    fetchMock.mockImplementation(async (url, init) => {
      if (init?.method !== 'POST') return reply(url, init)
      await new Promise<void>((resolve) => (release = resolve))
      return Response.json({ success: true, data: { inquiryId: 12 } })
    })
    await userEvent.selectOptions(await screen.findByLabelText('분류'), '제품과 가격')
    await userEvent.type(screen.getByLabelText('제목'), '제목')
    await userEvent.type(screen.getByLabelText('내용'), '내용')
    await userEvent.dblClick(screen.getByRole('button', { name: '문의하기' }))
    expect(await screen.findByRole('button', { name: '보내는 중…' })).toBeDisabled()
    release()
    expect(await screen.findByText('문의를 잘 받았어요')).toBeInTheDocument()
    expect(calls(fetchMock, 'POST /api/v1/inquiries')).toHaveLength(1)
  })

  it('서버 검증 오류를 보여 준다', async () => {
    renderApp('/inquiry/new', { ...asMember, 'POST /api/v1/inquiries': fail(400, 'ERR-001', '문의 내용을 입력하세요.') })

    await userEvent.selectOptions(await screen.findByLabelText('분류'), '기타')
    await userEvent.type(screen.getByLabelText('제목'), '제목')
    await userEvent.type(screen.getByLabelText('내용'), ' ')
    await userEvent.click(screen.getByRole('button', { name: '문의하기' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('문의 내용을 입력하세요.')
  })
})
