import { CartesianGrid, Line, LineChart, ReferenceArea, ReferenceDot, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { priceTicks, soldOutSpans, type TimelinePoint } from '../api/priceHistory'
import { formatWon } from '../api/products'

// 그래프는 SVG 속성으로 색을 받아 index.css의 @theme 값을 그대로 적는다
const LINE = '#e3b558' // gold
const GRID = '#2f4a44' // trace
const TEXT = '#9fb3ab' // silk-dim
const SOLD_OUT = '#6e8a81' // pad, 옅게
const BACKGROUND = '#13211f' // mask: 점의 테두리를 배경색으로 둬 선에서 떼어 보이게

const DAY = 24 * 60 * 60 * 1000

/** 축 글자: 하루 이틀이면 시각, 반년이 넘으면 연도까지 */
function formatTick(time: number, span: number) {
  const d = new Date(time)
  if (span < 2 * DAY) {
    return `${d.getHours()}시`
  }
  const monthDay = `${d.getMonth() + 1}/${d.getDate()}`
  return span > 200 * DAY ? `${String(d.getFullYear()).slice(2)}.${d.getMonth() + 1}` : monthDay
}

/** 판매처 상품 하나의 가격 계단선. 회색 배경은 품절이던 기간 */
export default function PriceChart({ timeline }: { timeline: TimelinePoint[] }) {
  const first = timeline[0]
  const last = timeline[timeline.length - 1]
  const span = last.time - first.time
  const prices = timeline.map((p) => p.price)
  const yTicks = priceTicks(Math.min(...prices), Math.max(...prices))
  const xTicks = [0, 0.25, 0.5, 0.75, 1].map((r) => first.time + span * r)

  return (
    <ResponsiveContainer width="100%" height={220}>
      <LineChart data={timeline} margin={{ top: 8, right: 12, bottom: 0, left: 0 }}>
        <CartesianGrid vertical={false} stroke={GRID} />
        {soldOutSpans(timeline).map((s) => (
          <ReferenceArea key={s.from} x1={s.from} x2={s.to} fill={SOLD_OUT} fillOpacity={0.25} stroke="none" />
        ))}
        <XAxis
          dataKey="time"
          type="number"
          domain={[first.time, last.time]}
          ticks={xTicks}
          tickFormatter={(t: number) => formatTick(t, span)}
          tick={{ fill: TEXT, fontSize: 12 }}
          tickLine={false}
          axisLine={{ stroke: GRID }}
          tickMargin={8}
          minTickGap={16}
        />
        <YAxis
          domain={[yTicks[0], yTicks[yTicks.length - 1]]}
          ticks={yTicks}
          tickFormatter={(v: number) => `${(v / 10000).toLocaleString('ko-KR')}만`}
          tick={{ fill: TEXT, fontSize: 12 }}
          tickLine={false}
          axisLine={false}
          width={56}
        />
        <Tooltip
          cursor={{ stroke: TEXT, strokeWidth: 1 }}
          isAnimationActive={false}
          content={({ active, payload }) =>
            active && payload?.length ? <ChartTooltip point={payload[0].payload as TimelinePoint} /> : null
          }
        />
        <Line
          dataKey="price"
          type="stepAfter"
          stroke={LINE}
          strokeWidth={2}
          strokeLinejoin="round"
          dot={false}
          activeDot={{ r: 5, fill: LINE, stroke: BACKGROUND, strokeWidth: 2 }}
          isAnimationActive={false}
        />
        <ReferenceDot x={last.time} y={last.price} r={5} fill={LINE} stroke={BACKGROUND} strokeWidth={2} />
      </LineChart>
    </ResponsiveContainer>
  )
}

function ChartTooltip({ point }: { point: TimelinePoint }) {
  return (
    <div className="space-y-0.5 rounded-sm border bg-board px-3 py-2 text-xs">
      <p className="text-sm font-semibold tabular-nums">{formatWon(point.price)}</p>
      <p className="text-silk-dim">{new Date(point.time).toLocaleDateString('ko-KR', { year: 'numeric', month: 'long', day: 'numeric' })}</p>
      {!point.inStock && <p className="text-silk-dim">품절</p>}
    </div>
  )
}
