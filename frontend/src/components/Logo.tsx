/** 글자마다 붓 자국 하나. 놓인 자리(x)와 모양 */
const letters: [x: number, path: string][] = [
  [1.55, 'M8.4 -11.7A3.5 3.5 0 0 0 5.1 -14H3.6A3.5 3.5 0 0 0 3.6 -7H5.1A3.5 3.5 0 0 1 5.1 0H3.4A3.5 3.5 0 0 1 .1 -2.3'],
  [14.6, 'M2.4 -12.6V-3.2A3.2 3.2 0 0 0 5.6 0H6M0 -9H5.8'],
  [44.7, 'M7.2 -7.3A3.6 3.6 0 0 0 4.1 -9H3.7A3.7 3.7 0 0 0 0 -5.3V-3.7A3.7 3.7 0 0 0 3.7 0H4.1A3.6 3.6 0 0 0 7.2 -1.7'],
  [56.35, 'M0 -14V0M6.6 -9L.4 -4M3 -5.8L7 0'],
  [67.8, 'M0 0V-14H4.8A3.8 3.8 0 0 1 4.8 -6.4H0M4.6 -6.4L8.4 0'],
  [80.85, 'M3.7 -9H4.3A3.7 3.7 0 0 1 8 -5.3V-3.7A3.7 3.7 0 0 1 4.3 0H3.7A3.7 3.7 0 0 1 0 -3.7V-5.3A3.7 3.7 0 0 1 3.7 -9ZM8 -9V0'],
  [93.3, 'M3.7 -9H4.3A3.7 3.7 0 0 1 8 -5.3V-3.7A3.7 3.7 0 0 1 4.3 0H3.7A3.7 3.7 0 0 1 0 -3.7V-5.3A3.7 3.7 0 0 1 3.7 -9ZM8 -14V0'],
  [105.75, 'M3.7 -9H4.3A3.7 3.7 0 0 1 8 -5.3V-3.7A3.7 3.7 0 0 1 4.3 0H3.7A3.7 3.7 0 0 1 0 -3.7V-5.3A3.7 3.7 0 0 1 3.7 -9ZM8 -9V0'],
  [118.2, 'M0 -9V0M0 -4.8A4.2 4.2 0 0 1 4.2 -9H4.8'],
]

/**
 * 웃는 눈을 가진 그래픽카드가 "o" 자리에 들어간 StockRadar 글씨 (#322, ADR 0025).
 * 캐릭터는 밝은 화면에서 파란 카드에 분홍 눈동자, 어두운 화면에서 분홍 카드에 파란 눈동자다.
 * 탭 아이콘(public/logo.svg, logo-dark.svg)과 같은 그림이라 모양을 바꾸면 세 파일을 함께 바꾼다
 */
export default function Logo() {
  return (
    <svg viewBox="0 -17 124.55 22.2" aria-hidden="true" className="w-41.5 shrink-0 overflow-visible md:w-44.5">
      <g className="fill-none stroke-ink" strokeWidth="3.1" strokeLinecap="round" strokeLinejoin="round">
        {letters.map(([x, path]) => (
          <path key={x} transform={`translate(${x} 0)`} d={path} />
        ))}
      </g>
      <g transform="translate(23.95 -13.6) scale(1.09)">
        <Face />
      </g>
    </svg>
  )
}

/** 캐릭터의 기본 얼굴 (눈 뜬 얼굴). Character도 쓴다 */
export function Face() {
  return (
    <>
      <rect className="fill-logo-body" y="1" width="16" height="12" rx="3.5" />
      <rect className="fill-logo-body" x="3" y="14" width="6" height="2" rx=".5" />
      <circle fill="#fff" cx="4.3" cy="7" r="1.9" />
      <circle fill="#fff" cx="10.7" cy="7" r="3.6" />
      <circle className="fill-logo-eye" cx="10.7" cy="6.9" r="2.1" />
      <path className="fill-logo-body" d="M6.1 10.1Q10.7 7.1 15.3 10.1V11H6.1Z" />
    </>
  )
}

/** 글씨 없이 캐릭터만. 옆에 글이 있는 자리에 장식으로 쓴다 */
export function LogoFace({ className }: { className?: string }) {
  return (
    <svg viewBox="0 1 16 15" aria-hidden="true" className={className}>
      <Face />
    </svg>
  )
}
