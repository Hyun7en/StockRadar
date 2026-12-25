/** 팬이 달린 그래픽카드와 메인보드에 꽂는 단자. 16px 격자라 32px(2배)에서 선이 흐려지지 않는다. 같은 모양이 public/logo.svg에도 있다 */
export default function Logo() {
  return (
    <svg viewBox="0 0 16 16" aria-hidden="true" className="size-8">
      <path className="fill-mute" d="M0 1H16V10H14V14H6V10H4V14H2V10H0Z" />
      <circle className="fill-page" cx="11.5" cy="5.5" r="3.5" />
      <path className="fill-accent" d="M2 10H4V14H2ZM6 10H8V14H6ZM9 10H11V14H9ZM12 10H14V14H12Z" />
    </svg>
  )
}
