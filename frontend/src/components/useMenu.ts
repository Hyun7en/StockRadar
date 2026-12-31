import { useEffect, useRef, useState } from 'react'
import { useLocation } from 'react-router'

/** 여닫는 메뉴. 바깥을 누르거나, 초점이 밖으로 나가거나, Esc를 누르거나, 화면을 옮기면 닫힌다 */
export function useMenu() {
  const [open, setOpen] = useState(false)
  const box = useRef<HTMLDivElement>(null)
  const { key } = useLocation()
  const [shownKey, setShownKey] = useState(key)
  if (key !== shownKey) {
    setShownKey(key)
    setOpen(false)
  }

  const focusButton = () => box.current!.querySelector('button')!.focus()

  useEffect(() => {
    if (!open) return
    const onOutside = (e: Event) => {
      if (!box.current!.contains(e.target as Node)) setOpen(false)
    }
    const onKeyDown = (e: KeyboardEvent) => {
      if (e.key !== 'Escape') return
      setOpen(false)
      focusButton()
    }
    document.addEventListener('pointerdown', onOutside)
    document.addEventListener('focusin', onOutside)
    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('pointerdown', onOutside)
      document.removeEventListener('focusin', onOutside)
      document.removeEventListener('keydown', onKeyDown)
    }
  }, [open])

  return { open, box, toggle: () => setOpen(!open), focusButton }
}
