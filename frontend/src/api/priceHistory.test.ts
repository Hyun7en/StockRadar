import { describe, expect, it } from 'vitest'
import { priceTicks, recordTime, soldOutSpans, stockRecords, stockSummary, toTimeline } from './priceHistory'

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

describe('재고 기록', () => {
  const prices = [{ at: at(1), price: 500 }, { at: at(5), price: 400 }]

  it('바뀐 것만 최신부터, 다시 들어온 때의 가격과 함께 준다. 맨 앞의 값은 기간의 시작이거나 처음 수집된 것이라 뺀다', () => {
    const stocks = [{ at: at(1), inStock: true }, { at: at(3), inStock: false }, { at: at(5), inStock: true }, { at: at(6), inStock: true }]
    expect(stockRecords({ from: at(1), to: at(10), prices, stocks })).toEqual([
      { at: at(5), inStock: true, price: 400 },
      { at: at(3), inStock: false, price: 500 },
    ])
  })

  it('그때까지 가격을 몰랐으면 가격은 비어 있다', () => {
    const stocks = [{ at: at(1), inStock: false }, { at: at(3), inStock: true }]
    expect(stockRecords({ from: at(1), to: at(10), prices: [{ at: at(5), price: 400 }], stocks })).toEqual([{ at: at(3), inStock: true, price: null }])
  })

  it('시각은 오늘, 어제, 날짜로 보여 준다', () => {
    const now = new Date(2027, 0, 1, 10, 0)
    expect(recordTime('2027-01-01T09:20:13', now)).toBe('오늘 09:20')
    expect(recordTime('2026-12-31T14:05:00', now)).toBe('어제 14:05')
    expect(recordTime('2026-12-20T23:40:00', now)).toBe('12-20 23:40')
  })
})

describe('stockSummary (#356)', () => {
  /** 12월 1일~31일의 기록. 값은 [시각, 재고 있음] */
  const summary = (...changes: [string, boolean][]) =>
    stockSummary({ from: at(1), to: at(31), prices: [], stocks: changes.map(([time, inStock]) => ({ at: time, inStock })) }, 30)

  it.each<[string, string | null, [string, boolean][]]>([
    ['여러 번 들어오고 여러 번 품절', '최근 30일 동안 3번 들어왔고, 보통 2일 안에 품절됐습니다.', [
      [at(1), false], [at(2), true], [at(3), false], [at(5), true], [at(7), false], [at(10), true], [at(20), false],
    ]],
    ['들어온 뒤 한 번 품절', '최근 30일 동안 1번 들어왔고, 3일 만에 품절됐습니다.', [[at(1), false], [at(5), true], [at(8), false]]],
    ['두 번 들어와 한 번만 품절되고 지금은 있음', '최근 30일 동안 2번 들어왔고, 한 번은 10일 만에 품절됐습니다.', [
      [at(1), false], [at(5), true], [at(15), false], [at(20), true],
    ]],
    ['처음부터 있던 재고의 품절은 걸린 시간에 넣지 않는다', '최근 30일 동안 2번 들어왔고, 한 번은 3일 만에 품절됐습니다.', [
      [at(1), true], [at(20), false], [at(21), true], [at(24), false], [at(26), true],
    ]],
    ['들어왔고 아직 있음', '최근 30일 동안 1번 들어왔고, 아직 재고가 있습니다.', [[at(1), true], [at(4), false], [at(5), true]]],
    ['품절만 됨', '최근 30일 동안 다시 들어온 적이 없습니다.', [[at(1), true], [at(5), false]]],
    ['내내 재고 있음', '최근 30일 동안 계속 재고가 있었습니다.', [[at(1), true]]],
    ['내내 품절', '최근 30일 동안 들어온 적이 없습니다.', [[at(1), false]]],
    ['기록이 늦게 시작', '기록을 시작한 12일 동안 계속 재고가 있었습니다.', [[at(19), true]]],
    ['기록이 늦게 시작하면 처음 수집된 것은 들어온 것이 아니다', '기록을 시작한 11일 동안 다시 들어온 적이 없습니다.', [['2026-12-20T10:00:00', true], [at(22), false]]],
    ['체험 제품처럼 몇 분 만에', '최근 30일 동안 2번 들어왔고, 보통 5분 안에 품절됐습니다.', [
      [at(1), false], ['2026-12-02T09:00:00', true], ['2026-12-02T09:05:00', false], ['2026-12-02T09:10:00', true], ['2026-12-02T09:14:20', false],
    ]],
    ['하루가 안 됨', '최근 30일 동안 1번 들어왔고, 6시간 만에 품절됐습니다.', [[at(1), false], ['2026-12-02T09:00:00', true], ['2026-12-02T14:20:00', false]]],
    ['기록 없음', null, []],
  ])('%s', (_, text, changes) => {
    expect(summary(...changes)).toBe(text)
  })
})
