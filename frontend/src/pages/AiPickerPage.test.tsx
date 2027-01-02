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
/** "이 카드로도 돌아갑니다"의 줄 */
const rows = async (name = '이 카드로도 돌아갑니다') => within(await screen.findByRole('list', { name })).getAllByRole('listitem')

it('처음에는 글쓰기를 똑똑하게 하는 카드 하나를 까닭과 함께 먼저 보여 준다', async () => {
  renderApp('/ai', routes)

  const list = await rows()
  expect(screen.getByRole('heading', { name: '이 카드를 먼저 보세요' })).toBeInTheDocument()
  const first = screen.getByRole('heading', { name: 'RX 9060 XT 16GB' }).parentElement!
  expect(first).toHaveTextContent('넉넉한 카드 중에 가장 쌉니다RX 9060 XT 16GB₩549,000재고 3개이 작업에 약 11GB를 씁니다. 5GB가 남습니다.')
  expect(first).toHaveTextContent('라데온은 프로그램에 따라 설정이 더 필요할 수 있습니다.')
  expect(within(first).getByRole('link', { name: 'RX 9060 XT 16GB 제품 보기' })).toHaveAttribute('href', '/products/rx9060xt?memory=16')

  expect(screen.getByRole('link', { name: /^지포스로 고르면/ })).toHaveTextContent('RTX 5060 Ti 16GB₩699,000재고 2개5GB 남음')
  // 메모리가 더 큰 RTX 5090은 품절이라 그 칸을 그리지 않는다
  expect(screen.queryByText('메모리를 더 넉넉하게')).not.toBeInTheDocument()

  expect(list[0]).toHaveTextContent('RX 907016GB 중 5GB 남음₩869,000재고 2개')
  expect(list[4]).toHaveTextContent('RTX 507012GB 중 1GB 남음, 빠듯함₩910,000')
  // 품절이면 가격 대신 품절
  expect(list[5]).toHaveTextContent('RTX 509032GB 중 21GB 남음품절제품 보기')
  expect(screen.getByText(/대략의 값이고 프로그램과 설정에 따라 다릅니다/)).toBeInTheDocument()
})

it('고른 용도, 수준, 재고 조건은 주소에 남고, 맞는 카드가 모두 품절이면 알려 준다', async () => {
  renderApp('/ai', routes, <Address />)
  await rows()

  await userEvent.click(screen.getByRole('button', { name: '그림 만들기' }))
  expect(screen.getByText('이 작업을 할 수 있는 카드 중에 가장 쌉니다')).toBeInTheDocument()
  await userEvent.click(screen.getByRole('button', { name: /원본 그대로/ }))
  // 품절인 카드는 알림을 받으러 갈 수 있게 남긴다
  expect(await rows('맞는 카드')).toHaveLength(1)
  expect(screen.getByText(/제품 보기에서 재입고 알림을 받을 수 있습니다/)).toBeInTheDocument()
  expect(screen.queryByRole('heading', { name: '이 카드를 먼저 보세요' })).not.toBeInTheDocument()
  await userEvent.click(screen.getByRole('checkbox', { name: '재고 있는 것만' }))

  expect(address()).toBe('?use=image&level=3&stock=1')
  expect(screen.getByText(/맞는 카드가 지금은 모두 품절입니다. "재고 있는 것만"을 끄면/)).toBeInTheDocument()
  expect(screen.queryByRole('list', { name: '맞는 카드' })).not.toBeInTheDocument()
})

it('맞는 카드에 제품이 하나도 없으면 품절이라고 하지 않는다 (#433)', async () => {
  const list = cards.map((c) => (c.slug === 'rtx5090' ? { ...c, productCount: 0 } : c))
  renderApp('/ai?use=image&level=3', { ...routes, 'GET /api/v1/product-models/cards': ok(list) })

  expect((await rows('맞는 카드'))[0]).toHaveTextContent('제품 없음')
  expect(screen.getByText('맞는 카드는 판매 중인 제품이 없습니다.')).toBeInTheDocument()
  // 재고 있는 것만 보아 목록이 비어도 같다
  await userEvent.click(screen.getByRole('checkbox', { name: '재고 있는 것만' }))
  expect(screen.queryByRole('list', { name: '맞는 카드' })).not.toBeInTheDocument()
  expect(screen.getByText('맞는 카드는 판매 중인 제품이 없습니다.')).toBeInTheDocument()
  expect(screen.queryByText(/품절/)).not.toBeInTheDocument()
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
  expect(screen.getByRole('button', { name: '채팅, 글쓰기, 코딩' })).toHaveAttribute('aria-pressed', 'true')
  expect(screen.getByRole('button', { name: /14B/ })).toHaveAttribute('aria-pressed', 'true')
})
