import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { homeRoutes, model } from '../test/home'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => vi.unstubAllGlobals())

const guest = ok({ memberId: null, role: 'GUEST' })
const DOWN = '서버에 연결하지 못했어요'

/** down인 동안 모든 요청이 502로 끝난다 */
const switchable = (routes: Routes) => {
  const state = { down: true }
  const wrapped = Object.fromEntries(
    Object.entries(routes).map(([key, route]) => [
      key,
      (init?: RequestInit) => (state.down ? { status: 502 } : typeof route === 'function' ? route(init) : route),
    ]),
  )
  return { state, routes: wrapped }
}

describe('서버에 연결하지 못했을 때 (#326)', () => {
  it('홈은 칸마다 되풀이하지 않고 한 번만 알리고, 서버가 돌아온 뒤 다시 시도하면 내용이 나온다', async () => {
    const { state, routes } = switchable({ ...homeRoutes, 'GET /api/v1/product-models': ok([model('rtx5070', 'RTX 5070')]) })
    renderApp('/', routes)

    expect(await screen.findByRole('heading', { name: DOWN })).toBeInTheDocument()
    expect(screen.getAllByRole('alert')).toHaveLength(1)
    expect(screen.queryByText(/요청 실패/)).not.toBeInTheDocument()

    state.down = false
    await userEvent.click(screen.getByRole('button', { name: '다시 시도' }))
    expect(await screen.findByRole('link', { name: /^RTX 5070/ })).toBeInTheDocument()
    // 메뉴의 로그인 상태도 함께 돌아온다
    expect(await screen.findByRole('link', { name: '로그인' })).toBeInTheDocument()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('홈에서 한 칸만 받지 못하면 그 칸에서만 다시 시도한다', async () => {
    let down = true
    renderApp('/', { ...homeRoutes, 'GET /api/v1/product-models': () => (down ? { status: 504 } : ok([model('rtx5070', 'RTX 5070')])) })

    expect(await screen.findByText('서버에 연결하지 못했습니다.')).toBeInTheDocument()
    expect(screen.queryByRole('heading', { name: DOWN })).not.toBeInTheDocument()
    expect(await screen.findByText('최근 14일 동안 다시 들어온 제품이 없습니다.')).toBeInTheDocument()

    down = false
    await userEvent.click(screen.getByRole('button', { name: '다시 시도' }))
    expect(await screen.findByRole('link', { name: /^RTX 5070/ })).toBeInTheDocument()
  })

  it.each([
    ['/products/rtx5070', 'RTX 5070', { 'GET /api/v1/product-models': ok([model('rtx5070', 'RTX 5070')]), 'GET /api/v1/products?model=rtx5070': ok([]) }],
    ['/boards', '아직 글이 없어요', {}],
  ] as [string, string, Routes][])('%s도 같은 안내를 한 번 보이고 다시 시도한다', async (path, content, extra) => {
    const { state, routes } = switchable({ ...homeRoutes, 'GET /api/v1/auth/me': guest, ...extra })
    renderApp(path, routes)

    expect(await screen.findByRole('heading', { name: DOWN })).toBeInTheDocument()
    expect(screen.getAllByRole('alert')).toHaveLength(1)

    state.down = false
    await userEvent.click(screen.getByRole('button', { name: '다시 시도' }))
    await waitFor(() => expect(screen.getAllByText(content)[0]).toBeInTheDocument())
    expect(screen.queryByRole('heading', { name: DOWN })).not.toBeInTheDocument()
  })

  it('글 상세도 큰 제목으로 알린다 (#356)', async () => {
    renderApp('/boards/1', { 'GET /api/v1/auth/me': guest, 'GET /api/v1/boards/1': { status: 502 } })

    expect(await screen.findByRole('heading', { level: 1, name: DOWN })).toBeInTheDocument()
  })

  it.each([
    [429, '요청이 너무 많습니다. 잠시 후 다시 시도해 주세요.'],
    [404, '게시글을 찾을 수 없습니다.'],
  ])('%i는 서버가 준 이유를 그대로 보여 준다', async (status, message) => {
    renderApp('/boards/1', { 'GET /api/v1/auth/me': guest, 'GET /api/v1/boards/1': fail(status, 'ERR-000', message) })

    expect(await screen.findByRole('alert')).toHaveTextContent(message)
    expect(screen.queryByRole('heading', { name: DOWN })).not.toBeInTheDocument()
  })
})
