import { expect, it } from 'vitest'
import { AI_USES, aiAbility, isRoomy, recommend } from './ai'
import { cards } from './test/home'

const over16 = ['RX 9060 XT 16GB', 'RTX 5060 Ti 16GB', 'RX 9070', 'RX 9070 XT', 'RTX 5070 Ti', 'RTX 5080']
const over8 = ['RTX 3050 8GB', 'RTX 5050', 'RX 9060 XT 8GB', 'RTX 5060', 'RX 9060 XT 16GB', 'RTX 5060 Ti 8GB', 'RTX 5060 Ti 16GB',
  'RX 9070', 'RTX 5070', 'RX 9070 XT', 'RTX 5070 Ti', 'RTX 5080']

// 넉넉한 것 먼저, 그 안에서 재고 있는 것 먼저, 싼 순서. 품절인 카드는 목록의 순서(5090이 먼저)로 나온다
it.each([
  ['chat', 0, [...over8, 'RTX 5090', 'RX 7600'], []],
  ['chat', 1, [...over16, 'RTX 5090'], ['RTX 5070']],
  ['chat', 2, ['RTX 5090'], []],
  ['image', 0, [...over8, 'RTX 5090', 'RX 7600'], []],
  ['image', 1, [...over16, 'RTX 5090'], []],
  ['image', 2, ['RTX 5090'], []],
])('%s %i: 넉넉한 카드와 빠듯한 카드', (use, index, roomy, tight) => {
  const level = AI_USES.find((u) => u.id === use)!.levels[index]
  const result = recommend(cards, level, false)
  expect(result.filter((c) => isRoomy(c, level)).map((c) => c.name)).toEqual(roomy)
  expect(result.map((c) => c.name)).toEqual([...roomy, ...tight])
  // 넉넉하다고 한 카드가 쓰는 양보다 작으면 안 된다
  expect(level.used).toBeLessThanOrEqual(level.min)
})

it('재고 있는 것만 고르면 품절인 카드를 뺀다', () => {
  expect(recommend(cards, AI_USES[0].levels[1], true).map((c) => c.name)).toEqual([...over16, 'RTX 5070'])
  expect(recommend(cards, AI_USES[0].levels[2], true)).toEqual([])
})

it.each([
  ['RTX 5090', '어려운 코드, 원본 화질 그림'],
  ['RTX 5080', '긴 글쓰기, 선명한 그림'],
  ['RTX 5070', '긴 글쓰기(빠듯해요), 작은 그림'],
  ['RTX 5060', '짧은 질문, 작은 그림'],
  ['RTX 3050 6GB', '메모리가 모자라요'],
])('%s로 할 수 있는 일은 추천 기준에서 나온다: %s', (name, text) => {
  expect(aiAbility(cards.find((c) => c.name === name)!)).toBe(text)
})
