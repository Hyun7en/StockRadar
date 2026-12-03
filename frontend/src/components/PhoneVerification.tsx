import { useMutation } from '@tanstack/react-query'
import { useState } from 'react'
import { sendSmsCode, verifySmsCode } from '../api/auth'
import { buttonClass, Field, Notice } from './form'

/**
 * 휴대폰 번호 + SMS 인증(번호 → 인증번호 발송 → 확인).
 * 서버는 인증한 번호와 저장할 번호를 대조하므로, 인증 뒤에는 번호를 바꿀 수 없게 막는다.
 * needed=false면(번호를 그대로 두는 경우 등) 인증 버튼 없이 번호 칸만 보여 준다.
 */
export default function PhoneVerification({
  phone,
  onPhoneChange,
  verified,
  onVerified,
  onProgress,
  needed = true,
  required = false,
}: {
  phone: string
  onPhoneChange: (phone: string) => void
  verified: boolean
  onVerified: () => void
  /** 인증번호 발송·확인에 성공할 때마다 (이전 안내 지우기 등) */
  onProgress?: () => void
  needed?: boolean
  required?: boolean
}) {
  const [code, setCode] = useState('')
  const send = useMutation({ mutationFn: () => sendSmsCode(phone), onSuccess: () => onProgress?.() })
  const verify = useMutation({
    mutationFn: () => verifySmsCode(phone, code),
    onSuccess: () => {
      onVerified()
      onProgress?.()
    },
  })
  const showCode = needed && send.isSuccess && !verified

  return (
    <div className="space-y-2 rounded border bg-white p-3">
      <div className="flex items-end gap-2">
        <div className="flex-1">
          <Field
            label="휴대폰 번호"
            type="tel"
            placeholder="01012345678"
            required={required}
            disabled={verified}
            value={phone}
            onChange={(e) => {
              send.reset()
              verify.reset()
              onPhoneChange(e.target.value)
            }}
          />
        </div>
        {needed && (
          <button type="button" disabled={verified || !phone || send.isPending} onClick={() => send.mutate()} className={buttonClass}>
            인증번호 받기
          </button>
        )}
      </div>
      {showCode && (
        <div className="flex items-end gap-2">
          <div className="flex-1">
            <Field label="인증번호" inputMode="numeric" maxLength={6} value={code} onChange={(e) => setCode(e.target.value)} />
          </div>
          <button type="button" disabled={!code || verify.isPending} onClick={() => verify.mutate()} className={buttonClass}>
            확인
          </button>
        </div>
      )}
      {showCode && !verify.error && <Notice kind="success">인증번호를 보냈습니다. 3분 안에 입력해 주세요.</Notice>}
      {verified && <Notice kind="success">휴대폰 인증이 완료되었습니다.</Notice>}
      {send.error && <Notice kind="error">{send.error.message}</Notice>}
      {verify.error && !verified && <Notice kind="error">{verify.error.message}</Notice>}
    </div>
  )
}
