import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, expect, it, vi } from 'vitest'
import { ok, renderApp } from '../test/renderApp'

vi.mock('../pages/AboutPage', () => ({
  default: () => {
    throw new Error('그리는 중 오류')
  },
}))

afterEach(() => {
  vi.unstubAllGlobals()
  vi.restoreAllMocks()
})

it('화면이 오류로 죽어도 메뉴와 안내가 남고, 다른 메뉴로 가면 정상으로 돌아온다 (#140)', async () => {
  vi.spyOn(console, 'error').mockImplementation(() => {}) // React가 잡은 오류를 콘솔에 남긴다
  renderApp('/about', {
    'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }),
    'GET /api/v1/restocks': ok({ restocks: [], available: [] }),
    'GET /api/v1/product-models': ok([]),
    'GET /api/v1/boards?page=0': ok({ content: [], number: 0, totalPages: 0, totalElements: 0 }),
  })

  expect(await screen.findByRole('heading', { name: '화면을 표시하지 못했습니다' })).toBeInTheDocument()
  expect(screen.getByRole('button', { name: '새로고침' })).toBeInTheDocument()

  await userEvent.click(screen.getByRole('link', { name: '홈' }))
  expect(await screen.findByRole('heading', { name: '품절된 그래픽카드가 다시 들어오면 알려 드립니다' })).toBeInTheDocument()
  expect(screen.queryByRole('alert')).not.toBeInTheDocument()
})
