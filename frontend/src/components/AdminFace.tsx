import { Face } from './Logo'

/** 헤드셋을 쓴 캐릭터 (#389, ADR 0025). 처리할 것이 있으면 놀란다. 헤더의 관리자 링크에만 쓰고 뜻은 링크의 이름이 말한다 */
export default function AdminFace({ surprised, className }: { surprised: boolean; className?: string }) {
  return (
    <svg viewBox="-3 -5.5 22 22" aria-hidden="true" strokeLinecap="round" className={className}>
      <path className="fill-none stroke-ink" strokeWidth="1.6" d="M-.6 6V4.8A8.6 8.6 0 0 1 16.6 4.8V6" />
      {surprised ? <SurprisedFace /> : <Face />}
      <rect className="fill-ink" x="-2.5" y="4.7" width="3.2" height="5.2" rx="1.4" />
      <rect className="fill-ink" x="15.3" y="4.7" width="3.2" height="5.2" rx="1.4" />
      <path className="fill-none stroke-ink" strokeWidth="1.25" d="M-.9 9.6Q-.9 12.3 2.6 12.3" />
      <circle className="fill-logo-eye stroke-logo-body" strokeWidth=".55" cx="3.7" cy="12.3" r="1.5" />
    </svg>
  )
}

function SurprisedFace() {
  return (
    <>
      <rect className="fill-logo-body" y="1" width="16" height="12" rx="3.5" />
      <rect className="fill-logo-body" x="3" y="14" width="6" height="2" rx=".5" />
      <circle fill="#fff" cx="4.3" cy="6.8" r="2.1" />
      <circle fill="#fff" cx="10.7" cy="6.8" r="3.8" />
      <circle className="fill-logo-eye" cx="10.7" cy="6.8" r="1.7" />
      <path className="stroke-logo-body" strokeWidth="2" d="M18.1 -5.1L17.7 -1.9" />
      <circle className="fill-logo-body" cx="17.45" cy=".9" r="1.25" />
    </>
  )
}
