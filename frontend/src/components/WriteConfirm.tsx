import { useEffect, useId, useRef, useState, type ReactNode, type Ref } from 'react'
import { Link, useNavigate } from 'react-router'
import { usePasswordCheck, type WriteKind } from '../api/boards'
import { ApiError, isLoginNeeded, isPasswordMismatch } from '../api/client'
import { useProfile } from '../api/members'
import { holdPassword } from '../heldPassword'
import { Dialog } from './ConfirmDialog'
import { PasswordField } from './AccountFields'
import { buttonClass, Notice, outlineButtonClass, solidDangerButtonClass, textButtonClass } from './form'

/*
 * 글·댓글·답글을 고치거나 지우기 전의 확인 (#261).
 * 비밀번호를 먼저 묻고, 지울 때는 "정말 지울까요?"를 한 번 더 묻는다. 서버는 고치거나 지울 때 비밀번호를 다시 확인한다.
 * 회원이 자기 글이나 댓글을 고칠 때는 내 정보에서 켜 둔 때만 묻는다 (#364).
 */

type What = '글' | '댓글' | '답글' | '뉴스'

/** 글이나 댓글 하나. 그사이 지워져 없으면(404) onGone을 부른다 */
type Target = { kind: WriteKind; id: number; onGone: () => void }

/**
 * 묻는 비밀번호.
 * guest: 비회원이 쓸 때 정한 것. 누가 지우든(소셜 회원도) 항상 묻는다 (#230)
 * account: 작성자의 계정 비밀번호
 */
type PasswordKind = 'guest' | 'account'

/** 무엇을 넣어야 하는지. 뒤에 할 일을 붙여 쓴다 */
export const ASK: Record<PasswordKind, string> = { guest: '쓸 때 정한 비밀번호', account: '로그인할 때 쓰는 비밀번호' }

/** usePasswordCheck의 함수 */
type PasswordCheck = (password: string) => Promise<void>

/** 비밀번호를 넣고 맞는지 확인하는 칸. 틀리면 칸 아래에 이유를 보여 주고 커서를 둔다 */
export function PasswordForm({ check, onGone, ask, submitLabel, firstError, onChecked, onCancel }: {
  check: PasswordCheck
  onGone: () => void
  ask: PasswordKind
  submitLabel: string
  firstError?: string
  onChecked: (password: string) => void
  /** 취소를 누르거나, 지워졌거나 로그인이 끝나 더 물을 수 없을 때 */
  onCancel: () => void
}) {
  const [password, setPassword] = useState('')
  const [checking, setChecking] = useState(false)
  const [error, setError] = useState(firstError)
  const input = useRef<HTMLInputElement>(null)
  const shown = useRef(false)
  const errorId = useId()

  useEffect(() => {
    shown.current = true
    input.current!.focus()
    return () => {
      shown.current = false
    }
  }, [])

  const fail = (message: string) => {
    setError(message)
    input.current!.focus()
    input.current!.select()
  }
  const submit = async () => {
    if (!password) return fail('비밀번호를 넣어 주세요.')
    setChecking(true)
    try {
      await check(password)
      if (shown.current) onChecked(password) // 답을 기다리는 동안 닫았으면 이어 가지 않는다
    } catch (e) {
      if (!shown.current) return
      setChecking(false)
      if (!isGone(e) && !isLoginNeeded(e)) return fail((e as Error).message)
      onCancel()
      if (isGone(e)) onGone()
    }
  }

  return (
    <form
      noValidate
      onSubmit={(e) => {
        e.preventDefault()
        submit()
      }}
      className="space-y-2 pt-2"
    >
      <PasswordField
        ref={input}
        label="비밀번호"
        // 비회원 글·댓글 비밀번호에 브라우저가 계정 비밀번호를 채우지 않게
        autoComplete={ask === 'guest' ? 'new-password' : 'current-password'}
        aria-invalid={!!error}
        aria-describedby={error && errorId}
        value={password}
        onChange={(e) => {
          setPassword(e.target.value)
          setError(undefined)
        }}
      />
      {error && (
        <div id={errorId}>
          <Notice kind="error">{error}</Notice>
        </div>
      )}
      <div className="flex justify-end gap-2 pt-2">
        <button type="button" className={outlineButtonClass} onClick={onCancel}>
          취소
        </button>
        <button type="submit" disabled={checking} className={buttonClass}>
          {submitLabel}
        </button>
      </div>
    </form>
  )
}

/*
 * 그사이 지워졌거나 로그인이 끝났으면 더 물어도 소용없어 창을 닫는다. 로그인 안내(#226)는 화면 위에 있어 창을 닫아야 누를 수 있다.
 * 창이 열려 있으면 브라우저가 창 밖으로 커서를 옮기지 못하게 하므로, 화면을 바꾸는 일은 창을 닫은 뒤에 한다
 */
const isGone = (error: unknown) => error instanceof ApiError && error.status === 404

/**
 * 고칠 때 물을 비밀번호. 비회원 것은 늘 묻고, 내 것은 내 정보에서 켜 둔 때만 묻는다 (#364). null이면 묻지 않는다.
 * 설정을 아직 못 받았으면 묻지 않고 판단은 서버에 맡긴다
 */
function useEditAsk(guest: boolean): PasswordKind | null {
  const { data: profile } = useProfile({ enabled: !guest })
  if (guest) return 'guest'
  return profile?.confirmWrites ? 'account' : null
}

type EditProps = {
  /** 비회원이 쓴 것인지. 아니면 내가 쓴 것이다 */
  guest: boolean
  what: What
  buttonRef?: Ref<HTMLButtonElement>
  /** 맞은 비밀번호. 묻지 않았으면 null */
  onChecked: (password: string | null) => void
}

/** 수정 버튼. 물어야 하면 비밀번호가 맞아야 고친다 */
export function EditButton({ kind, id, guest, what, buttonRef, onGone, onChecked }: Target & EditProps) {
  const ask = useEditAsk(guest)
  const check = usePasswordCheck(kind, id)
  const [open, setOpen] = useState(false)
  const dialog = useRef<HTMLDialogElement>(null)
  return (
    <>
      <button
        ref={buttonRef}
        type="button"
        aria-haspopup={ask ? 'dialog' : undefined}
        className={textButtonClass}
        onClick={() => (ask ? setOpen(true) : onChecked(null))}
      >
        수정
      </button>
      {open && ask && (
        <Dialog ref={dialog} title={`${what} 수정`} message={`${ASK[ask]}를 넣으면 고칠 수 있습니다.`} onClose={() => setOpen(false)}>
          <PasswordForm
            check={check}
            onGone={onGone}
            ask={ask}
            submitLabel="수정하기"
            onChecked={onChecked}
            onCancel={() => dialog.current?.close()}
          />
        </Dialog>
      )}
    </>
  )
}

/** 글의 수정. 물을 것이 없으면 새 탭으로도 열 수 있는 링크다. state는 수정 화면이 돌아갈 곳을 안다 */
export function EditBoard({ boardId, guest, state, onGone }: { boardId: number; guest: boolean; state: unknown; onGone: () => void }) {
  const ask = useEditAsk(guest)
  const navigate = useNavigate()
  const path = `/boards/${boardId}/edit`
  if (!ask) {
    return (
      <Link to={path} state={state} className={textButtonClass}>
        수정
      </Link>
    )
  }
  return (
    <EditButton
      kind="boards"
      id={boardId}
      guest={guest}
      what="글"
      onGone={onGone}
      onChecked={(password) => {
        if (password !== null) holdPassword(boardId, password)
        navigate(path, { state })
      }}
    />
  )
}

type DeleteProps = {
  what: What
  /** 관리자가 지우면 신고 관리에서 되살릴 수 있다 (#353) */
  restorable?: boolean
  onGone: () => void
  remove: (password: string | null) => Promise<unknown>
  /** 지우고 창을 닫은 뒤의 알림과 화면 이동 */
  onRemoved: () => void
}

type ButtonProps = { label?: ReactNode; className?: string; disabled?: boolean }

/** 삭제 버튼과 확인 창. ask가 null이면 비밀번호 없이 한 번만 묻는다 (관리자) */
export function DeleteButton({ kind, id, ask, ...props }: Target & DeleteProps & ButtonProps & { ask: PasswordKind | null }) {
  const check = usePasswordCheck(kind, id)
  // 소셜 로그인으로만 가입해 비밀번호가 없는 회원에게는 묻지 않는다 (#168). 못 받았으면 묻고, 판단은 서버에 맡긴다
  const { data: profile, isPending } = useProfile({ enabled: ask === 'account' })
  return (
    <ConfirmedDeleteButton
      {...props}
      restorable={ask === null}
      check={check}
      ask={ask === 'account' && profile?.hasPassword === false ? null : ask}
      ready={ask !== 'account' || !isPending}
    />
  )
}

const notAsked: PasswordCheck = async () => {}

/** 비밀번호가 없는 것(뉴스)의 삭제 버튼과 확인 창 (#271) */
export function PlainDeleteButton(props: DeleteProps & ButtonProps) {
  return <ConfirmedDeleteButton {...props} ask={null} check={notAsked} ready />
}

function ConfirmedDeleteButton({ label = '삭제', className = textButtonClass, disabled = false, ready, ...props }: DeleteProps &
  ButtonProps & { ask: PasswordKind | null; check: PasswordCheck; ready: boolean }) {
  const [open, setOpen] = useState(false)
  return (
    <>
      {/* 창이 열려 있는 동안 잠그면 창을 닫을 때 초점이 이 버튼으로 돌아오지 못한다 */}
      <button type="button" aria-haspopup="dialog" disabled={disabled && !open} className={className} onClick={() => setOpen(true)}>
        {label}
      </button>
      {open && ready && <DeleteDialog {...props} onClose={() => setOpen(false)} />}
    </>
  )
}

/** 비밀번호를 물을지(password), 정말 지울지 물을지(sure). 틀린 비밀번호로 삭제가 거절되면 다시 앞으로 간다 */
type Step = { at: 'password'; ask: PasswordKind; error?: string } | { at: 'sure'; password: string | null }

function DeleteDialog({ what, restorable, ask, check, onGone, remove, onRemoved, onClose }: DeleteProps & {
  ask: PasswordKind | null
  check: PasswordCheck
  onClose: () => void
}) {
  const [step, setStep] = useState<Step>(ask ? { at: 'password', ask } : { at: 'sure', password: null })
  const [removing, setRemoving] = useState(false)
  const [error, setError] = useState<string>()
  const dialog = useRef<HTMLDialogElement>(null)
  const close = () => dialog.current?.close() // 지운 댓글이 목록에서 먼저 사라졌으면 창도 이미 없다

  const onRemove = async (password: string | null) => {
    setError(undefined)
    setRemoving(true)
    try {
      await remove(password)
    } catch (e) {
      setRemoving(false)
      if (isGone(e) || isLoginNeeded(e)) {
        close()
        if (isGone(e)) onGone()
      } else if (isPasswordMismatch(e)) setStep({ at: 'password', ask: ask ?? 'account', error: (e as Error).message })
      else setError((e as Error).message)
      return
    }
    close()
    onRemoved()
  }

  const [title, message] =
    step.at === 'password'
      ? [`${what} 삭제`, `${ASK[step.ask]}를 넣어 주세요.`]
      : step.password === null
        ? [`${what} 삭제`, `이 ${what}${what === '뉴스' ? '를' : '을'} 지울까요? ${restorable ? '신고 관리의 처리 완료에서 되살릴 수 있습니다.' : '되돌릴 수 없습니다.'}`]
        : ['정말 지울까요?', `지운 ${what}은 되돌릴 수 없습니다.`]
  return (
    <Dialog ref={dialog} title={title} message={message} locked={removing} onClose={onClose}>
      {step.at === 'password' ? (
        <PasswordForm
          check={check}
          onGone={onGone}
          ask={step.ask}
          submitLabel="다음"
          firstError={step.error}
          onChecked={(password) => setStep({ at: 'sure', password })}
          onCancel={close}
        />
      ) : (
        <div className="space-y-2">
          {error && <Notice kind="error">{error}</Notice>}
          <SureButtons removing={removing} onCancel={close} onRemove={() => onRemove(step.password)} />
        </div>
      )}
    </Dialog>
  )
}

/** 커서를 취소에 둔다. 비밀번호 칸에서 Enter를 이어서 눌러도 지워지지 않는다 */
function SureButtons({ removing, onCancel, onRemove }: { removing: boolean; onCancel: () => void; onRemove: () => void }) {
  const cancel = useRef<HTMLButtonElement>(null)
  useEffect(() => {
    if (!removing) cancel.current!.focus()
  }, [removing])
  return (
    <div className="flex justify-end gap-2 pt-3">
      <button ref={cancel} type="button" disabled={removing} className={outlineButtonClass} onClick={onCancel}>
        취소
      </button>
      <button type="button" disabled={removing} className={solidDangerButtonClass} onClick={onRemove}>
        지우기
      </button>
    </div>
  )
}
