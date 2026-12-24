import type { RefObject } from 'react'

/** 처리하면 누른 버튼이 사라지므로 키보드 위치를 내용으로 옮긴다. 그사이 다른 곳을 누르고 있으면 그대로 둔다 */
export function focusDetail({ current: detail }: RefObject<HTMLElement | null>) {
  if (detail && (document.activeElement === document.body || detail.contains(document.activeElement))) detail.focus({ preventScroll: true })
}
