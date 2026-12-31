import { modelCardKind, useCards } from '../api/cards'
import type { News } from '../api/news'
import { CardShape } from './CardArt'

/*
 * 분류에 맞춰 직접 그린 뉴스 그림. 기사의 사진은 쓰지 않는다 (ADR 0028).
 * 뜻은 옆의 분류와 제목에 글자로 있으므로 장식이다. 색은 카드 그림과 같은 변수를 쓴다
 */
export function NewsArt({ news }: { news: News }) {
  return (
    <svg viewBox="0 0 320 180" aria-hidden="true" className="card-tile block h-auto w-full bg-panel">
      {news.category === 'NEWS' && <Arrival model={news.model} />}
      {news.category === 'GUIDE' && <PowerSupply />}
      {news.category === 'COMPARE' && <TwoCards />}
      {news.category === 'AI' && <TalkingChip />}
    </svg>
  )
}

/** 소식: 반짝이는 새 카드. 관련 모델이 있으면 그 모델의 크기로 그린다 */
function Arrival({ model }: { model: string | null }) {
  const { data: cards } = useCards()
  const card = cards?.find((c) => c.slug === model)
  return (
    <>
      <CardShape kind={card ? modelCardKind(card) : 'dual'} transform="translate(42 28) scale(0.9)" />
      <path d="M160 12V24M118 18L124 28M202 18L196 28" stroke="var(--card-light)" strokeWidth="5" strokeLinecap="round" />
    </>
  )
}

function PowerSupply() {
  return (
    <>
      <rect x="62" y="40" width="128" height="104" rx="10" fill="var(--card-dark)" />
      <path d="M72 40H180A10 10 0 0 1 190 50V68L62 116V50A10 10 0 0 1 72 40Z" fill="var(--card-body)" />
      <circle cx="118" cy="92" r="36" fill="var(--card-hole)" />
      <g fill="none" stroke="var(--card-light)" strokeWidth="3">
        {[0, 60, 120].map((angle) => (
          <path key={angle} transform={`rotate(${angle} 118 92)`} d="M84 92H152" />
        ))}
        <circle cx="118" cy="92" r="24" />
      </g>
      <circle cx="118" cy="92" r="9" fill="var(--card-light)" />
      <path d="M190 74H214C230 74 230 118 246 118" fill="none" stroke="var(--card-body)" strokeWidth="9" />
      <rect x="242" y="100" width="28" height="36" rx="4" fill="var(--card-dark)" />
      <path d="M270 108H282M270 118H282M270 128H282" stroke="var(--card-metal)" strokeWidth="5" />
      <rect x="168" y="118" width="12" height="16" rx="2" fill="var(--card-hole)" />
    </>
  )
}

function TwoCards() {
  return (
    <>
      <CardShape kind="dual" transform="translate(-12 38) scale(0.68)" />
      <CardShape kind="white" transform="translate(156 38) scale(0.68)" />
      <path d="M160 30V150" stroke="var(--color-mute)" strokeWidth="2" strokeDasharray="6 6" />
    </>
  )
}

function TalkingChip() {
  return (
    <>
      <path d="M84 34H236A16 16 0 0 1 252 50V118A16 16 0 0 1 236 134H138L112 156V134H84A16 16 0 0 1 68 118V50A16 16 0 0 1 84 34Z" fill="var(--card-body)" />
      <rect x="132" y="56" width="56" height="56" rx="6" fill="var(--card-hole)" />
      <path
        d="M144 48V56M160 48V56M176 48V56M144 112V120M160 112V120M176 112V120M124 68H132M124 84H132M124 100H132M188 68H196M188 84H196M188 100H196"
        stroke="var(--card-metal)"
        strokeWidth="5"
      />
      <rect x="148" y="72" width="24" height="24" rx="3" fill="var(--card-light)" />
    </>
  )
}
