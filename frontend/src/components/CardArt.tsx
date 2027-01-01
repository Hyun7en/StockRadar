import type { CardKind } from '../api/products'

/*
 * 직접 그린 그래픽카드 그림. 판매처의 제품 사진은 쓰지 않는다 (ADR 0006).
 * 색은 index.css의 --card-* 변수라 밝은 화면·어두운 화면을 따라 바뀐다.
 */

const BLADES = Array.from({ length: 9 }, (_, i) => i * 40)

function Fan({ x, y, r }: { x: number; y: number; r: number }) {
  const n = (ratio: number) => Math.round(r * ratio * 10) / 10
  const blade = `M-4 ${n(-0.24)}C${n(0.1)} ${n(-0.5)} ${n(0.02)} ${n(-0.7)} ${n(-0.16)} ${n(-0.9)}L${n(0.26)} ${n(-0.87)}C${n(0.38)} ${n(-0.62)} ${n(0.3)} ${n(-0.4)} ${n(0.08)} ${n(-0.2)}Z`
  return (
    <g transform={`translate(${x} ${y})`}>
      <circle r={r} fill="var(--card-hole)" />
      <circle r={r - 1.5} fill="none" stroke="var(--card-light)" strokeWidth={Math.max(r * 0.03, 1)} />
      <g fill="var(--card-body)">
        {BLADES.map((angle) => (
          <path key={angle} transform={`rotate(${angle})`} d={blade} />
        ))}
      </g>
      <circle r={n(0.24)} fill="var(--card-light)" />
      <circle r={n(0.15)} fill="var(--card-dark)" />
    </g>
  )
}

const PIN_HEIGHT = 44

/** 배너의 큰 그림. 아래 단자 14개가 14일 재고다. days가 없으면 빈 단자만 있는 장식이다 */
export function HeroCard({ days, label }: { days?: (number | null)[]; label?: string }) {
  return (
    <svg viewBox="0 0 540 300" {...(label ? { role: 'img', 'aria-label': label } : { 'aria-hidden': true })} className="block h-auto w-full">
      <path d="M30 14H42V268H30V240H22V34H30Z" fill="var(--card-metal)" />
      <path d="M42 26H506L522 42V196L508 210H468L456 202H42Z" fill="var(--card-dark)" />
      <path
        d="M42 26H506L522 42V60L440 26L300 178H246L104 26ZM42 202V150L96 202ZM456 202L522 132V196L508 210H468Z"
        fill="var(--card-body)"
      />
      <path d="M42 26H506L522 42" fill="none" stroke="var(--card-light)" strokeWidth="2.5" />
      <Fan x={170} y={114} r={74} />
      <Fan x={376} y={114} r={74} />
      {Array.from({ length: 10 }, (_, i) => (
        <rect key={i} x="257" y={56 + i * 12} width="32" height="5" fill="var(--card-hole)" />
      ))}
      <path d="M106 202H203V258H106ZM217 202H458V258H217ZM203 202H217V214H203Z" fill="var(--card-dark)" />
      {(days ?? Array<null>(14).fill(null)).map((day, i) => {
        const x = 118 + i * 22 + (i < 4 ? 0 : 16)
        const height = day ? Math.max((PIN_HEIGHT * day) / 100, 2) : 0
        return (
          <g key={i}>
            {/* 기록 전인 날은 테두리를 옅게 */}
            <rect x={x + 0.5} y="212.5" width="15" height="45" fill="var(--card-hole)" stroke="var(--color-mute)" strokeOpacity={day === null ? 0.4 : 1} />
            {height > 0 && <rect x={x} y={258 - height} width="16" height={height} fill="var(--color-accent)" />}
          </g>
        )
      })}
      <path d="M92 262H472V288H92Z" fill="var(--card-hole)" stroke="var(--color-mute)" strokeWidth="1.5" />
    </svg>
  )
}

const TILES: Record<CardKind, { width: number; fans: number }> = {
  dual: { width: 196, fans: 2 },
  white: { width: 196, fans: 2 },
  triple: { width: 232, fans: 3 },
  mini: { width: 132, fans: 1 },
}

/** 제품 칸의 작은 그림. 제품 이름이 옆에 있으므로 장식이다 */
export function CardTile({ kind }: { kind: CardKind }) {
  return (
    <svg viewBox="0 0 260 156" aria-hidden="true" className="block h-auto w-full">
      <CardShape kind={kind} />
    </svg>
  )
}

/** 다른 그림 안에도 넣는 카드 하나. 가로 260, 세로 156 안에 그린다 */
export function CardShape({ kind, transform }: { kind: CardKind; transform?: string }) {
  const { width, fans } = TILES[kind]
  const left = (260 - width) / 2
  const right = left + width
  const gap = (width - 16) / fans
  return (
    <g transform={transform} className={`card-tile ${kind === 'white' ? 'card-white' : ''}`}>
      <path d={`M${left} 24H${left + 6}V132H${left}Z`} fill="var(--card-metal)" />
      <path d={`M${left + 6} 30H${right - 8}L${right} 38V108L${right - 8} 116H${left + 6}Z`} fill="var(--card-dark)" />
      <path d={`M${left + 6} 30H${right - 8}L${right} 38V50L${left + 6} 84Z`} fill="var(--card-body)" />
      {Array.from({ length: fans }, (_, i) => (
        <Fan key={i} x={left + 12 + gap * (i + 0.5)} y={72} r={fans < 3 ? 34 : 32} />
      ))}
      {Array.from({ length: 8 }, (_, i) => (
        <rect key={i} x={left + 28 + i * 9} y="118" width="6" height="12" fill="var(--color-mute)" />
      ))}
    </g>
  )
}
