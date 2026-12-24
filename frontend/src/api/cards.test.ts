import { describe, expect, it } from 'vitest'
import { cards } from '../test/home'
import { bestValue, cardProductsPath, comparedCards } from './cards'

const names = (asked: string[]) => comparedCards(cards, asked).map((c) => c.name)

describe('비교할 카드', () => {
  it('주소에 없으면 처음 값 세 개다', () => {
    expect(names([])).toEqual(['RTX 5070', 'RTX 5060 Ti 16GB', 'RX 9070 XT'])
  })

  it('없는 카드는 처음 값으로 채운다. 이 모델에 없는 용량도 없는 카드다', () => {
    expect(names(['rtx5060-8', 'rtx4090-24', 'rtx5070-16'])).toEqual(['RTX 5060', 'RTX 5070', 'RTX 5060 Ti 16GB'])
  })

  it('같은 카드가 두 번 있으면 뒤의 것을 다른 카드로 바꾼다. 용량이 다르면 다른 카드다', () => {
    expect(names(['rtx5070-12', 'rtx5070-12', 'rtx5070'])).toEqual(['RTX 5070', 'RTX 5060 Ti 16GB', 'RX 9070 XT'])
    expect(names(['rtx5060ti-8', 'rtx5060ti-16'])).toEqual(['RTX 5060 Ti 8GB', 'RTX 5060 Ti 16GB', 'RTX 5070'])
  })

  it('모델만 있으면 그 모델의 첫 용량이고, 네 번째부터는 버린다', () => {
    expect(names(['rx9060xt', 'rx7600', 'rtx5090', 'rtx5080'])).toEqual(['RX 9060 XT 8GB', 'RX 7600', 'RTX 5090'])
  })
})

it('가장 좋은 값은 비교할 값이 모두 같거나 하나뿐이면 없다', () => {
  expect(bestValue([3, 1, 2], 'min')).toBe(1)
  expect(bestValue([16, 16, 12], 'max')).toBe(16)
  expect(bestValue([16, 16, 16], 'max')).toBeNull()
  expect(bestValue([null, 900, 700], 'min')).toBe(700)
  expect(bestValue([null, null, 700], 'min')).toBeNull()
})

it('상품 목록 주소는 용량이 둘인 모델에만 용량을 붙인다', () => {
  const path = (name: string) => cardProductsPath(cards.find((c) => c.name === name)!, cards)
  expect(path('RTX 5070')).toBe('/products/rtx5070')
  expect(path('RTX 5060 Ti 16GB')).toBe('/products/rtx5060ti?memory=16')
})
