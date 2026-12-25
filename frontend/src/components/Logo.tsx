/**
 * 웃는 눈을 가진 그래픽카드. 밝은 화면은 파란 몸과 분홍 눈, 어두운 화면은 그 반대다 (ADR 0025).
 * 눈동자의 반짝임은 어두운 화면에서도 흰색이다. 배경색으로 하면 검은 구멍처럼 보인다. 탭 아이콘은 더 단순한 public/logo.svg
 */
export default function Logo() {
  return (
    <svg viewBox="0 0 64 64" aria-hidden="true" className="size-8">
      <rect className="fill-none stroke-logo-body" x="5" y="10" width="54" height="36" rx="10.5" strokeWidth="6.5" />
      <rect className="fill-logo-body" x="14" y="51" width="24" height="7.5" rx="2.5" />
      <circle className="fill-logo-body" cx="20.5" cy="28.5" r="7" />
      <path
        className="fill-logo-body"
        d="M32.12 32.37A10.8 10.8 0 1 1 51.88 32.37Q50.58 31.75 49.29 31.29A8 8 0 1 0 34.71 31.29Q33.42 31.75 32.12 32.37Z"
      />
      <path className="fill-logo-eye" d="M37.26 30.55A5.8 5.8 0 1 1 46.74 30.55Q42 29.45 37.26 30.55Z" />
      <circle fill="#fff" cx="44.2" cy="25" r="1.9" />
    </svg>
  )
}
