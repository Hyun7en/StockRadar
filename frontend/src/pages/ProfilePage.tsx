import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import {
  useChangePassword,
  useProfile,
  useStartSocialLink,
  useUnlinkSocial,
  useUpdateProfile,
  type Profile,
} from '../api/members'
import { buttonClass, Field, Notice, passwordHint } from '../components/form'
import { PhoneVerification } from '../components/CodeVerification'
import { isProviderHidden } from '../demo'

const smallButton = 'rounded border bg-white px-3 py-1 text-sm hover:bg-gray-50 disabled:opacity-50'

/** 내 정보: 이름·휴대폰 번호·비밀번호를 바꾸고 소셜 계정을 연결하거나 해제한다 */
export default function ProfilePage() {
  const { data: profile, isPending, error } = useProfile()
  const update = useUpdateProfile()

  return (
    <section className="mx-auto max-w-sm space-y-6 break-keep">
      <h1 className="text-2xl font-bold">내 정보</h1>
      {isPending && <p className="text-gray-500">불러오는 중…</p>}
      {error && <Notice kind="error">{error.message}</Notice>}
      {profile && (
        // 저장하면 서버 값으로 폼을 새로 그린다 (인증 상태도 초기화)
        <ProfileForm key={`${profile.userName}|${profile.memberPhone}`} profile={profile} update={update} />
      )}
      {profile && <PasswordSection profile={profile} />}
      {profile && <SocialLinks linked={profile.linkedProviders} hasPassword={profile.hasPassword} />}
      <p className="border-t pt-6 text-right text-sm">
        <Link to="/profile/withdraw" className="text-gray-500 hover:underline">
          회원 탈퇴
        </Link>
      </p>
    </section>
  )
}

/** 이름과 휴대폰 번호. 번호를 바꿀 때만 새 번호로 SMS 인증을 받는다 */
function ProfileForm({ profile, update }: { profile: Profile; update: ReturnType<typeof useUpdateProfile> }) {
  const [userName, setUserName] = useState(profile.userName)
  const [phone, setPhone] = useState(profile.memberPhone ?? '')
  const [verified, setVerified] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)
  const phoneChanged = phone.trim() !== '' && phone.trim() !== (profile.memberPhone ?? '')

  const edited = () => {
    update.reset()
    setFormError(null)
  }

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault()
        if (phoneChanged && !verified) {
          setFormError('바꾼 휴대폰 번호를 먼저 인증해 주세요.')
          return
        }
        update.mutate({ userName: userName.trim(), memberPhone: phone.trim() })
      }}
      className="space-y-4"
    >
      <Field label="이메일" value={profile.memberId} disabled />
      <Field
        label="이름"
        required
        maxLength={50}
        value={userName}
        onChange={(e) => {
          edited()
          setUserName(e.target.value)
        }}
      />
      <PhoneVerification
        phone={phone}
        onPhoneChange={(next) => {
          edited()
          setPhone(next)
        }}
        verified={verified}
        onVerified={() => setVerified(true)}
        onProgress={() => setFormError(null)}
        needed={phoneChanged}
      />
      <p className="text-xs text-gray-500">재고 알림 문자는 이 번호로 갑니다. 비우면 번호를 지웁니다.</p>
      {(formError || update.error) && <Notice kind="error">{formError ?? update.error?.message}</Notice>}
      {update.isSuccess && <Notice kind="success">회원정보를 수정했습니다.</Notice>}
      <button type="submit" disabled={update.isPending} className={`${buttonClass} w-full`}>
        저장
      </button>
    </form>
  )
}

/** 비밀번호 변경 (#166). 소셜 로그인으로만 가입한 회원은 비밀번호가 없어 재설정 메일로 만든다 */
function PasswordSection({ profile }: { profile: Profile }) {
  const [open, setOpen] = useState(false)
  const change = useChangePassword()

  return (
    <div className="space-y-3 border-t pt-6">
      <div className="flex items-center justify-between">
        <h2 className="text-lg font-semibold">비밀번호</h2>
        {profile.hasPassword && !open && (
          <button
            type="button"
            className={smallButton}
            onClick={() => {
              change.reset()
              setOpen(true)
            }}
          >
            비밀번호 변경
          </button>
        )}
      </div>
      {!profile.hasPassword && (
        <p className="text-sm text-gray-600">
          {/* 마지막 소셜 계정은 해제할 수 없으므로, 비밀번호도 소셜 계정도 없으면 체험 계정이다 (#196) */}
          {profile.linkedProviders.length > 0
            ? '소셜 로그인으로 가입해 비밀번호가 없습니다.'
            : '체험 계정이라 비밀번호가 없고, 만든 지 하루가 지나면 지워집니다. 아래에서 소셜 계정을 연결하면 계속 쓸 수 있습니다.'}
          {/* 이메일을 받지 못한 소셜 계정은 아이디가 이메일이 아니라 메일을 받을 수 없다 (ADR 0011) */}
          {profile.memberId.includes('@') && (
            <>
              {' '}
              <Link to="/password-reset" className="text-blue-600 hover:underline">
                재설정 메일
              </Link>
              을 받으면 만들 수 있습니다.
            </>
          )}
        </p>
      )}
      {open && <PasswordForm change={change} onClose={() => setOpen(false)} />}
      {change.isSuccess && <Notice kind="success">비밀번호를 바꿨습니다. 다른 기기는 모두 로그아웃됐습니다.</Notice>}
    </div>
  )
}

function PasswordForm({ change, onClose }: { change: ReturnType<typeof useChangePassword>; onClose: () => void }) {
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')
  const [formError, setFormError] = useState<string | null>(null)

  return (
    <form
      aria-label="비밀번호 변경"
      onSubmit={(e) => {
        e.preventDefault()
        if (next !== confirm) {
          setFormError('새 비밀번호가 서로 다릅니다.')
          return
        }
        setFormError(null)
        change.mutate({ currentPassword: current, newPassword: next }, { onSuccess: onClose })
      }}
      className="space-y-4"
    >
      <Field label="현재 비밀번호" type="password" autoComplete="current-password" required autoFocus value={current} onChange={(e) => setCurrent(e.target.value)} />
      <Field label="새 비밀번호" type="password" autoComplete="new-password" required maxLength={72} value={next} onChange={(e) => setNext(e.target.value)} />
      <p className="text-xs text-gray-500">{passwordHint}</p>
      <Field label="새 비밀번호 확인" type="password" autoComplete="new-password" required value={confirm} onChange={(e) => setConfirm(e.target.value)} />
      {(formError || change.error) && <Notice kind="error">{formError ?? change.error?.message}</Notice>}
      <div className="flex gap-2">
        <button type="submit" disabled={change.isPending} className={`${buttonClass} flex-1`}>
          바꾸기
        </button>
        <button type="button" className="rounded border bg-white px-4 py-2 hover:bg-gray-50" onClick={onClose}>
          취소
        </button>
      </div>
    </form>
  )
}

const providers = [
  { id: 'naver', label: '네이버' },
  { id: 'google', label: '구글' },
  { id: 'discord', label: '디스코드' },
]
const labelOf = (id: string | null) => providers.find((p) => p.id === id)?.label

/** 소셜 계정 연결 (#80). 연결해 두면 그 소셜 계정으로 로그인할 수 있고, 디스코드는 DM 알림도 받는다 */
function SocialLinks({ linked, hasPassword }: { linked: string[]; hasPassword: boolean }) {
  const [params] = useSearchParams()
  const start = useStartSocialLink()
  const unlink = useUnlinkSocial()
  // 주소에 남은 결과라, 그 뒤에 해제했으면 보여 주지 않는다
  const justLinked = linked.includes(params.get('linked') ?? '') && labelOf(params.get('linked'))
  // 비밀번호가 없으면 마지막 소셜 계정이 유일한 로그인 방법이다 (서버도 막는다)
  const canUnlink = hasPassword || linked.length > 1
  const linkError = params.get('link_error')

  return (
    <div className="space-y-3 border-t pt-6">
      <h2 className="text-lg font-semibold">소셜 계정 연결</h2>
      {justLinked && <Notice kind="success">{justLinked} 계정을 연결했습니다.</Notice>}
      {linkError && (
        <Notice kind="error">
          {linkError === 'already_linked'
            ? '이 소셜 계정은 이미 다른 회원에 연결되어 있습니다.'
            : '소셜 계정을 연결하지 못했습니다. 다시 시도해 주세요.'}
        </Notice>
      )}
      {(start.error ?? unlink.error) && <Notice kind="error">{(start.error ?? unlink.error)?.message}</Notice>}
      {unlink.isSuccess && <Notice kind="success">{labelOf(unlink.variables)} 계정 연결을 해제했습니다.</Notice>}
      <ul className="space-y-2">
        {providers.filter(({ id }) => !isProviderHidden(id)).map(({ id, label }) => (
          <li key={id} className="flex items-center justify-between rounded border bg-white px-3 py-2">
            <span>{label}</span>
            {linked.includes(id) ? (
              <span className="flex items-center gap-3">
                <span className="text-sm text-green-700">연결됨</span>
                {canUnlink && (
                  <button
                    type="button"
                    disabled={unlink.isPending}
                    onClick={() => unlink.mutate(id)}
                    aria-label={`${label} 연결 해제`}
                    className={smallButton}
                  >
                    해제
                  </button>
                )}
              </span>
            ) : (
              <button type="button" disabled={start.isPending} onClick={() => start.mutate(id)} className={buttonClass}>
                {label} 연결
              </button>
            )}
          </li>
        ))}
      </ul>
      <p className="text-xs text-gray-500">
        디스코드를 연결하면 재고 알림을 디스코드 DM으로도 받을 수 있습니다.
        {!canUnlink && linked.length > 0 && ' 비밀번호가 없어 마지막 소셜 계정은 해제할 수 없습니다.'}
      </p>
    </div>
  )
}
