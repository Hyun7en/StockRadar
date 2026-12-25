import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useLocation } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'
import { cards } from '../test/home'
import { ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => vi.unstubAllGlobals())

const routes: Routes = {
  'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }),
  'GET /api/v1/product-models/cards': ok(cards),
}

const Address = () => <output>{useLocation().search}</output>
const address = () => screen.getByRole('status').textContent
const rows = async () => within(await screen.findByRole('list', { name: '맞는 카드' })).getAllByRole('listitem')

it('처음에는 글쓰기를 똑똑하게 하는 카드를 넉넉한 것부터 보여 준다', async () => {
  renderApp('/ai', routes)

  const list = await rows()
  expect(screen.getByRole('heading', { name: '메모리 12GB부터, 16GB면 넉넉합니다' })).toBeInTheDocument()
  expect(list[0]).toHaveTextContent('RX 9060 XT 16GB넉넉해요메모리 16GB 중 약 11GB 사용₩549,000재고 3개')
  expect(within(list[0]).getByRole('link', { name: 'RX 9060 XT 16GB 상품 보기' })).toHaveAttribute('href', '/products/rx9060xt?memory=16')
  // 품절이면 가격 대신 품절
  expect(list[6]).toHaveTextContent('RTX 5090넉넉해요메모리 32GB 중 약 11GB 사용품절')
  expect(list[6]).not.toHaveTextContent('₩')
  expect(list[7]).toHaveTextContent('RTX 5070돌아가지만 빠듯해요')
  expect(screen.getByText(/대략의 값이고 프로그램과 설정에 따라 다릅니다/)).toBeInTheDocument()
})

it('고른 용도, 수준, 재고 조건은 주소에 남고, 맞는 카드가 모두 품절이면 알려 준다', async () => {
  renderApp('/ai', routes, <Address />)
  await rows()

  await userEvent.click(screen.getByRole('button', { name: '그림 만들기' }))
  expect(screen.getByRole('heading', { name: '메모리 16GB 이상이면 됩니다' })).toBeInTheDocument()
  await userEvent.click(screen.getByRole('button', { name: /원본 그대로/ }))
  await userEvent.click(screen.getByRole('checkbox', { name: '재고 있는 것만' }))

  expect(address()).toBe('?use=image&level=3&stock=1')
  expect(screen.getByText(/맞는 카드가 지금은 모두 품절입니다/)).toBeInTheDocument()
})

it('주소로 바로 열면 고른 것이 그대로다', async () => {
  renderApp('/ai?use=image&level=1&stock=1', routes)
  await rows()
  expect(screen.getByRole('button', { name: '그림 만들기' })).toHaveAttribute('aria-pressed', 'true')
  expect(screen.getByRole('button', { name: /SDXL/ })).toHaveAttribute('aria-pressed', 'true')
  expect(screen.getByRole('checkbox', { name: '재고 있는 것만' })).toBeChecked()
})

it('없는 용도와 수준이 주소에 있으면 처음 값이다', async () => {
  renderApp('/ai?use=video&level=9', routes)
  await rows()
  expect(screen.getByRole('button', { name: '채팅·글쓰기·코딩' })).toHaveAttribute('aria-pressed', 'true')
  expect(screen.getByRole('button', { name: /14B/ })).toHaveAttribute('aria-pressed', 'true')
})
