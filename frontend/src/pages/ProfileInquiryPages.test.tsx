import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { redirectTo } from '../api/redirect'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

vi.mock('../api/redirect', () => ({ redirectTo: vi.fn() }))

afterEach(() => {
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

const member = { memberId: 'user1@test.com', role: 'MEMBER' }
const admin = { memberId: 'admin@test.com', role: 'ADMIN' }
const asMember: Routes = { 'GET /api/v1/auth/me': ok(member) }
const asAdmin: Routes = { 'GET /api/v1/auth/me': ok(admin) }

const calls = (fetchMock: ReturnType<typeof renderApp>, key: string) =>
  fetchMock.mock.calls.filter(([url, init]) => `${init?.method ?? 'GET'} ${url}` === key)
const bodies = (fetchMock: ReturnType<typeof renderApp>, key: string) =>
  calls(fetchMock, key).map(([, init]) => JSON.parse(init!.body as string))

describe('회원 정보', () => {
  const profile = { memberId: 'user1@test.com', nickname: '홍길동', memberPhone: '01011112222', linkedProviders: ['discord'], hasPassword: true }
  const patch = (init?: RequestInit) => ok({ ...profile, ...JSON.parse(init!.body as string) })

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
    await userEvent.click(screen.getByRole('button', { name: '저장' }))

    expect(await screen.findByText('회원정보를 수정했습니다.')).toBeInTheDocument()
    expect(bodies(fetchMock, 'PATCH /api/v1/members/me')).toEqual([{ nickname: '새닉네임', memberPhone: '01011112222' }])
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
    await userEvent.click(screen.getByRole('button', { name: '저장' }))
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

  it('연결한 소셜 계정을 보여 주고, 연결을 누르면 제공자 인증 화면으로 간다', async () => {
    const fetchMock = renderApp('/profile', {
      ...asMember,
      'GET /api/v1/members/me': ok(profile),
      'POST /api/v1/members/me/social-links/naver': ok({ authorizationUrl: '/oauth2/authorization/naver' }),
    })

    const list = within(await screen.findByRole('list'))
    expect(list.getByText('연결됨')).toBeInTheDocument()
    expect(list.queryByRole('button', { name: '디스코드 연결' })).not.toBeInTheDocument()
    await userEvent.click(list.getByRole('button', { name: '네이버 연결' }))

    await vi.waitFor(() => expect(redirectTo).toHaveBeenCalledWith('/oauth2/authorization/naver'))
    expect(calls(fetchMock, 'POST /api/v1/members/me/social-links/naver')).toHaveLength(1)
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
    expect(form.getByRole('alert')).toHaveTextContent('새 비밀번호가 서로 다릅니다.')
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

describe('회원 탈퇴', () => {
  const profile = { memberId: 'user1@test.com', nickname: '홍길동', memberPhone: null, linkedProviders: ['naver'], hasPassword: true }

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
    expect(bodies(fetchMock, 'DELETE /api/v1/members/me')).toEqual([{ password: 'wrong' }, { password: 'my-pw12' }])
  })

  it('비밀번호가 없는 회원은 동의만 하고 탈퇴한다', async () => {
    const fetchMock = renderApp('/profile/withdraw', {
      ...asMember,
      'GET /api/v1/members/me': ok({ ...profile, hasPassword: false }),
      'DELETE /api/v1/members/me': ok(null),
    })

    await userEvent.click(await screen.findByRole('checkbox'))
    expect(screen.queryByLabelText('비밀번호')).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '탈퇴하기' }))
    await vi.waitFor(() => expect(bodies(fetchMock, 'DELETE /api/v1/members/me')).toEqual([{ password: null }]))
  })

  it('탈퇴하고 열린 로그인 화면에서 결과를 알린다', async () => {
    renderApp('/login?withdrawn=true', { 'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }) })
    expect(await screen.findByText(/탈퇴했습니다/)).toBeInTheDocument()
  })
})

describe('고객문의', () => {
  it('분류·제목·내용을 보내고 접수 번호를 보여 준 뒤 폼을 비운다', async () => {
    const fetchMock = renderApp('/inquiry', {
      ...asMember,
      'POST /api/v1/inquiries': { status: 201, body: { success: true, data: { inquiryId: 12 } } },
    })

    await userEvent.selectOptions(await screen.findByLabelText('분류'), '결제 관련')
    await userEvent.type(screen.getByLabelText('제목'), ' 환불 ')
    await userEvent.type(screen.getByLabelText('내용'), '환불해 주세요')
    expect(screen.getByText('7/255')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '문의하기' }))

    expect(await screen.findByText('문의가 접수되었습니다 (접수 번호 12).')).toBeInTheDocument()
    expect(bodies(fetchMock, 'POST /api/v1/inquiries')).toEqual([{ title: '환불', category: 3, content: '환불해 주세요' }])
    expect(screen.getByLabelText('제목')).toHaveValue('')
  })

  it('서버 검증 오류를 보여 준다', async () => {
    renderApp('/inquiry', { ...asMember, 'POST /api/v1/inquiries': fail(400, 'ERR-001', '문의 내용을 입력하세요.') })

    await userEvent.selectOptions(await screen.findByLabelText('분류'), '기타')
    await userEvent.type(screen.getByLabelText('제목'), '제목')
    await userEvent.type(screen.getByLabelText('내용'), ' ')
    await userEvent.click(screen.getByRole('button', { name: '문의하기' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('문의 내용을 입력하세요.')
  })
})

describe('관리자 문의 관리', () => {
  const inquiry = {
    inquiryId: 5,
    inquiryTitle: '배송 문의',
    inquiryCategory: 2,
    inquiryContent: '언제 오나요?\n급해요',
    inquiryStatus: 0,
    createdAt: '2026-12-03T09:30:00',
    memberEmail: 'user1@test.com',
  }

  it('회원은 관리자 화면을 볼 수 없고 API도 부르지 않는다', async () => {
    const fetchMock = renderApp('/admin/inquiries', asMember)
    expect(await screen.findByRole('alert')).toHaveTextContent('관리자만 볼 수 있는 화면입니다.')
    expect(calls(fetchMock, 'GET /api/v1/admin/inquiries')).toHaveLength(0)
  })

  it('목록은 분류 이름과 상세 링크를 보여 준다', async () => {
    renderApp('/admin/inquiries', { ...asAdmin, 'GET /api/v1/admin/inquiries': ok([inquiry]) })

    expect(await screen.findByRole('link', { name: '배송 문의' })).toHaveAttribute('href', '/admin/inquiries/5')
    expect(screen.getByText('기술 지원')).toBeInTheDocument()
    expect(screen.getByText('2026-12-03 09:30')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '문의 관리' })).toBeInTheDocument()
  })

  it('답변할 문의가 없으면 알려 준다', async () => {
    renderApp('/admin/inquiries', { ...asAdmin, 'GET /api/v1/admin/inquiries': ok([]) })
    expect(await screen.findByText('답변할 문의가 없습니다.')).toBeInTheDocument()
  })

  it('답변을 보내면 답변 완료로 바뀌고 목록을 다시 받는다', async () => {
    const fetchMock = renderApp('/admin/inquiries/5', {
      ...asAdmin,
      'GET /api/v1/admin/inquiries/5': ok(inquiry),
      'POST /api/v1/admin/inquiries/5/answer': ok({ mailSent: true }),
      'GET /api/v1/admin/inquiries': ok([]),
    })

    expect(await screen.findByRole('heading', { name: '배송 문의' })).toBeInTheDocument()
    expect(screen.getByText(/언제 오나요/)).toHaveTextContent('언제 오나요? 급해요')
    const form = screen.getByRole('form', { name: '답변' })
    await userEvent.type(within(form).getByLabelText('답변 제목'), '답변드립니다')
    await userEvent.type(within(form).getByLabelText('답변 내용'), '내일 도착합니다')
    await userEvent.click(within(form).getByRole('button', { name: '답변 보내기' }))

    expect(await screen.findByText('답변한 문의입니다. 답변은 문의자 이메일로 보냈습니다.')).toBeInTheDocument()
    expect(screen.queryByRole('form', { name: '답변' })).not.toBeInTheDocument()
    expect(bodies(fetchMock, 'POST /api/v1/admin/inquiries/5/answer')).toEqual([
      { processingTitle: '답변드립니다', processingContent: '내일 도착합니다' },
    ])
  })

  it('메일이 실패해도 답변은 등록되고, 메일이 가지 않았다고 알린다 (#110)', async () => {
    renderApp('/admin/inquiries/5', {
      ...asAdmin,
      'GET /api/v1/admin/inquiries/5': ok(inquiry),
      'POST /api/v1/admin/inquiries/5/answer': ok({ mailSent: false }),
      'GET /api/v1/admin/inquiries': ok([]),
    })

    const form = await screen.findByRole('form', { name: '답변' })
    await userEvent.type(within(form).getByLabelText('답변 제목'), '답변')
    await userEvent.type(within(form).getByLabelText('답변 내용'), '내용')
    await userEvent.click(within(form).getByRole('button', { name: '답변 보내기' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('답변은 등록했지만 문의자에게 메일을 보내지 못했습니다.')
    expect(screen.queryByRole('form', { name: '답변' })).not.toBeInTheDocument()
  })

  it('이미 답변한 문의는 서버 오류 메시지를 보여 준다', async () => {
    renderApp('/admin/inquiries/5', {
      ...asAdmin,
      'GET /api/v1/admin/inquiries/5': ok(inquiry),
      'POST /api/v1/admin/inquiries/5/answer': fail(409, 'ERR-029', '이미 답변한 문의입니다.'),
    })

    const form = await screen.findByRole('form', { name: '답변' })
    await userEvent.type(within(form).getByLabelText('답변 제목'), '답변')
    await userEvent.type(within(form).getByLabelText('답변 내용'), '내용')
    await userEvent.click(within(form).getByRole('button', { name: '답변 보내기' }))
    expect(await within(form).findByRole('alert')).toHaveTextContent('이미 답변한 문의입니다.')
  })
})
