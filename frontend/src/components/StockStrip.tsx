import { stockDaysLabel } from '../api/products'

/** 14일 재고 띠. 칸 하나가 하루이고 맨 오른쪽이 오늘이다. 그날 재고가 있던 시간만큼 아래에서부터 찬다. 기록 전인 날은 옅다 */
export default function StockStrip({ days, now }: { days: (number | null)[]; now: string }) {
  return (
    <span role="img" aria-label={stockDaysLabel(days, now)} className="flex shrink-0 gap-0.5">
      {days.map((day, i) => (
        <span key={i} className={`relative h-4.5 w-[7px] overflow-hidden rounded-[1px] bg-line ${day === null ? 'opacity-40' : ''}`}>
          {/* 잠깐만 있던 날도 보이게 적어도 2px */}
          {day !== null && day > 0 && <span className="absolute inset-x-0 bottom-0 min-h-0.5 bg-accent" style={{ height: `${day}%` }} />}
        </span>
      ))}
    </span>
  )
}
