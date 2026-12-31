import { useEffect, useRef, useState } from 'react'

/** 요소가 헤더 위로 지나갔는지. 따라오는 줄을 띄울 때 쓴다 (#354, #356) */
export function usePassed<T extends Element>() {
  const [passed, setPassed] = useState(false)
  const ref = useRef<T>(null)
  useEffect(() => {
    // 위쪽은 헤더 높이(64px)만큼 줄이고, 아래쪽은 아주 넓혀서 화면 위로 지나간 때만 벗어난 것이 된다
    const observer = new IntersectionObserver(([entry]) => setPassed(!entry.isIntersecting), { rootMargin: '-64px 0px 100000px 0px' })
    observer.observe(ref.current!)
    return () => observer.disconnect()
  }, [])
  return { ref, passed }
}
