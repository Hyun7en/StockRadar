import { expect, it } from 'vitest'
import { AI_USES, aiAbility, recommend, type AiLevel, type Recommendation } from './ai'
import type { ModelCard } from './api/cards'
import { cards } from './test/home'

const [easy, smart, smartest] = AI_USES[0].levels
const [small, sharp, original] = AI_USES[1].levels

/** 화면에 나오는 순서대로 이름만 */
const names = ({ first, others, rest }: Recommendation) => ({
  first: first && [first.card.name, first.reason],
  others: others.map((o) => [o.title, o.card.name]),
  rest: rest.map((c) => c.name),
})
/** 이름을 고른 카드만 값을 바꾼다 */
const changed = (over: Record<string, Partial<ModelCard>>) => cards.map((c) => ({ ...c, ...over[c.name] }))
const soldOut = { inStockCount: 0, lowestPrice: null }

const over8 = ['RX 9060 XT 8GB', 'RTX 5060', 'RTX 5060 Ti 8GB', 'RTX 5060 Ti 16GB', 'RX 9070', 'RTX 5070', 'RX 9070 XT', 'RTX 5070 Ti', 'RTX 5080', 'RTX 5090', 'RX 7600']
const allCanDo = '이 작업을 할 수 있는 카드 중에 가장 쌉니다'

it.each<[string, AiLevel, ReturnType<typeof names>]>([
  ['짧은 질문', easy, { first: ['RTX 3050 8GB', allCanDo], others: [['다음으로 싼 카드', 'RTX 5050'], ['메모리를 더 넉넉하게', 'RX 9060 XT 16GB']], rest: over8 }],
  ['작은 그림', small, { first: ['RTX 3050 8GB', allCanDo], others: [['다음으로 싼 카드', 'RTX 5050'], ['메모리를 더 넉넉하게', 'RX 9060 XT 16GB']], rest: over8 }],
  // 빠듯한 RTX 5070은 더 싸도 넉넉한 카드 뒤, 품절인 RTX 5090은 맨 뒤
  ['긴 글쓰기', smart, { first: ['RX 9060 XT 16GB', '넉넉한 카드 중에 가장 쌉니다'], others: [['지포스로 고르면', 'RTX 5060 Ti 16GB']], rest: ['RX 9070', 'RX 9070 XT', 'RTX 5070 Ti', 'RTX 5080', 'RTX 5070', 'RTX 5090'] }],
  ['선명한 그림', sharp, { first: ['RX 9060 XT 16GB', allCanDo], others: [['지포스로 고르면', 'RTX 5060 Ti 16GB']], rest: ['RX 9070', 'RX 9070 XT', 'RTX 5070 Ti', 'RTX 5080', 'RTX 5090'] }],
  // 살 수 있는 카드가 없으면 먼저 볼 카드도 없다
  ['어려운 코드', smartest, { first: null, others: [], rest: ['RTX 5090'] }],
  ['원본 화질 그림', original, { first: null, others: [], rest: ['RTX 5090'] }],
])('%s에 먼저 볼 카드와 나머지', (_, level, expected) => {
  expect(names(recommend(cards, level, false))).toEqual(expected)
})

it('재고 있는 것만 고르면 품절인 카드를 뺀다', () => {
  expect(names(recommend(cards, smart, true)).rest).toEqual(['RX 9070', 'RX 9070 XT', 'RTX 5070 Ti', 'RTX 5080', 'RTX 5070'])
  expect(recommend(cards, smartest, true)).toEqual({ first: null, others: [], rest: [] })
})

it('넉넉한 카드가 하나뿐이면 그렇게 말하고, 다른 것이 품절이면 지금 살 수 있는 것 중에서라고 말한다', () => {
  const with5090 = changed({ 'RTX 5090': { inStockCount: 1, lowestPrice: 3_326_000 } })
  expect(names(recommend(with5090, smartest, false))).toEqual({ first: ['RTX 5090', '이 작업에 넉넉한 카드는 이것뿐입니다'], others: [], rest: [] })

  const sold = Object.fromEntries(['RX 9060 XT 16GB', 'RTX 5060 Ti 16GB', 'RX 9070', 'RX 9070 XT', 'RTX 5070 Ti'].map((name) => [name, soldOut]))
  expect(names(recommend(changed(sold), smart, true))).toEqual({
    first: ['RTX 5080', '지금 살 수 있는 넉넉한 카드는 이것뿐입니다'],
    others: [],
    rest: ['RTX 5070'],
  })
})

it('넉넉한 카드를 살 수 없으면 빠듯한 카드를 보이고, 메모리가 빠듯하다고 말한다', () => {
  const only5070 = cards.map((c) => (c.name === 'RTX 5070' ? c : { ...c, ...soldOut }))
  expect(names(recommend(only5070, smart, true))).toEqual({
    first: ['RTX 5070', '지금 살 수 있는 카드 중에 가장 쌉니다. 메모리는 빠듯합니다'],
    others: [],
    rest: [],
  })
})

it('옆에 둔 카드는 메모리가 더 커도 두 번 나오지 않는다', () => {
  // 다음으로 싼 카드가 메모리도 더 크다. 더 넉넉한 칸에는 그다음 카드가 온다
  const cheap = changed({ 'RTX 5060 Ti 16GB': { lowestPrice: 240_000 } })
  const result = names(recommend(cheap, easy, true))
  expect(result.others).toEqual([['다음으로 싼 카드', 'RTX 5060 Ti 16GB'], ['메모리를 더 넉넉하게', 'RX 9060 XT 16GB']])
  const all = [result.first![0], ...result.others.map(([, name]) => name), ...result.rest]
  expect(new Set(all).size).toBe(all.length)
})

it('가격을 모르는 카드는 가장 싸다고 하지 않고 나머지에만 넣는다', () => {
  const result = names(recommend(changed({ 'RX 9060 XT 16GB': { lowestPrice: null } }), smart, true))
  expect(result.first).toEqual(['RTX 5060 Ti 16GB', '넉넉한 카드 중에 가장 쌉니다'])
  expect(result.rest).toContain('RX 9060 XT 16GB')
})

it('쓰는 양은 필요한 메모리보다 크지 않다', () => {
  for (const level of AI_USES.flatMap((use) => use.levels)) expect(level.used).toBeLessThanOrEqual(level.min)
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
