/**
 * 웃는 눈을 가진 그래픽카드. 밝은 화면은 파란 카드에 분홍 눈동자, 어두운 화면은 분홍 카드에 파란 눈동자다 (ADR 0025).
 * 탭 아이콘(public/logo.svg)과 같은 그림이라 모양을 바꾸면 함께 바꾼다. 탭 아이콘은 늘 밝은 화면의 색이다
 */
export default function Logo() {
  return (
    <svg viewBox="0 0 16 16" aria-hidden="true" className="size-8">
      <rect className="fill-logo-body" y="1" width="16" height="12" rx="3.5" />
      <rect className="fill-logo-body" x="3" y="14" width="6" height="2" rx=".5" />
      <circle fill="#fff" cx="4.3" cy="7" r="1.9" />
      <circle fill="#fff" cx="10.7" cy="7" r="3.6" />
      <circle className="fill-logo-eye" cx="10.7" cy="6.9" r="2.1" />
      <path className="fill-logo-body" d="M6.1 10.1Q10.7 7.1 15.3 10.1V11H6.1Z" />
    </svg>
  )
}
