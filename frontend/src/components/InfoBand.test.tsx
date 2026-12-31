import { cleanup, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, expect, it, vi } from 'vitest'
import { boardPage, homeRoutes, item, product } from '../test/home'
import { ok, renderApp, type Routes } from '../test/renderApp'

beforeEach(() => localStorage.clear())
afterEach(() => {
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

const AI = 'AI용 그래픽카드 고르기'
const RESTOCK = '재입고 제보하기'
const TRIAL = '체험 상품 보기'
const trial = item(product(9, 'RTX 5060 체험', { productUrl: 'https://demo/about?item=rtx5060-fast' }))
const post = { boardId: 1, boardTitle: '글 1', content: '본문', category: 'FREE', model: null, viewCount: 0, commentCount: 0, likeCount: 0, liked: false, createdAt: '2026-12-02T10:15:30', updatedAt: null, nickname: '작성자', mine: false, guest: false }
const routes: Routes = {
  ...homeRoutes,
  'GET /api/v1/products?model=rtx5060': ok([item(product(1, 'RTX 5060')), trial]),
  'GET /api/v1/boards?page=0': ok(boardPage([post])),
  'GET /api/v1/boards/models': ok([]),
  'GET /api/v1/boards?page=0&category=RESTOCK': ok(boardPage([])),
}
/** 화면을 새로 열어 나온 배너의 링크. 다음에 열 때는 다음 차례다 */
const band = async (path: string, name: string, extra: Routes = {}) => {
  cleanup()
  renderApp(path, { ...routes, ...extra })
  const link = await screen.findByRole('link', { name })
  expect([AI, RESTOCK, TRIAL].filter((other) => screen.queryByRole('link', { name: other }))).toEqual([name])
  return link
}

it('공개 사이트에서는 홈과 커뮤니티를 열 때마다 셋이 차례로 나온다', async () => {
  vi.stubEnv('PROD', true)
  expect(await band('/', AI)).toHaveAttribute('href', '/ai')
  expect(await band('/boards', RESTOCK)).toHaveAttribute('href', '/boards/new?category=RESTOCK')
  await band('/', TRIAL)
  await waitFor(() => expect(screen.getByRole('link', { name: TRIAL })).toHaveAttribute('href', '/product-stores/9'))
  await band('/boards', AI)
})

it('체험 상품을 못 찾으면 첫 번째 배너가 나온다', async () => {
  vi.stubEnv('PROD', true)
  localStorage.setItem('info-band', '2')
  await band('/', AI, { 'GET /api/v1/products?model=rtx5060': ok([]) })
})

it('개발 화면에는 체험 상품 배너가 없다', async () => {
  await band('/', AI)
  await band('/', RESTOCK)
  await band('/', AI)
})

it('브라우저에 저장할 수 없어도 나온다', async () => {
  const blocked = () => {
    throw new DOMException('막힘', 'SecurityError')
  }
  vi.stubGlobal('localStorage', { getItem: blocked, setItem: blocked, clear: () => {} })
  await band('/', AI)
  await band('/', AI)
})

it('커뮤니티에서는 글 목록 아래에 있고, 화면이 다시 그려져도 바뀌지 않는다', async () => {
  const link = await band('/boards', AI)
  expect(screen.getByRole('list', { name: '글' }).compareDocumentPosition(link)).toBe(Node.DOCUMENT_POSITION_FOLLOWING)
  await userEvent.type(screen.getByRole('searchbox', { name: '제목 검색' }), ' ')
  expect(screen.getByRole('link', { name: AI })).toBeInTheDocument()
  expect(screen.queryByRole('link', { name: RESTOCK })).not.toBeInTheDocument()
})
