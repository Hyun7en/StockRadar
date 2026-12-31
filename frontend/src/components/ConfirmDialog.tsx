import { useEffect, useId, useRef, type ReactNode, type RefObject } from 'react'
import { buttonClass, outlineButtonClass } from './form'

/** 창의 틀. 열어 둘 때만 그린다. 초점 가두기와 Esc로 닫기는 브라우저의 dialog가 한다 */
export function Dialog({ ref, title, message, locked, onClose, children }: {
  /** 창은 ref.current.close()로 닫는다. 그래야 초점이 눌렀던 버튼으로 돌아간다 */
  ref: RefObject<HTMLDialogElement | null>
  title: string
  message: string
  /** 요청을 보내는 동안 Esc로 닫지 않는다 */
  locked?: boolean
  /** 어떻게 닫아도 불린다 */
  onClose: () => void
  children: ReactNode
}) {
  const titleId = useId()
  const messageId = useId()

  useEffect(() => {
    if (!ref.current!.open) ref.current!.showModal()
  }, [ref])

  return (
    <dialog
      ref={ref}
      aria-labelledby={titleId}
      aria-describedby={messageId}
      onCancel={(e) => locked && e.preventDefault()}
      onClose={onClose}
      className="m-auto w-[calc(100%-2rem)] max-w-100 space-y-2 rounded-xl border bg-page p-6 text-left text-base font-normal whitespace-normal text-ink backdrop:bg-[rgb(8_12_20/0.6)]"
    >
      {/* 창 안에서 다음 물음으로 바뀌면 화면 읽기 프로그램이 읽는다 */}
      <div aria-live="polite" className="space-y-2">
        <h2 id={titleId} className="text-lg font-semibold tracking-tight">
          {title}
        </h2>
        <p id={messageId} className="break-keep text-dim">
          {message}
        </p>
      </div>
      {children}
    </dialog>
  )
}

/** 되묻는 창 */
export default function ConfirmDialog({ title, message, confirmLabel, closeLabel = '취소', onConfirm, onClose }: {
  title: string
  message: string
  confirmLabel: string
  /** 하려는 일이 취소일 때는 다른 말로 */
  closeLabel?: string
  onConfirm: () => void
  /** 취소, Esc, 확인 뒤에 모두 불린다 */
  onClose: () => void
}) {
  const dialog = useRef<HTMLDialogElement>(null)
  return (
    <Dialog ref={dialog} title={title} message={message} onClose={onClose}>
      <div className="flex justify-end gap-2 pt-3">
        <button type="button" className={outlineButtonClass} onClick={() => dialog.current!.close()}>
          {closeLabel}
        </button>
        <button
          type="button"
          className={buttonClass}
          onClick={() => {
            onConfirm()
            dialog.current!.close()
          }}
        >
          {confirmLabel}
        </button>
      </div>
    </Dialog>
  )
}
