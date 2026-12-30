import { act, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'
import TopButton from './TopButton'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

const scrollToY = (y: number) =>
  act(() => {
    vi.stubGlobal('scrollY', y)
    window.dispatchEvent(new Event('scroll'))
  })

it('한 화면 넘게 내렸을 때만 나온다 (#326)', () => {
  render(<TopButton />)
  expect(screen.queryByRole('button')).not.toBeInTheDocument()
  scrollToY(window.innerHeight)
  expect(screen.queryByRole('button')).not.toBeInTheDocument()
  scrollToY(window.innerHeight + 1)
  expect(screen.getByRole('button', { name: '맨 위로' })).toBeInTheDocument()
  scrollToY(0)
  expect(screen.queryByRole('button')).not.toBeInTheDocument()
})

it.each([
  [false, 'smooth'],
  [true, 'auto'],
])('움직임 줄이기가 %s이면 %s로 이동한다', async (reduced, behavior) => {
  vi.stubGlobal('matchMedia', () => ({ matches: reduced }))
  const scrollTo = vi.spyOn(window, 'scrollTo').mockImplementation(() => {})
  render(<TopButton />)
  scrollToY(window.innerHeight + 1)

  await userEvent.click(screen.getByRole('button', { name: '맨 위로' }))
  expect(scrollTo).toHaveBeenCalledExactlyOnceWith({ top: 0, behavior })
})
