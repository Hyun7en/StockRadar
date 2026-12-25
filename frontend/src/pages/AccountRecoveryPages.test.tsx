import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => vi.unstubAllGlobals())

const asGuest: Routes = {
  'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }),
}
const sms: Routes = {
  'POST /api/v1/auth/sms-codes': ok(null),
  'POST /api/v1/auth/sms-codes/verify': ok(null),
}

const calls = (fetchMock: ReturnType<typeof renderApp>, key: string) =>
  fetchMock.mock.calls.filter(([url, init]) => `${init?.method ?? 'GET'} ${url}` === key)
const bodies = (fetchMock: ReturnType<typeof renderApp>, key: string) =>
  calls(fetchMock, key).map(([, init]) => JSON.parse(init!.body as string))

async function verifyPhone(phone: string) {
  await userEvent.type(await screen.findByLabelText('휴대폰 번호'), phone)
  await userEvent.click(screen.getByRole('button', { name: '인증번호 받기' }))
  await userEvent.type(await screen.findByLabelText('인증번호'), '123456')
  await userEvent.click(screen.getByRole('button', { name: '확인' }))
  await screen.findByText('휴대폰 인증이 완료되었습니다.')
}

describe('아이디 찾기', () => {
  it('로그인 화면에서 들어가고, 번호를 인증해야 찾을 수 있다', async () => {
    const fetchMock = renderApp('/login', { ...asGuest, ...sms, 'POST /api/v1/auth/find-id': ok(['us****@test.com', 'ab****@test.com']) })

    await userEvent.click(await screen.findByRole('link', { name: '아이디 찾기' }))
    expect(await screen.findByRole('heading', { name: '아이디 찾기' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '아이디 찾기' })).toBeDisabled()

    await verifyPhone('01011112222')
    await userEvent.click(screen.getByRole('button', { name: '아이디 찾기' }))

    const list = await screen.findByRole('list', { name: '찾은 아이디' })
    expect(list).toHaveTextContent('us****@test.com')
    expect(list).toHaveTextContent('ab****@test.com')
    expect(bodies(fetchMock, 'POST /api/v1/auth/find-id')).toEqual([{ phone: '01011112222' }])
  })

  it('가입한 아이디가 없으면 알려 준다', async () => {
    renderApp('/find-id', { ...asGuest, ...sms, 'POST /api/v1/auth/find-id': ok([]) })

    await verifyPhone('01099999999')
    await userEvent.click(screen.getByRole('button', { name: '아이디 찾기' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('이 번호로 가입한 아이디가 없습니다.')
  })
})

describe('비밀번호 재설정', () => {
  it('이메일을 보내면 가입 여부와 상관없이 같은 안내를 보여 준다', async () => {
    const fetchMock = renderApp('/password-reset', { ...asGuest, 'POST /api/v1/auth/password-reset-mails': ok(null) })

    await userEvent.type(await screen.findByLabelText('이메일'), ' me@test.com ')
    await userEvent.click(screen.getByRole('button', { name: '재설정 메일 받기' }))

    expect(await screen.findByRole('status')).toHaveTextContent('입력하신 이메일이 가입되어 있다면 재설정 링크를 보냈습니다.')
    expect(bodies(fetchMock, 'POST /api/v1/auth/password-reset-mails')).toEqual([{ email: 'me@test.com' }])
  })

  it('로그인 화면으로 돌아갈 수 있다', async () => {
    renderApp('/password-reset', asGuest)
    await userEvent.click(await screen.findByRole('link', { name: '로그인으로 돌아가기' }))
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
  })

  it('요청이 많으면 서버 메시지를 보여 준다', async () => {
    renderApp('/password-reset', {
      ...asGuest,
      'POST /api/v1/auth/password-reset-mails': fail(429, 'ERR-028', '요청이 너무 많습니다. 잠시 후 다시 시도해주세요.'),
    })

    await userEvent.type(await screen.findByLabelText('이메일'), 'me@test.com')
    await userEvent.click(screen.getByRole('button', { name: '재설정 메일 받기' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('요청이 너무 많습니다.')
  })

  it('링크로 들어오면 새 비밀번호를 받고, 바꾸면 로그인 화면에서 안내한다', async () => {
    const fetchMock = renderApp('/password-reset?token=tok-1', { ...asGuest, 'POST /api/v1/auth/password-reset': ok(null) })

    expect(await screen.findByLabelText('새 비밀번호')).toHaveAccessibleDescription(/영문·숫자·특수문자 8~72자/)
    await userEvent.type(screen.getByLabelText('새 비밀번호'), 'newpw123')
    await userEvent.type(screen.getByLabelText('새 비밀번호 확인'), 'different')
    await userEvent.click(screen.getByRole('button', { name: '비밀번호 바꾸기' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('비밀번호가 서로 다릅니다.')
    expect(calls(fetchMock, 'POST /api/v1/auth/password-reset')).toHaveLength(0)

    await userEvent.clear(screen.getByLabelText('새 비밀번호 확인'))
    await userEvent.type(screen.getByLabelText('새 비밀번호 확인'), 'newpw123')
    await userEvent.click(screen.getByRole('button', { name: '비밀번호 바꾸기' }))

    expect(await screen.findByText('비밀번호를 바꿨습니다. 새 비밀번호로 로그인해 주세요.')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '로그인' })).toBeInTheDocument()
    expect(bodies(fetchMock, 'POST /api/v1/auth/password-reset')).toEqual([{ token: 'tok-1', newPassword: 'newpw123' }])
  })

  it('만료된 링크는 서버 메시지를 보여 주고, 재설정 메일을 다시 받으러 갈 수 있다', async () => {
    renderApp('/password-reset?token=old', {
      ...asGuest,
      'POST /api/v1/auth/password-reset': fail(400, 'ERR-030', '유효하지 않거나 만료된 링크입니다. 비밀번호 재설정을 다시 요청해주세요.'),
    })

    await userEvent.type(await screen.findByLabelText('새 비밀번호'), 'newpw123')
    await userEvent.type(screen.getByLabelText('새 비밀번호 확인'), 'newpw123')
    await userEvent.click(screen.getByRole('button', { name: '비밀번호 바꾸기' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('만료된 링크')

    await userEvent.click(screen.getByRole('link', { name: '재설정 메일 다시 받기' }))
    expect(await screen.findByRole('heading', { name: '비밀번호 재설정' })).toBeInTheDocument()
    expect(screen.getByLabelText('이메일')).toBeInTheDocument()
  })

  it('링크가 만료된 것이 아니면 다시 받으라고 하지 않는다', async () => {
    renderApp('/password-reset?token=tok-1', {
      ...asGuest,
      'POST /api/v1/auth/password-reset': fail(400, 'ERR-001', '비밀번호는 영문과 숫자를 하나 이상 넣어 주세요.'),
    })

    await userEvent.type(await screen.findByLabelText('새 비밀번호'), 'onlyletters')
    await userEvent.type(screen.getByLabelText('새 비밀번호 확인'), 'onlyletters')
    await userEvent.click(screen.getByRole('button', { name: '비밀번호 바꾸기' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('영문과 숫자를 하나 이상')
    expect(screen.queryByRole('link', { name: '재설정 메일 다시 받기' })).not.toBeInTheDocument()
  })
})
