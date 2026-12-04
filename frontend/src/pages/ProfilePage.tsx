import { useState } from 'react'
import { useSearchParams } from 'react-router'
import { useProfile, useStartSocialLink, useUpdateProfile, type Profile } from '../api/members'
import { buttonClass, Field, Notice } from '../components/form'
import { PhoneVerification } from '../components/CodeVerification'

/** 내 정보: 이름과 휴대폰 번호를 바꾼다. 번호를 바꿀 때만 새 번호로 SMS 인증을 받는다 */
export default function ProfilePage() {
  const { data: profile, isPending, error } = useProfile()
  const update = useUpdateProfile()

  return (
    <section className="mx-auto max-w-sm space-y-6">
      <h1 className="text-2xl font-bold">내 정보</h1>
      {isPending && <p className="text-gray-500">불러오는 중…</p>}
      {error && <Notice kind="error">{error.message}</Notice>}
      {profile && (
        // 저장하면 서버 값으로 폼을 새로 그린다 (인증 상태도 초기화)
        <ProfileForm key={`${profile.userName}|${profile.memberPhone}`} profile={profile} update={update} />
      )}
      {profile && <SocialLinks linked={profile.linkedProviders} />}
    </section>
  )
}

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

const providers = [
  { id: 'naver', label: '네이버' },
  { id: 'google', label: '구글' },
  { id: 'discord', label: '디스코드' },
]
const labelOf = (id: string | null) => providers.find((p) => p.id === id)?.label

/** 소셜 계정 연결 (#80). 연결해 두면 그 소셜 계정으로 로그인할 수 있고, 디스코드는 DM 알림도 받는다 */
function SocialLinks({ linked }: { linked: string[] }) {
  const [params] = useSearchParams()
  const start = useStartSocialLink()
  const justLinked = labelOf(params.get('linked'))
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
      {start.error && <Notice kind="error">{start.error.message}</Notice>}
      <ul className="space-y-2">
        {providers.map(({ id, label }) => (
          <li key={id} className="flex items-center justify-between rounded border bg-white px-3 py-2">
            <span>{label}</span>
            {linked.includes(id) ? (
              <span className="text-sm text-green-700">연결됨</span>
            ) : (
              <button type="button" disabled={start.isPending} onClick={() => start.mutate(id)} className={buttonClass}>
                {label} 연결
              </button>
            )}
          </li>
        ))}
      </ul>
      <p className="text-xs text-gray-500">디스코드를 연결하면 재고 알림을 디스코드 DM으로도 받을 수 있습니다.</p>
    </div>
  )
}
