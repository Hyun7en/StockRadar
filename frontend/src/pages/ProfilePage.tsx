import { useState } from 'react'
import { useProfile, useUpdateProfile, type Profile } from '../api/members'
import { buttonClass, Field, Notice } from '../components/form'
import PhoneVerification from '../components/PhoneVerification'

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
