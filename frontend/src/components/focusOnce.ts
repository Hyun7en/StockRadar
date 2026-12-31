import { useRef } from 'react'

/**
 * 누른 버튼이 사라지고 그 자리에 칸이나 버튼이 새로 나타날 때 키보드 위치를 옮긴다 (#344).
 * aim으로 정해 두면 take를 ref로 단 것이 나타날 때 한 번만 초점을 받는다. 쪽을 넘겼다 돌아와 다시 그려질 때는 받지 않는다
 */
export function useFocusOnce() {
  const target = useRef<string>(undefined)
  return {
    aim: (key: string) => {
      target.current = key
    },
    take: (key: string) => (element: HTMLElement | null) => {
      if (!element || target.current !== key) return
      target.current = undefined
      element.focus()
      if (element instanceof HTMLTextAreaElement) element.setSelectionRange(element.value.length, element.value.length)
    },
  }
}
