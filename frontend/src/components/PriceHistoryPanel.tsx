import { lazy, Suspense, useState } from 'react'
import { PERIODS, toTimeline, useProductHistory, type ProductHistory } from '../api/priceHistory'
import { formatWon } from '../api/products'

// 차트 라이브러리는 그래프를 처음 펼칠 때만 받는다. 배포로 파일이 바뀌어 못 받아도 화면 전체가 죽지 않게 안내로 바꾼다
const PriceChart = lazy(() =>
  import('./PriceChart').catch(() => ({
    default: () => <p className="py-16 text-center text-gray-500">그래프를 불러오지 못했습니다. 새로고침해 주세요.</p>,
  })),
)

const formatDate = (time: number) => new Date(time).toLocaleDateString('ko-KR', { year: 'numeric', month: 'long', day: 'numeric' })

/** 판매처 상품 하나의 가격 추이: 기간 선택, 현재가·최저가·최고가, 그래프, 변동 내역 */
export default function PriceHistoryPanel({ productStoreId }: { productStoreId: number }) {
  const [days, setDays] = useState(PERIODS[0].days)
  const { data, error, refetch, isPlaceholderData } = useProductHistory(productStoreId, days)

  return (
    <div className="space-y-4">
      <div role="group" aria-label="기간" className="inline-flex rounded border bg-white p-0.5 text-xs">
        {PERIODS.map((p) => (
          <button
            key={p.days}
            type="button"
            aria-pressed={p.days === days}
            onClick={() => setDays(p.days)}
            className={`rounded px-3 py-1.5 ${p.days === days ? 'bg-blue-600 font-semibold text-white' : 'text-gray-600 hover:text-blue-600'}`}
          >
            {p.label}
          </button>
        ))}
      </div>

      {error ? (
        <div role="alert" className="py-16 text-center text-gray-600">
          <p>가격 기록을 불러오지 못했습니다.</p>
          <button type="button" onClick={() => refetch()} className="mt-2 text-blue-600 hover:underline">
            다시 시도
          </button>
        </div>
      ) : !data ? (
        <div role="status" className="flex h-72 items-center justify-center text-gray-500">
          불러오는 중…
        </div>
      ) : (
        <div aria-busy={isPlaceholderData} className={isPlaceholderData ? 'opacity-50' : ''}>
          <History history={data} />
        </div>
      )}
    </div>
  )
}

function History({ history }: { history: ProductHistory }) {
  const timeline = toTimeline(history)
  if (timeline.length === 0) {
    return <p className="py-16 text-center text-gray-500">아직 확인된 가격이 없습니다.</p>
  }

  const prices = history.prices.map((p) => p.price)
  const low = Math.min(...prices)
  const high = Math.max(...prices)
  const current = timeline[timeline.length - 1]
  const startedLate = timeline[0].time > Date.parse(history.from)

  return (
    <div className="space-y-4">
      <dl className="flex flex-wrap gap-x-8 gap-y-3">
        <Stat label={current.inStock ? '현재가' : '품절 전 마지막 가격'} value={current.price} strong />
        <Stat label="최저가" value={low} />
        <Stat label="최고가" value={high} />
      </dl>
      <p className="text-gray-600">
        {low === high
          ? '이 기간에 가격 변동이 없습니다.'
          : current.price === low
            ? '이 기간의 최저가입니다.'
            : `이 기간 최저가보다 ${formatWon(current.price - low)} 높습니다.`}
      </p>

      <Suspense fallback={<div className="h-55" />}>
        <PriceChart timeline={timeline} />
      </Suspense>

      <div className="flex flex-wrap gap-x-4 gap-y-1 text-xs text-gray-500">
        {timeline.some((p) => !p.inStock) && (
          <span className="inline-flex items-center gap-1.5">
            <span aria-hidden className="h-3 w-3 rounded-sm bg-gray-200" />
            품절 기간
          </span>
        )}
        {startedLate && <span>{formatDate(timeline[0].time)}부터 기록한 가격입니다.</span>}
      </div>

      {history.prices.length > 1 && (
        <details className="text-xs text-gray-600">
          <summary className="cursor-pointer hover:text-blue-600">가격 변동 내역</summary>
          <ul className="mt-2 max-h-48 space-y-1 overflow-y-auto">
            {history.prices.toReversed().map((p) => (
              <li key={p.at} className="flex gap-4 tabular-nums">
                <span className="w-24">{new Date(p.at).toLocaleDateString('ko-KR')}</span>
                <span className="text-gray-900">{formatWon(p.price)}</span>
              </li>
            ))}
          </ul>
        </details>
      )}
    </div>
  )
}

function Stat({ label, value, strong = false }: { label: string; value: number; strong?: boolean }) {
  return (
    <div>
      <dt className="text-xs text-gray-500">{label}</dt>
      <dd className={strong ? 'text-lg font-bold' : 'text-lg'}>{formatWon(value)}</dd>
    </div>
  )
}
