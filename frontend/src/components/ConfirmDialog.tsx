import { useEffect, useId, useRef } from 'react'
import { buttonClass, outlineButtonClass } from './form'

/** 되묻는 창. 열어 둘 때만 그린다. 초점 가두기와 Esc로 닫기는 브라우저의 dialog가 한다 */
export default function ConfirmDialog({ title, message, confirmLabel, onConfirm, onClose }: {
  title: string
  message: string
  confirmLabel: string
  onConfirm: () => void
  /** 취소, Esc, 확인 뒤에 모두 불린다 */
  onClose: () => void
}) {
  const dialog = useRef<HTMLDialogElement>(null)
  const titleId = useId()

  useEffect(() => {
    if (!dialog.current!.open) dialog.current!.showModal()
  }, [])

  return (
    <dialog
      ref={dialog}
      aria-labelledby={titleId}
      onClose={onClose}
      className="m-auto w-[calc(100%-2rem)] max-w-sm space-y-2 rounded-xl border bg-page p-6 text-left text-base font-normal whitespace-normal text-ink"
    >
      <h2 id={titleId} className="text-lg font-semibold tracking-tight">
        {title}
      </h2>
      <p className="break-keep text-dim">{message}</p>
      <div className="flex justify-end gap-2 pt-3">
        {/* 창을 닫아야 초점이 눌렀던 버튼으로 돌아간다 */}
        <button type="button" className={outlineButtonClass} onClick={() => dialog.current!.close()}>
          취소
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
    </dialog>
  )
}
