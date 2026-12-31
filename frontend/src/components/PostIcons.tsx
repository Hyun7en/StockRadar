import type { ReactNode } from 'react'
import type { BoardCategory } from '../api/boards'

const icons: Record<BoardCategory, ReactNode> = {
  RESTOCK: <path d="M3.5 8L12 3.5 20.5 8V16.5L12 21 3.5 16.5ZM3.5 8L12 12.5 20.5 8M12 12.5V21" />,
  QUESTION: (
    <>
      <circle cx="12" cy="12" r="9" />
      <path d="M9.3 9.4A2.8 2.8 0 1 1 13.2 12C12.4 12.4 12 12.9 12 13.8M12 16.9V17" />
    </>
  ),
  REVIEW: <path d="M4 20L5.2 15.4 15.8 4.8A2.1 2.1 0 0 1 18.8 4.8L19.2 5.2A2.1 2.1 0 0 1 19.2 8.2L8.6 18.8ZM13.6 7L17 10.4" />,
  FREE: (
    <path d="M5.5 4.5H18.5A2 2 0 0 1 20.5 6.5V14.5A2 2 0 0 1 18.5 16.5H12L7.5 20.5V16.5H5.5A2 2 0 0 1 3.5 14.5V6.5A2 2 0 0 1 5.5 4.5ZM8 10.5H8.1M12 10.5H12.1M16 10.5H16.1" />
  ),
}

/** 말머리 그림 (#338). 말머리 이름이 옆에 있으므로 장식이다 */
export function CategoryIcon({ category, className }: { category: BoardCategory; className: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" className={`shrink-0 ${className}`}>
      {icons[category]}
    </svg>
  )
}

/** 추천 그림: 로고 캐릭터의 얼굴 (#338). 추천하면(laughing) 활짝 웃는다. 로고 색이 아니라 글자색 하나로 그린다 */
export function LikeFace({ laughing, className }: { laughing: boolean; className: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" aria-hidden="true" className={`shrink-0 overflow-visible ${className}`}>
      <path className="fill-current stroke-none" d="M5.4 20.4H13.4V23H5.4Z" />
      <rect x="1.4" y="2.4" width="21.2" height="16" rx="4.6" strokeWidth="1.6" className={laughing ? 'fill-current' : undefined} />
      {laughing ? (
        <>
          <path className="stroke-page" strokeWidth="1.9" strokeLinecap="round" d="M5.4 8.6Q7.2 5.2 9 8.6M14 8.6Q16.3 4.4 18.6 8.6" />
          <path className="fill-page stroke-none" d="M7.6 11H16.4C16.4 14.2 14.6 16 12 16S7.6 14.2 7.6 11Z" />
        </>
      ) : (
        <>
          <circle className="fill-current stroke-none" cx="7.2" cy="10.4" r="1.7" />
          <circle strokeWidth="1.5" cx="15.5" cy="10.4" r="3.6" />
          <circle className="fill-current stroke-none" cx="15.5" cy="10.4" r="1.4" />
        </>
      )}
    </svg>
  )
}

/** 목록에서 추천 수. "추천"이라는 글자는 글 화면의 버튼에만 쓰고, 여기서는 마우스를 올리거나 화면 읽기 프로그램으로 읽을 때 나온다 */
export function LikeCount({ count }: { count: number }) {
  return (
    <span title="추천" className="inline-flex items-baseline gap-1.5 whitespace-nowrap tabular-nums">
      <LikeFace laughing className="size-4 self-center" />
      <span>
        <span className="sr-only">추천 </span>
        {count}
      </span>
    </span>
  )
}
