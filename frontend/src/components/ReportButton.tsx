import { useEffect, useId, useRef, useState, type ReactNode } from 'react'
import type { WriteKind } from '../api/boards'
import { ApiError } from '../api/client'
import { REASON_NAMES, REASONS, sendReport, type ReportReason } from '../api/reports'
import { Dialog } from './ConfirmDialog'
import { buttonClass, inputClass, labelClass, Notice, outlineButtonClass } from './form'

type Props = {
  kind: WriteKind
  id: number
  what: '글' | '댓글' | '답글'
  /** 그사이 지워져 없으면(404) 창을 닫고 부른다 */
  onGone: () => void
}

/** 신고 버튼과 신고 창 (#265). 비회원도 신고한다 */
export default function ReportButton({ className, label, children, ...props }: Props & { className: string; label?: string; children: ReactNode }) {
  const [open, setOpen] = useState(false)
  return (
    <>
      <button type="button" aria-haspopup="dialog" aria-label={label} className={className} onClick={() => setOpen(true)}>
        {children}
      </button>
      {open && <ReportDialog {...props} onClose={() => setOpen(false)} />}
    </>
  )
}

/** 어느 칸이 틀렸는지. form은 서버가 거절한 이유 */
type Problem = { at: 'reason' | 'email' | 'form'; message: string }

function ReportDialog({ kind, id, what, onGone, onClose }: Props & { onClose: () => void }) {
  const [reason, setReason] = useState<ReportReason>()
  const [detail, setDetail] = useState('')
  const [email, setEmail] = useState('')
  const [problem, setProblem] = useState<Problem>()
  const [step, setStep] = useState<'write' | 'sending' | 'sent'>('write')
  const dialog = useRef<HTMLDialogElement>(null)
  const firstReason = useRef<HTMLInputElement>(null)
  const emailInput = useRef<HTMLInputElement>(null)
  const submitButton = useRef<HTMLButtonElement>(null)
  const errorId = useId()
  const hintId = useId()
  const close = () => dialog.current!.close()

  // 보내는 동안 잠긴 버튼은 커서를 잃으므로, 거절되면 되돌린다
  useEffect(() => {
    if (problem?.at === 'form') submitButton.current!.focus()
  }, [problem])

  const submit = async () => {
    if (!reason) {
      setProblem({ at: 'reason', message: '신고 이유를 골라 주세요.' })
      return firstReason.current!.focus()
    }
    if (!emailInput.current!.validity.valid) {
      setProblem({ at: 'email', message: '이메일 주소를 확인해 주세요.' })
      return emailInput.current!.focus()
    }
    setProblem(undefined)
    setStep('sending')
    try {
      await sendReport(kind, id, { reason, detail: detail.trim() || null, email: email.trim() || null })
      setStep('sent')
    } catch (e) {
      if (e instanceof ApiError && e.status === 404) {
        close()
        return onGone()
      }
      setStep('write')
      setProblem({ at: 'form', message: (e as Error).message })
    }
  }

  const error = (at: Problem['at']) =>
    problem?.at === at && (
      <div id={`${errorId}-${at}`}>
        <Notice kind="error">{problem.message}</Notice>
      </div>
    )
  const sent = step === 'sent'
  return (
    <Dialog
      ref={dialog}
      title={`${what} 신고`}
      message={sent ? '신고를 접수했습니다. 관리자가 확인한 뒤 처리합니다.' : '이유를 골라 주세요.'}
      locked={step === 'sending'}
      onClose={onClose}
    >
      {sent ? (
        <Done onClose={close} />
      ) : (
        <form
          noValidate
          onSubmit={(e) => {
            e.preventDefault()
            submit()
          }}
          className="space-y-4"
        >
          <fieldset role="radiogroup" aria-invalid={problem?.at === 'reason'} aria-describedby={problem?.at === 'reason' ? `${errorId}-reason` : undefined}>
            <legend className="sr-only">신고 이유</legend>
            {REASONS.map((value, i) => (
              <label key={value} className="flex min-h-11 cursor-pointer items-center gap-3">
                <input
                  ref={i === 0 ? firstReason : undefined}
                  type="radio"
                  name="reason"
                  className="size-5 shrink-0"
                  checked={reason === value}
                  onChange={() => {
                    setReason(value)
                    setProblem(undefined)
                  }}
                />
                {REASON_NAMES[value]}
              </label>
            ))}
            {error('reason')}
          </fieldset>
          <label className="block space-y-1">
            <span className={labelClass}>자세한 내용 (선택)</span>
            <textarea rows={3} maxLength={500} value={detail} onChange={(e) => setDetail(e.target.value)} className={`${inputClass} block w-full`} />
          </label>
          <div className="space-y-1">
            <label className="block space-y-1">
              <span className={labelClass}>결과를 받을 이메일 (선택)</span>
              <input
                ref={emailInput}
                type="email"
                autoComplete="email"
                maxLength={100}
                aria-invalid={problem?.at === 'email'}
                aria-describedby={problem?.at === 'email' ? `${errorId}-email ${hintId}` : hintId}
                value={email}
                onChange={(e) => {
                  setEmail(e.target.value)
                  setProblem(undefined)
                }}
                className={`${inputClass} w-full`}
              />
            </label>
            {error('email')}
            <p id={hintId} className="text-sm break-keep text-dim">
              결과를 알려 드리는 데만 쓰고, 보낸 뒤 지웁니다.
            </p>
          </div>
          {error('form')}
          <div className="flex justify-end gap-2">
            <button type="button" disabled={step === 'sending'} className={outlineButtonClass} onClick={close}>
              취소
            </button>
            <button ref={submitButton} type="submit" disabled={step === 'sending'} className={buttonClass}>
              신고하기
            </button>
          </div>
        </form>
      )}
    </Dialog>
  )
}

/** 접수한 뒤. 누른 버튼이 사라졌으므로 커서를 확인에 둔다 */
function Done({ onClose }: { onClose: () => void }) {
  const button = useRef<HTMLButtonElement>(null)
  useEffect(() => button.current!.focus(), [])
  return (
    <div className="flex justify-end pt-3">
      <button ref={button} type="button" className={buttonClass} onClick={onClose}>
        확인
      </button>
    </div>
  )
}
