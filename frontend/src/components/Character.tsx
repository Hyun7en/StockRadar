import type { ReactNode } from 'react'
import { Face } from './Logo'

export type Expression = 'find' | 'dizzy' | 'block' | 'laugh' | 'awake' | 'sleep' | 'sorry'

const card = (
  <>
    <rect className="fill-logo-body" y="1" width="16" height="12" rx="3.5" />
    <rect className="fill-logo-body" x="3" y="14" width="6" height="2" rx=".5" />
  </>
)

const faces: Record<Expression, ReactNode> = {
  // 두리번: 돋보기를 대고 옆을 본다
  find: (
    <>
      {card}
      <circle fill="#fff" cx="4" cy="7" r="1.9" />
      <circle fill="#fff" cx="10.7" cy="7" r="4.1" />
      <circle className="fill-logo-eye" cx="12.1" cy="6.5" r="2.2" />
      <g className="fill-none stroke-ink dark:stroke-accent">
        <circle cx="10.7" cy="7" r="4.5" />
        <path strokeWidth="1.7" d="M14 10.3L17.4 13.7" />
      </g>
    </>
  ),
  // 어지러움: 기울어서 눈이 돈다
  dizzy: (
    <g transform="rotate(-9 8 8)">
      {card}
      <path className="fill-none" stroke="#fff" strokeWidth="1.2" d="M2.9 5.6L5.7 8.4M5.7 5.6L2.9 8.4" />
      <circle fill="#fff" cx="10.7" cy="7" r="3.9" />
      <path
        className="fill-none stroke-logo-eye"
        strokeWidth=".85"
        d="M10.7 7C11.3 6.3 12.1 7 11.7 7.8C11.1 8.9 9.2 8.5 9 7C8.8 5.2 10.6 4.2 12 4.8C13.4 5.4 13.8 7 13.2 8.4"
      />
    </g>
  ),
  // 막기: 두 팔을 벌린다
  block: (
    <>
      <path className="fill-none stroke-logo-body" strokeWidth="1.7" d="M.8 8L-3.4 5.2M15.2 8L19.4 5.2" />
      <circle className="fill-logo-body" cx="-4" cy="4.6" r="1.7" />
      <circle className="fill-logo-body" cx="20" cy="4.6" r="1.7" />
      {card}
      <rect className="fill-logo-body" x="10" y="14" width="3" height="2" rx=".5" />
      <circle fill="#fff" cx="4.3" cy="7" r="1.9" />
      <circle fill="#fff" cx="10.7" cy="7" r="3.6" />
      <circle className="fill-logo-eye" cx="10.7" cy="7" r="2" />
      <path className="fill-logo-body" d="M2 3.2H6.6V5.9H2ZM6.8 3H14.6V5H6.8Z" />
      <path className="fill-none" stroke="#fff" strokeWidth=".9" d="M6.3 11.7H8.5" />
    </>
  ),
  // 눈 뜬 얼굴: 로고 그대로. 알림을 켰을 때
  awake: <Face />,
  // 졸기: 알림을 껐을 때
  sleep: (
    <>
      {card}
      <path className="fill-none" stroke="#fff" strokeWidth="1.2" d="M2.6 7.2Q4.2 9 5.8 7.2M8 7Q10.8 10.2 13.6 7" />
      <path className="fill-none stroke-dim" strokeWidth=".8" d="M15.6 -.2H17.6L15.6 2.2H17.6M18.7 -4.3H21.4L18.7 -1.2H21.4" />
    </>
  ),
  // 아쉬움: 눈물 한 방울. 탈퇴 화면
  sorry: (
    <>
      {card}
      <circle fill="#fff" cx="4.3" cy="6" r="1.9" />
      <circle fill="#fff" cx="10.7" cy="5.7" r="3.4" />
      <circle className="fill-logo-eye" cx="10.4" cy="6.2" r="2.3" />
      <circle fill="#fff" cx="9.6" cy="5.4" r=".75" />
      <path fill="#fff" d="M12.2 9.5c-.8 1.2-1 1.7-1 2.2a1 1 0 0 0 2 0c0-.5-.2-1-1-2.2Z" />
      <path className="fill-none" stroke="#fff" strokeWidth=".9" d="M6.6 11.2Q7.6 10.2 8.6 11.2" />
    </>
  ),
  // 활짝 웃음: 추천 버튼과 같은 얼굴
  laugh: (
    <>
      {card}
      <path className="fill-none" stroke="#fff" strokeWidth="1.3" d="M2.8 5.7Q4.2 3.1 5.6 5.7M9.2 5.7Q11 2.5 12.8 5.7" />
      <path fill="#fff" d="M4.6 7.4H11.4C11.4 9.9 10 11.3 8 11.3S4.6 9.9 4.6 7.4Z" />
    </>
  ),
}

/** 로고의 그래픽카드 캐릭터에 표정을 준 그림 (#326, ADR 0025). 뜻은 옆의 글자가 말하므로 화면 읽기 프로그램에는 읽히지 않는다 */
export default function Character({ expression, className }: { expression: Expression; className?: string }) {
  return (
    <svg viewBox="-6 -5 28 22" aria-hidden="true" strokeLinecap="round" strokeLinejoin="round" className={className}>
      {faces[expression]}
    </svg>
  )
}
