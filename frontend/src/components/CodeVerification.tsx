import { useMutation } from '@tanstack/react-query'
import { useId, useState } from 'react'
import { sendEmailCode, sendSmsCode, sendWithdrawalCode, verifyEmailCode, verifySmsCode, verifyWithdrawalCode } from '../api/auth'
import { Field, hintClass, Notice, outlineButtonClass } from './form'

const KINDS = {
  phone: {
    label: '휴대폰 번호',
    input: { type: 'tel', placeholder: '01012345678' },
    send: sendSmsCode,
    verify: verifySmsCode,
    sent: '인증번호를 보냈습니다. 3분 안에 입력해 주세요.',
    done: '휴대폰 인증이 완료되었습니다.',
  },
  email: {
    label: '이메일',
    input: { type: 'email', autoComplete: 'username' },
    send: sendEmailCode,
    verify: verifyEmailCode,
    sent: '인증번호를 메일로 보냈습니다. 10분 안에 입력해 주세요.',
    done: '이메일 인증이 완료되었습니다.',
  },
  /** 로그인한 회원의 이메일로 보내므로 주소를 쓰는 칸이 없다 (#366) */
  withdrawal: {
    label: '본인',
    input: null,
    send: sendWithdrawalCode,
    verify: (_: string, code: string) => verifyWithdrawalCode(code),
    sent: '가입한 이메일로 인증번호를 보냈습니다. 10분 안에 입력해 주세요.',
    done: '본인 확인을 마쳤습니다.',
  },
}

type Props = {
  value: string
  onChange?: (value: string) => void
  verified: boolean
  onVerified: () => void
  /** 인증번호 발송·확인에 성공할 때마다 (이전 안내 지우기 등) */
  onProgress?: () => void
  needed?: boolean
  required?: boolean
  /** 번호·이메일 칸 아래의 안내 */
  hint?: string
}

/**
 * 휴대폰 번호·이메일 + 인증번호 확인(입력 → 인증번호 발송 → 확인).
 * 중간 단계라 버튼은 테두리로 두고, 파란 버튼은 화면의 마지막 동작(가입하기 등)에 남긴다 (ADR 0025).
 * 서버는 인증한 값과 저장할 값을 대조하므로, 인증 뒤에는 값을 바꿀 수 없게 막는다.
 * needed=false면(번호를 그대로 두는 경우 등) 인증 버튼 없이 입력 칸만 보여 준다.
 */
export default function CodeVerification({
  kind,
  value,
  onChange,
  verified,
  onVerified,
  onProgress,
  needed = true,
  required = false,
  hint,
}: Props & { kind: keyof typeof KINDS }) {
  const k = KINDS[kind]
  const hintId = useId()
  const [code, setCode] = useState('')
  const [sent, setSent] = useState(false)
  const send = useMutation({ mutationFn: () => k.send(value), onSuccess: () => onProgress?.() })
  const verify = useMutation({ mutationFn: () => k.verify(value, code) })
  const showCode = needed && sent && !verified
  const error = verify.error ?? send.error

  // 응답을 기다리는 사이에 번호를 바꾸면 reset()으로 아래 두 onSuccess는 불리지 않는다.
  // useMutation에 두면 불려서, 바꾼 번호에 인증번호 칸이 열리거나 바꾼 번호가 인증된 것으로 잠긴다 (#296)
  const onSend = () => {
    verify.reset()
    send.mutate(undefined, {
      onSuccess: () => {
        setSent(true)
        setCode('')
      },
    })
  }
  const onVerify = () =>
    verify.mutate(undefined, {
      onSuccess: () => {
        onVerified()
        onProgress?.()
      },
    })

  return (
    <div role="group" aria-label={`${k.label} 인증`} className="space-y-2.5">
      <div className="space-y-1">
        <div className="flex items-end gap-2">
          {k.input && (
            <div className="min-w-0 flex-1">
              <Field
                label={k.label}
                {...k.input}
                required={required}
                disabled={verified}
                aria-describedby={hint && hintId}
                value={value}
                onChange={(e) => {
                  setSent(false)
                  send.reset()
                  verify.reset()
                  onChange?.(e.target.value)
                }}
              />
            </div>
          )}
          {needed && (k.input || !verified) && (
            <button type="button" disabled={verified || !value || send.isPending || verify.isPending} onClick={onSend} className={`${outlineButtonClass} min-w-28 px-3.5!`}>
              {sent ? '다시 받기' : '인증번호 받기'}
            </button>
          )}
        </div>
        {hint && (
          <p id={hintId} className={`break-keep ${hintClass}`}>
            {hint}
          </p>
        )}
      </div>
      {showCode && (
        <div className="flex items-end gap-2">
          <div className="min-w-0 flex-1">
            <Field label="인증번호" placeholder="6자리" inputMode="numeric" maxLength={6} value={code} onChange={(e) => setCode(e.target.value)} />
          </div>
          <button type="button" disabled={!code || verify.isPending} onClick={onVerify} className={`${outlineButtonClass} px-3.5!`}>
            확인
          </button>
        </div>
      )}
      {showCode && !error && (
        <p role="status" className="text-sm break-keep text-dim">
          {send.isPending ? '인증번호를 다시 보내고 있습니다.' : k.sent}
        </p>
      )}
      {verified && (
        <p role="status" className="text-sm font-semibold text-accent">
          {k.done}
        </p>
      )}
      {error && !verified && <Notice kind="error">{error.message}</Notice>}
    </div>
  )
}

/** 기존 화면(가입·아이디 찾기·내 정보)이 쓰는 휴대폰 인증 */
export function PhoneVerification({ phone, onPhoneChange, ...rest }: Omit<Props, 'value' | 'onChange'> & { phone: string; onPhoneChange: (phone: string) => void }) {
  return <CodeVerification kind="phone" value={phone} onChange={onPhoneChange} {...rest} />
}
