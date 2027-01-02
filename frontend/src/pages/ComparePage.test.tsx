import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useLocation } from 'react-router'
import { afterEach, expect, it, vi } from 'vitest'
import type { ModelCard } from '../api/cards'
import { cards } from '../test/home'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => vi.unstubAllGlobals())

const routes = (list: ModelCard[] = cards): Routes => ({
  'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }),
  'GET /api/v1/product-models/cards': ok(list),
})

const Address = () => <output>{useLocation().search}</output>
const address = () => screen.getByRole('status').textContent

/** 항목 이름 아래 줄의 세 값 */
async function values(title: string) {
  const heading = await screen.findByText(title)
  const row = heading.closest('tr')!.nextElementSibling as HTMLElement
  return within(row).getAllByRole('cell').map((cell) => cell.textContent)
}
const picked = () => screen.getAllByRole('combobox').map((s) => within(s).getByRole<HTMLOptionElement>('option', { selected: true }).text)

it('처음에는 세 카드의 가격, 사양, AI로 할 수 있는 일을 나란히 보여 준다', async () => {
  renderApp('/compare', routes())

  expect(await values('지금 최저가')).toEqual(['₩910,000', '₩699,000가장 싸요', '₩989,000'])
  expect(await values('재고')).toEqual(['재고 3개', '재고 2개', '재고 3개'])
  expect(await values('그래픽 메모리')).toEqual(['12GB', '16GB가장 커요', '16GB가장 커요'])
  expect(await values('전력 사용')).toEqual(['250W', '180W가장 적어요', '304W'])
  expect(await values('권장 파워')).toEqual(['650W 이상', '600W 이상', '750W 이상'])
  expect(await values('AI로 할 수 있는 일')).toEqual(['긴 글쓰기(빠듯해요), 작은 그림', '긴 글쓰기, 선명한 그림', '긴 글쓰기, 선명한 그림'])
  // 화면 읽기 프로그램에서 열 제목이 카드 이름이다
  expect(screen.getAllByRole('columnheader').slice(0, 3).map((th) => th.querySelector('span > span')?.textContent)).toEqual(picked())
  expect(screen.getByRole('link', { name: 'RTX 5060 Ti 16GB 제품 보기' })).toHaveAttribute('href', '/products/rtx5060ti?memory=16')
})

it('카드를 바꾸면 주소에 남고, 다른 칸에 있는 카드는 고를 수 없다', async () => {
  renderApp('/compare?card=rtx5060', routes(), <Address />)

  const second = await screen.findByRole('combobox', { name: '2번째 카드' })
  expect(picked()).toEqual(['RTX 5060', 'RTX 5070', 'RTX 5060 Ti 16GB'])
  expect(within(second).getByRole('option', { name: 'RTX 5060 (이미 고름)' })).toBeDisabled()
  expect(within(second).getByRole('option', { name: 'RTX 5060 Ti 8GB' })).toBeEnabled()
  // 품절인 카드도 사양을 비교할 수 있다
  expect(within(second).getByRole('option', { name: 'RTX 5090 (품절)' })).toBeEnabled()

  await userEvent.selectOptions(second, 'RX 9070')
  expect(picked()).toEqual(['RTX 5060', 'RX 9070', 'RTX 5060 Ti 16GB'])
  expect(address()).toBe('?card=rtx5060-8&card=rx9070-16&card=rtx5060ti-16')
})

it('품절인 카드는 가격 자리에 모두 품절이라고 쓰고 막대와 가장 싸요에서 뺀다', async () => {
  renderApp('/compare?card=rtx5090&card=rtx5080&card=rtx5070', routes())

  expect(await values('지금 최저가')).toEqual(['모두 품절', '₩1,689,000', '₩910,000가장 싸요'])
  const row = screen.getByText('지금 최저가').closest('tr')!.nextElementSibling!
  const bars = [...row.querySelectorAll('td')].map((td) => td.querySelector<HTMLElement>('[style]')?.style.width)
  expect(bars[0]).toBeUndefined()
  expect(bars[1]).toBe('100%')
  expect(Number.parseFloat(bars[2]!)).toBeCloseTo((910 / 1689) * 100)
})

it('제품이 하나도 없는 카드는 품절이 아니라 제품 없음이다 (#433)', async () => {
  const list = cards.map((c) => (c.slug === 'rtx5090' ? { ...c, productCount: 0 } : c))
  renderApp('/compare?card=rtx5090&card=rtx5080&card=rtx5070', routes(list))

  expect(await values('지금 최저가')).toEqual(['제품 없음', '₩1,689,000', '₩910,000가장 싸요'])
  expect(await values('재고')).toEqual(['제품 없음', '재고 2개', '재고 3개'])
  const second = screen.getByRole('combobox', { name: '2번째 카드' })
  expect(within(second).getByRole('option', { name: 'RX 7600 (품절)' })).toBeEnabled()
  const first = screen.getByRole('combobox', { name: '1번째 카드' })
  expect(within(first).getByRole('option', { name: 'RTX 5090 (제품 없음)' })).toBeEnabled()
})

it('셋이 모두 같으면 가장 커요를 붙이지 않는다', async () => {
  renderApp('/compare?card=rtx5080&card=rtx5070ti&card=rx9070', routes())

  expect(await values('그래픽 메모리')).toEqual(['16GB', '16GB', '16GB'])
})

it('서버가 응답하지 않으면 안내와 다시 시도 버튼을 보여 준다', async () => {
  renderApp('/compare', { ...routes(), 'GET /api/v1/product-models/cards': fail(503, 'ERR-033', '잠시 후 다시 시도해 주세요.') })

  expect(await screen.findByRole('alert')).toHaveTextContent('서버에 연결하지 못했어요')
  expect(screen.getByRole('button', { name: '다시 시도' })).toBeInTheDocument()
})
