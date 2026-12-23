import { useMutationState } from '@tanstack/react-query'
import { useState } from 'react'
import { useLocation } from 'react-router'
import { isLoginNeeded } from '../api/client'

/**
 * 저장하다 로그인이 끝났을 때(401) 화면 위에 붙는 안내 (#226).
 * 로그인 화면으로 옮기면 쓰던 내용이 사라지므로, 새 탭에서 로그인하게 한다. 쿠키는 탭끼리 같아서 돌아와 다시 누르면 된다.
 * 가장 최근 요청이 로그인 필요로 실패했을 때, 그 화면에 있는 동안만 보인다. 그 뒤 요청이 성공하면 사라진다.
 */
export default function LoginNeededBanner() {
  const errors = useMutationState({ select: (mutation) => mutation.state.error })
  const latest = errors[errors.length - 1]
  const [hidden, setHidden] = useState<unknown>(null)
  const { pathname } = useLocation()
  const [shownPath, setShownPath] = useState(pathname)

  // 화면을 옮기면 쓰던 내용도 사라지므로 그 오류의 안내는 닫는다. 되돌아와도 다시 열지 않는다
  if (pathname !== shownPath) {
    setShownPath(pathname)
    setHidden(latest)
  }

  if (!isLoginNeeded(latest) || latest === hidden) return null
  return (
    <div role="status" aria-label="로그인 필요" className="sticky top-0 z-10 border-b-2 border-gold bg-board px-4 py-2 text-sm">
      <div className="mx-auto flex max-w-5xl items-start gap-3">
        <p className="flex-1">
          로그인이 필요합니다. 쓰던 내용은 이 화면에 그대로 있습니다.{' '}
          <a href="/login" target="_blank" rel="noopener noreferrer" className="font-semibold text-gold underline underline-offset-4">
            새 탭에서 로그인
          </a>
          한 뒤 이 화면에서 다시 눌러 주세요.
        </p>
        <button type="button" onClick={() => setHidden(latest)} className="shrink-0 text-silk-dim underline underline-offset-4 hover:text-silk">
          닫기
        </button>
      </div>
    </div>
  )
}
