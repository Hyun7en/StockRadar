import { act, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { useNotify, type NotifyOptions } from './notify'
import NotifyProvider from './NotifyProvider'

beforeEach(() => vi.useFakeTimers())
afterEach(() => vi.useRealTimers())

function show(options?: NotifyOptions) {
  function Button() {
    const notify = useNotify()
    return <button onClick={() => notify('알려 드려요', options)}>누르기</button>
  }
  render(
    <NotifyProvider>
      <Button />
    </NotifyProvider>,
  )
  fireEvent.click(screen.getByRole('button', { name: '누르기' }))
}
const pass = (ms: number) => act(() => vi.advanceTimersByTime(ms))

it('캐릭터가 말하는 안내는 닫기 버튼 없이 4초 뒤 사라진다 (#355)', () => {
  show({ expression: 'awake', detail: '한 줄 더' })
  expect(screen.getByText('한 줄 더')).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: '닫기' })).not.toBeInTheDocument()
  pass(3900)
  expect(screen.getByText('알려 드려요')).toBeInTheDocument()
  pass(200)
  expect(screen.queryByText('알려 드려요')).not.toBeInTheDocument()
})

it('다른 안내는 그대로 8초 동안 보이고 닫을 수 있다', () => {
  show()
  pass(7900)
  expect(screen.getByText('알려 드려요')).toBeInTheDocument()
  fireEvent.click(screen.getByRole('button', { name: '닫기' }))
  expect(screen.queryByText('알려 드려요')).not.toBeInTheDocument()
})
