/**
 * 재고 띠 (ADR 0024). 그래픽카드의 금색 단자를 본떠 하루가 단자 하나이고, 맨 오른쪽이 오늘이다.
 * 그날 재고가 있던 시간만큼 아래에서부터 금색이 차고, 품절이면 빈 테두리, 기록 전이면 점이다.
 */
export default function StockStrip({ days, now }: { days: (number | null)[]; now: string }) {
  const recorded = days.filter((d) => d !== null)
  const inStock = recorded.filter((d) => d > 0).length
  const period = recorded.length < days.length ? `기록이 있는 ${recorded.length}일` : `최근 ${days.length}일`
  return (
    <span role="img" aria-label={`${period} 중 ${inStock}일 재고 있음, 지금 ${now}`} className="flex shrink-0 gap-0.5">
      {days.map((day, i) => (
        <span key={i} className={`relative h-6 w-2 ${day === null ? '' : 'border border-pad'}`}>
          {day === null && <span className="absolute bottom-0 left-0.5 size-1 bg-pad" />}
          {/* 잠깐만 있던 날도 보이게 적어도 3px. 테두리까지 덮는다 */}
          {day !== null && day > 0 && (
            <span className="absolute -inset-x-px -bottom-px min-h-[3px] bg-gold" style={{ height: `calc((100% + 2px) * ${day / 100})` }} />
          )}
        </span>
      ))}
    </span>
  )
}
