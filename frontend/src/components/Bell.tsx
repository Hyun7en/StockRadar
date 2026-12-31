/** 알림 종: 로고의 짝짝이 눈을 가진 종 (#355, ADR 0025). 알림을 받으면(awake) 채운 종이 눈을 뜨고, 아니면 빈 종이 잔다. 파란색은 쓰지 않는다 */
export default function Bell({ awake, className = '' }: { awake: boolean; className?: string }) {
  return (
    <svg viewBox="0 0 24 24" aria-hidden="true" className={`size-5.5 shrink-0 fill-none stroke-current ${className}`}>
      <path className={awake ? 'fill-current' : undefined} strokeWidth="1.6" strokeLinejoin="round" d="M12 2.2C7.2 2.2 4.8 5.6 4.8 9.8V14L3.2 17.2H20.8L19.2 14V9.8C19.2 5.6 16.8 2.2 12 2.2Z" />
      <path className="fill-current stroke-none" d="M7.2 19.2H10.4V22H7.2ZM11.8 19.2H16.8V22H11.8Z" />
      {awake ? (
        <g className="stroke-none">
          <circle className="fill-panel" cx="8.7" cy="10.4" r="1.5" />
          <circle className="fill-panel" cx="14" cy="10" r="3.1" />
          <circle className="fill-current" cx="14" cy="10" r="1.5" />
        </g>
      ) : (
        <path strokeWidth="1.4" strokeLinecap="round" d="M7 10.2Q8.2 11.8 9.4 10.2M12.2 10Q14.5 13.2 16.8 10" />
      )}
    </svg>
  )
}
