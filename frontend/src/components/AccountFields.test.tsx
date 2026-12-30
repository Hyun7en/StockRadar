import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useState } from 'react'
import { describe, expect, it, vi } from 'vitest'
import { EmailField, PasswordConfirmField, PasswordField } from './AccountFields'

describe('비밀번호 칸 (#328)', () => {
  it('처음에는 가려져 있고, 눈 버튼은 자기 칸만 보였다 가린다', async () => {
    render(
      <>
        <PasswordField label="비밀번호" />
        <PasswordField label="다른 비밀번호" />
      </>,
    )
    const input = screen.getByLabelText('비밀번호')
    expect(input).toHaveAttribute('type', 'password')
    await userEvent.type(input, 'secret12')

    await userEvent.click(screen.getAllByRole('button', { name: '비밀번호 보기' })[0])
    expect(input).toHaveAttribute('type', 'text')
    expect(input).toHaveValue('secret12')
    expect(screen.getByLabelText('다른 비밀번호')).toHaveAttribute('type', 'password')

    await userEvent.click(screen.getByRole('button', { name: '비밀번호 숨기기' }))
    expect(input).toHaveAttribute('type', 'password')
  })

  function Pair({ onSubmit }: { onSubmit: () => void }) {
    const [password, setPassword] = useState('')
    const [confirm, setConfirm] = useState('')
    return (
      <form
        onSubmit={(e) => {
          e.preventDefault()
          onSubmit()
        }}
      >
        <PasswordField label="비밀번호" value={password} onChange={(e) => setPassword(e.target.value)} />
        <PasswordConfirmField label="비밀번호 확인" password={password} value={confirm} onChange={setConfirm} />
        <button>보내기</button>
      </form>
    )
  }

  it('확인 칸을 쓰기 시작하면 바로 비교하고, 위 칸을 고쳐도 다시 비교한다. 다르면 보내지지 않는다', async () => {
    const onSubmit = vi.fn()
    render(<Pair onSubmit={onSubmit} />)
    const [password, confirm] = [screen.getByLabelText('비밀번호'), screen.getByLabelText('비밀번호 확인')]

    await userEvent.type(password, 'secret12')
    expect(screen.getByRole('status')).toBeEmptyDOMElement()
    await userEvent.type(confirm, 'secret1')
    expect(screen.getByRole('status')).toHaveTextContent('비밀번호가 서로 다릅니다.')
    expect(confirm).toBeInvalid()
    await userEvent.click(screen.getByRole('button', { name: '보내기' }))
    expect(onSubmit).not.toHaveBeenCalled()
    expect(confirm).toHaveFocus()

    await userEvent.type(confirm, '2')
    expect(screen.getByRole('status')).toHaveTextContent('비밀번호가 일치합니다.')
    await userEvent.type(password, '3')
    expect(screen.getByRole('status')).toHaveTextContent('비밀번호가 서로 다릅니다.')

    await userEvent.type(confirm, '3')
    await userEvent.click(screen.getByRole('button', { name: '보내기' }))
    expect(onSubmit).toHaveBeenCalledOnce()
  })

  it('확인 칸을 비워 두고 보내면 브라우저가 빈 칸이라고 알린다', async () => {
    const onSubmit = vi.fn()
    render(<Pair onSubmit={onSubmit} />)
    const confirm = screen.getByLabelText<HTMLInputElement>('비밀번호 확인')
    // 막으면(preventDefault) 브라우저의 "이 입력란을 작성하세요"가 나오지 않는다
    let invalid: Event | undefined
    confirm.addEventListener('invalid', (e) => (invalid = e))

    await userEvent.type(screen.getByLabelText('비밀번호'), 'secret12')
    await userEvent.click(screen.getByRole('button', { name: '보내기' }))

    expect(onSubmit).not.toHaveBeenCalled()
    expect(confirm.validity.valueMissing).toBe(true)
    expect(confirm.validity.customError).toBe(false)
    expect(invalid?.defaultPrevented).toBe(false)
  })
})

describe('이메일 칸 (#328)', () => {
  function Email({ onSubmit = () => {} }: { onSubmit?: () => void }) {
    const [value, setValue] = useState('')
    return (
      <form
        onSubmit={(e) => {
          e.preventDefault()
          onSubmit()
        }}
      >
        <EmailField label="이메일" value={value} onChange={setValue} />
      </form>
    )
  }
  const addresses = () => screen.queryAllByRole('option').map((option) => option.textContent)

  it('"@"를 치면 주소가 나오고, 더 치면 맞는 것만 남고, 누르면 채워진다', async () => {
    render(<Email />)
    const input = screen.getByLabelText('이메일')

    await userEvent.type(input, 'me')
    expect(addresses()).toEqual([])
    await userEvent.type(input, '@')
    expect(addresses()).toEqual(['me@gmail.com', 'me@naver.com', 'me@daum.net', 'me@kakao.com', 'me@outlook.com'])
    await userEvent.type(input, 'na')
    expect(addresses()).toEqual(['me@naver.com'])

    await userEvent.click(screen.getByRole('option', { name: 'me@naver.com' }))
    expect(input).toHaveValue('me@naver.com')
    expect(input).toHaveFocus()
    expect(addresses()).toEqual([])
  })

  it('화살표와 엔터로 고르고, 고르는 엔터로는 폼이 보내지지 않는다', async () => {
    const onSubmit = vi.fn()
    render(<Email onSubmit={onSubmit} />)
    const input = screen.getByLabelText('이메일')

    await userEvent.type(input, 'me@{ArrowDown}{ArrowDown}')
    expect(screen.getByRole('option', { name: 'me@naver.com' })).toHaveAttribute('aria-selected', 'true')
    expect(input).toHaveAttribute('aria-activedescendant', screen.getByRole('option', { name: 'me@naver.com' }).id)
    await userEvent.keyboard('{Enter}')
    expect(input).toHaveValue('me@naver.com')
    expect(onSubmit).not.toHaveBeenCalled()
  })

  it('목록에 없는 주소를 계속 쓰거나, Esc를 누르거나, 칸을 떠나면 닫힌다', async () => {
    render(<Email />)
    const input = screen.getByLabelText('이메일')

    await userEvent.type(input, 'me@company.co.kr')
    expect(addresses()).toEqual([])
    expect(input).toHaveValue('me@company.co.kr')

    await userEvent.clear(input)
    await userEvent.type(input, 'me@{Escape}')
    expect(addresses()).toEqual([])
    expect(input).toHaveValue('me@')
    await userEvent.type(input, 'g')
    expect(addresses()).toEqual(['me@gmail.com'])
    await userEvent.tab()
    expect(addresses()).toEqual([])
  })
})
