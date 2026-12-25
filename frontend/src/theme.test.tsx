import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import html from '../index.html?raw'
import { ok, renderApp } from './test/renderApp'

const theme = () => document.documentElement.dataset.theme
const themeColor = () => document.querySelector('meta[name="theme-color"]')?.getAttribute('content')
const icon = () => document.querySelector('link[rel="icon"]')?.getAttribute('href')

/** 새로고침: 기억한 값만 남기고, 화면을 그리기 전에 도는 index.html의 스크립트를 그대로 실행한다 */
function reload() {
  delete document.documentElement.dataset.theme
  document.head.innerHTML = html.match(/<link rel="icon"[^>]*>/)![0] + html.match(/<meta name="theme-color"[^>]*>/)![0]
  new Function(html.match(/<script>([\s\S]*?)<\/script>/)![1])()
}
const open = () => renderApp('/', { 'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }) })

beforeEach(() => {
  localStorage.clear()
  reload()
})
afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

describe('밝은 화면·어두운 화면 (#245)', () => {
  it('처음에는 밝고, 버튼을 누르면 어두워졌다가 다시 밝아진다', async () => {
    open()
    expect(theme()).toBeUndefined()
    expect(icon()).toBe('/logo.svg')

    await userEvent.click(screen.getByRole('button', { name: '어두운 화면으로' }))
    expect(theme()).toBe('dark')
    expect(themeColor()).toBe('#0e1320')
    expect(icon()).toBe('/logo-dark.svg')

    await userEvent.click(screen.getByRole('button', { name: '밝은 화면으로' }))
    expect(theme()).toBe('light')
    expect(themeColor()).toBe('#ffffff')
    expect(icon()).toBe('/logo.svg')
    expect(screen.getByRole('button', { name: '어두운 화면으로' })).toBeInTheDocument()
  })

  it('고른 화면은 새로고침해도 앱을 그리기 전부터 유지된다', async () => {
    open()
    await userEvent.click(screen.getByRole('button', { name: '어두운 화면으로' }))
    reload()
    expect(theme()).toBe('dark')
    expect(themeColor()).toBe('#0e1320')
    expect(icon()).toBe('/logo-dark.svg')
  })

  it('어두운 화면으로 열리면 버튼은 밝은 화면으로 바꾸는 버튼이다', () => {
    localStorage.setItem('theme', 'dark')
    reload()
    open()
    expect(screen.getByRole('button', { name: '밝은 화면으로' })).toBeInTheDocument()
  })

  it('저장소를 못 쓰는 브라우저에서도 화면이 뜨고 그 화면에서는 바뀐다', async () => {
    vi.stubGlobal('localStorage', {
      getItem: () => { throw new DOMException('막힘', 'SecurityError') },
      setItem: () => { throw new DOMException('막힘', 'SecurityError') },
    })
    reload()
    expect(theme()).toBeUndefined()
    open()
    await userEvent.click(screen.getByRole('button', { name: '어두운 화면으로' }))
    expect(theme()).toBe('dark')
  })
})
