import { stockDaysLabel } from '../api/products'

/** 14일 재고 띠. 칸 하나가 하루이고 맨 오른쪽이 오늘이다. 그날 재고가 있던 시간만큼 아래에서부터 찬다. 기록 전인 날은 옅다 */
export default function StockStrip({ days, now, large = false }: { days: (number | null)[]; now: string; large?: boolean }) {
  return (
    <span role="img" aria-label={stockDaysLabel(days, now)} className={`flex shrink-0 ${large ? 'gap-1' : 'gap-0.5'}`}>
      {days.map((day, i) => (
        <span key={i} className={`relative overflow-hidden bg-line ${large ? 'h-14 flex-1 rounded-xs' : 'h-4.5 w-[7px] rounded-[1px]'} ${day === null ? 'opacity-40' : ''}`}>
          {/* 잠깐만 있던 날도 보이게 적어도 2px */}
          {day !== null && day > 0 && <span className="absolute inset-x-0 bottom-0 min-h-0.5 bg-accent" style={{ height: `${day}%` }} />}
        </span>
      ))}
    </span>
  )
}
