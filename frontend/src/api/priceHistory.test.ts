import { describe, expect, it } from 'vitest'
import { priceTicks, soldOutSpans, toTimeline } from './priceHistory'

const at = (day: number) => `2026-12-${String(day).padStart(2, '0')}T09:00:00`
const time = (day: number) => Date.parse(at(day))

describe('가격 이력 그래프 데이터', () => {
  const history = {
    from: at(1),
    to: at(10),
    prices: [{ at: at(1), price: 500 }, { at: at(5), price: 400 }],
    stocks: [{ at: at(1), inStock: true }, { at: at(3), inStock: false }, { at: at(7), inStock: true }, { at: at(9), inStock: false }],
  }

  it('바뀌지 않은 날도 그날의 가격과 재고로 채운다', () => {
    const timeline = toTimeline(history)
    expect(timeline).toHaveLength(10)
    expect(timeline[3]).toEqual({ time: time(4), price: 500, inStock: false })
    expect(timeline[9]).toEqual({ time: time(10), price: 400, inStock: false })
  })

  it('이어진 품절은 한 구간으로 묶는다', () => {
    expect(soldOutSpans(toTimeline(history))).toEqual([
      { from: time(3), to: time(7) },
      { from: time(9), to: time(10) },
    ])
  })

  it('가격 기록이 없으면 비어 있다', () => {
    expect(toTimeline({ ...history, prices: [] })).toEqual([])
  })

  it.each([
    [430000, 480000],
    [779000, 779000],
    [9900, 10000],
  ])('눈금이 %i~%i 를 감싼다', (low, high) => {
    const ticks = priceTicks(low, high)
    expect(ticks[0]).toBeLessThan(low)
    expect(ticks.at(-1)).toBeGreaterThan(high)
    expect(ticks.length).toBeLessThanOrEqual(7)
  })
})
