import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { api, type Schemas } from './client'

export type ProductHistory = Schemas['ProductHistoryDto']

export const PERIODS = [
  { days: 30, label: '1개월' },
  { days: 90, label: '3개월' },
  { days: 180, label: '6개월' },
  { days: 365, label: '1년' },
]

export function useProductHistory(productStoreId: number, days: number) {
  return useQuery({
    queryKey: ['product-history', productStoreId, days],
    queryFn: () => api<ProductHistory>(`/api/v1/product-stores/${productStoreId}/history?days=${days}`),
    placeholderData: keepPreviousData, // 기간을 바꿀 때 그래프가 사라졌다 나타나지 않게
  })
}

export type TimelinePoint = { time: number; price: number; inStock: boolean }
export type Span = { from: number; to: number }

const DAY = 24 * 60 * 60 * 1000

/**
 * 바뀐 시점만 있는 이력을 그래프용으로 편다. 하루에 한 점씩 채워, 가격이 그대로인 날에도 툴팁이 그날 값을 보여 준다.
 * 가격 기록이 없으면 빈 배열.
 */
export function toTimeline(history: ProductHistory): TimelinePoint[] {
  const prices = history.prices.map((p) => ({ time: Date.parse(p.at), price: p.price }))
  const stocks = history.stocks.map((s) => ({ time: Date.parse(s.at), inStock: s.inStock }))
  if (prices.length === 0) {
    return []
  }
  const start = prices[0].time
  const end = Date.parse(history.to)
  const times = new Set([...prices.map((p) => p.time), ...stocks.map((s) => s.time).filter((t) => t > start), end])
  for (let t = start + DAY; t < end; t += DAY) {
    times.add(t)
  }
  return [...times]
    .sort((a, b) => a - b)
    .map((time) => ({
      time,
      price: prices.findLast((p) => p.time <= time)!.price,
      inStock: stocks.findLast((s) => s.time <= time)?.inStock ?? true,
    }))
}

/** 품절이었던 구간 */
export function soldOutSpans(timeline: TimelinePoint[]): Span[] {
  const spans: Span[] = []
  timeline.forEach((point, i) => {
    const next = timeline[i + 1]
    if (point.inStock || !next) {
      return
    }
    const last = spans.at(-1)
    if (last?.to === point.time) {
      last.to = next.time
    } else {
      spans.push({ from: point.time, to: next.time })
    }
  })
  return spans
}

/** 가격 축 눈금. 1·2·5 단위로 끊고 선이 위아래에 붙지 않게 여유를 둔다 */
export function priceTicks(low: number, high: number): number[] {
  if (low === high) {
    // 변동이 없으면 선이 가운데 오게
    low *= 0.98
    high *= 1.02
  }
  const range = Math.max(high - low, high * 0.04)
  const raw = range / 3
  const unit = 10 ** Math.floor(Math.log10(raw))
  const step = unit * ([1, 2, 5].find((n) => n * unit >= raw) ?? 10)
  const ticks: number[] = []
  for (let t = Math.max(0, Math.ceil(low / step) - 1) * step; t <= high + step; t += step) {
    ticks.push(t)
  }
  return ticks
}

export type StockRecord = { at: string; inStock: boolean; price: number | null }

/** 재고가 바뀐 때와 그때의 가격, 최신부터. 맨 앞의 값은 기간의 시작이거나 처음 수집된 것이라 바뀐 것이 아니다 */
export function stockRecords(history: ProductHistory): StockRecord[] {
  return history.stocks
    .filter((s, i) => i > 0 && s.inStock !== history.stocks[i - 1].inStock)
    .map((s) => ({ ...s, price: history.prices.findLast((p) => p.at <= s.at)?.price ?? null }))
    .toReversed()
}

const MINUTE = 60 * 1000
const HOUR = 60 * MINUTE

/** 올림한 시간: 5분, 3시간, 2일 */
function duration(ms: number) {
  if (ms < HOUR) return `${Math.max(Math.ceil(ms / MINUTE), 1)}분`
  return ms < DAY ? `${Math.ceil(ms / HOUR)}시간` : `${Math.ceil(ms / DAY)}일`
}

/**
 * 재고 기록을 한 문장으로 (#356). 몇 번 들어왔고, 들어온 뒤 얼마 만에 품절됐는지(가운데 값).
 * 처음 수집된 것은 들어온 것으로 세지 않는다. 기록이 기간의 중간에 시작했으면 그만큼만 말한다. 기록이 없으면 null
 */
export function stockSummary(history: ProductHistory, days: number): string | null {
  const [first] = history.stocks
  if (!first) return null
  const started = Date.parse(first.at)
  const period =
    started > Date.parse(history.from) ? `기록을 시작한 ${Math.max(Math.ceil((Date.parse(history.to) - started) / DAY), 1)}일 동안` : `최근 ${days}일 동안`

  const changes = stockRecords(history).toReversed()
  const restocks = changes.filter((c) => c.inStock).length
  if (!changes.length) return `${period} ${first.inStock ? '계속 재고가 있었습니다.' : '들어온 적이 없습니다.'}`
  if (!restocks) return `${period} 다시 들어온 적이 없습니다.`

  const lasted = changes
    .flatMap((c, i) => (!c.inStock && i > 0 ? Date.parse(c.at) - Date.parse(changes[i - 1].at) : []))
    .toSorted((a, b) => a - b)
  const came = `${period} ${restocks}번 들어왔고,`
  if (!lasted.length) return `${came} 아직 재고가 있습니다.`
  // 두 번 들어와 한 번만 품절됐으면 지금 있는 재고까지 품절된 것처럼 읽히지 않게 한다
  if (lasted.length === 1) return `${came} ${restocks > 1 ? '한 번은 ' : ''}${duration(lasted[0])} 만에 품절됐습니다.`
  const middle = (lasted[Math.floor((lasted.length - 1) / 2)] + lasted[Math.floor(lasted.length / 2)]) / 2
  return `${came} 보통 ${duration(middle)} 안에 품절됐습니다.`
}

/** 기록 시각: 오늘 22:58, 어제 14:05, 12-20 23:40 */
export function recordTime(at: string, now = new Date()): string {
  const [date, time] = at.split('T')
  const day = (offset: number) => {
    const d = new Date(now.getFullYear(), now.getMonth(), now.getDate() - offset)
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
  }
  const label = date === day(0) ? '오늘' : date === day(1) ? '어제' : date.slice(5)
  return `${label} ${time.slice(0, 5)}`
}
