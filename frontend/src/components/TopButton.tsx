import { useEffect, useState } from 'react'

/**
 * 한 화면 넘게 내리면 오른쪽 아래에 나오는 "맨 위로" (#326). 본문과 푸터 사이에 붙어 있어 끝까지 내려도 푸터를 가리지 않는다.
 * 좁은 화면에서는 아래에 뜨는 알림 문구(NotifyProvider)와 겹치므로, 문구가 떠 있는 동안 비켜 준다
 */
export default function TopButton() {
  const [shown, setShown] = useState(false)
  useEffect(() => {
    const check = () => setShown(window.scrollY > window.innerHeight)
    check()
    window.addEventListener('scroll', check, { passive: true })
    window.addEventListener('resize', check)
    return () => {
      window.removeEventListener('scroll', check)
      window.removeEventListener('resize', check)
    }
  }, [])

  if (!shown) return null
  return (
    <div className="pointer-events-none sticky bottom-0 z-10 h-0 max-xl:group-has-data-notice/page:hidden">
      <button
        type="button"
        aria-label="맨 위로"
        onClick={() =>
          window.scrollTo({ top: 0, behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth' })
        }
        className="pointer-events-auto absolute right-4 bottom-4 grid size-11 place-items-center rounded-lg border border-mute bg-page hover:border-ink sm:right-6 sm:bottom-6 max-lg:group-has-data-bottom-bar/page:bottom-20"
      >
        <svg viewBox="0 0 24 24" aria-hidden="true" className="size-5 fill-none stroke-current" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">
          <path d="M12 19V5M6 11L12 5L18 11" />
        </svg>
      </button>
    </div>
  )
}
