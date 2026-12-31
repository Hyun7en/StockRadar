import { useState, type FormEvent, type ReactNode } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { useLogoutAll } from '../api/auth'
import { formatDay } from '../api/boards'
import {
  useChangePassword,
  useProfile,
  useStartSocialLink,
  useUnlinkSocial,
  useUpdateProfile,
  type Profile,
} from '../api/members'
import { PasswordConfirmField, PasswordField } from '../components/AccountFields'
import {
  buttonClass,
  Field,
  linkClass,
  NicknameField,
  Notice,
  outlineButtonClass,
  passwordHint,
} from '../components/form'
import ConfirmDialog from '../components/ConfirmDialog'
import { LoadError } from '../components/Guide'
import { PhoneVerification } from '../components/CodeVerification'
import { isDemo } from '../demo'
import { ro } from '../josa'

/** 회원 정보: 닉네임·휴대폰 번호·비밀번호를 바꾸고 소셜 계정을 연결하거나 해제한다 */
export default function ProfilePage() {
  const { data: profile, isPending, error } = useProfile()
  const update = useUpdateProfile()

  return (
    <div className="divide-y break-keep *:py-7 *:first:pt-0">
      {isPending && <p className="min-h-screen text-dim">불러오는 중…</p>}
      {error && <LoadError error={error} />}
      {profile && (
        <Section title="기본 정보">
          {/* 저장하면 서버 값으로 폼을 새로 그린다 (인증 상태도 초기화) */}
          <ProfileForm key={`${profile.nickname}|${profile.memberPhone}`} profile={profile} update={update} />
        </Section>
      )}
      {profile && <PasswordSection profile={profile} />}
      {profile && <DevicesSection />}
      {profile && <SocialLinks linked={profile.linkedProviders} hasPassword={profile.hasPassword} />}
      {!isPending && (
        <Section title="회원 탈퇴">
          <Link to="/profile/withdraw" className={`inline-flex min-h-11 items-center text-[15px] text-dim ${linkClass}`}>
            탈퇴 안내 보기
          </Link>
        </Section>
      )}
    </div>
  )
}

/** 제목과 설명 아래에 칸 (#340) */
function Section({ title, hint, children }: { title: string; hint?: ReactNode; children: ReactNode }) {
  return (
    <section className="space-y-4 *:max-w-130">
      <div className="space-y-1">
        <h2 className="text-lg font-semibold">{title}</h2>
        {hint && <p className="text-sm text-dim">{hint}</p>}
      </div>
      <div className="space-y-3">{children}</div>
    </section>
  )
}

const isoDay = (date: Date) => [date.getFullYear(), date.getMonth() + 1, date.getDate()].join('-')

/** 닉네임을 아직 바꿀 수 없을 때의 안내. 바꾼 날은 다시 바꿀 수 있는 날의 30일 전이다 (#362) */
function nicknameLockedNote(changeableAt: string): string {
  const changedOn = new Date(changeableAt)
  changedOn.setDate(changedOn.getDate() - 30)
  const day = isoDay(changedOn)
  return `${day === isoDay(new Date()) ? '오늘' : `${formatDay(day)}에`} 바꿨습니다. ${formatDay(changeableAt.slice(0, 10))}부터 다시 바꿀 수 있습니다.`
}

/** 닉네임과 휴대폰 번호. 닉네임은 30일에 한 번 바꾸고(#362), 번호를 바꿀 때만 새 번호로 SMS 인증을 받는다 */
function ProfileForm({ profile, update }: { profile: Profile; update: ReturnType<typeof useUpdateProfile> }) {
  const [nickname, setNickname] = useState(profile.nickname)
  const [phone, setPhone] = useState(profile.memberPhone ?? '')
  const [verified, setVerified] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)
  const [asking, setAsking] = useState(false)
  const lockedUntil = profile.nicknameChangeableAt
  const phoneChanged = phone.trim() !== '' && phone.trim() !== (profile.memberPhone ?? '')

  const edited = () => {
    update.reset()
    setFormError(null)
  }

  const save = () => update.mutate({ nickname, memberPhone: phone.trim() })
  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    if (phoneChanged && !verified) {
      setFormError('바꾼 휴대폰 번호를 먼저 인증해 주세요.')
    } else if (nickname !== profile.nickname) {
      setAsking(true) // 잘못 쳐서 30일 동안 묶이지 않게 한 번 묻는다
    } else {
      save()
    }
  }

  return (
    <form onSubmit={onSubmit} className="space-y-4">
      <Field label="이메일" hint="이메일은 바꿀 수 없습니다." value={profile.memberId} disabled />
      <NicknameField
        value={nickname}
        readOnly={!!lockedUntil}
        hint={
          lockedUntil
            ? nicknameLockedNote(lockedUntil)
            : '한 번 바꾸면 30일 뒤에 다시 바꿀 수 있습니다. 바꾸기 전 닉네임은 30일 동안 다른 사람이 쓸 수 없습니다.'
        }
        onChange={(next) => {
          edited()
          setNickname(next)
        }}
      />
      {/* 공개 사이트는 문자를 보내지 않아 번호를 인증할 수 없다 (ADR 0021). 저장할 때 번호는 그대로 보낸다 */}
      {!isDemo() && (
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
          hint="재고 알림 문자는 이 번호로 갑니다. 비우면 번호를 지웁니다."
        />
      )}
      {(formError || update.error) && <Notice kind="error">{formError ?? update.error?.message}</Notice>}
      {update.isSuccess && <Notice kind="success">회원정보를 수정했습니다.</Notice>}
      {/* 공개 사이트에서 닉네임까지 잠겨 있으면 저장할 것이 없다 */}
      {!(lockedUntil && isDemo()) && (
        <button type="submit" disabled={update.isPending} className={`${buttonClass} min-w-28`}>
          저장
        </button>
      )}
      {asking && (
        <ConfirmDialog
          title={`닉네임을 '${nickname}'${ro(nickname)} 바꿀까요?`}
          message="30일 뒤에 다시 바꿀 수 있습니다."
          confirmLabel="바꾸기"
          onConfirm={save}
          onClose={() => setAsking(false)}
        />
      )}
    </form>
  )
}

/** 비밀번호 변경 (#166). 소셜 로그인으로만 가입한 회원은 비밀번호가 없어 재설정 메일로 만든다 */
function PasswordSection({ profile }: { profile: Profile }) {
  const [open, setOpen] = useState(false)
  const change = useChangePassword()

  return (
    <Section title="비밀번호" hint={profile.hasPassword && '바꾸면 다른 기기는 모두 로그아웃됩니다.'}>
      {profile.hasPassword && !open && (
        <button
          type="button"
          className={outlineButtonClass}
          onClick={() => {
            change.reset()
            setOpen(true)
          }}
        >
          비밀번호 변경
        </button>
      )}
      {!profile.hasPassword && (
        <p className="text-sm text-dim">
          소셜 로그인으로 가입해 비밀번호가 없습니다.
          {/* 이메일을 받지 못한 소셜 계정은 아이디가 이메일이 아니라 메일을 받을 수 없다 (ADR 0011) */}
          {profile.memberId.includes('@') && (
            <>
              {' '}
              <Link to="/password-reset" className={`text-ink ${linkClass}`}>
                재설정 메일
              </Link>
              을 받으면 만들 수 있습니다.
            </>
          )}
        </p>
      )}
      {open && <PasswordForm change={change} onClose={() => setOpen(false)} />}
      {change.isSuccess && <Notice kind="success">비밀번호를 바꿨습니다. 다른 기기는 모두 로그아웃됐습니다.</Notice>}
    </Section>
  )
}

function PasswordForm({ change, onClose }: { change: ReturnType<typeof useChangePassword>; onClose: () => void }) {
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')

  return (
    <form
      aria-label="비밀번호 변경"
      onSubmit={(e) => {
        e.preventDefault()
        change.mutate({ currentPassword: current, newPassword: next }, { onSuccess: onClose })
      }}
      className="space-y-4"
    >
      <PasswordField label="현재 비밀번호" autoComplete="current-password" required autoFocus value={current} onChange={(e) => setCurrent(e.target.value)} />
      <PasswordField label="새 비밀번호" hint={passwordHint} autoComplete="new-password" required maxLength={72} value={next} onChange={(e) => setNext(e.target.value)} />
      <PasswordConfirmField label="새 비밀번호 확인" password={next} value={confirm} onChange={setConfirm} />
      {change.error && <Notice kind="error">{change.error.message}</Notice>}
      <div className="flex gap-2">
        <button type="submit" disabled={change.isPending} className={buttonClass}>
          바꾸기
        </button>
        <button type="button" className={outlineButtonClass} onClick={onClose}>
          취소
        </button>
      </div>
    </form>
  )
}

/** 모든 기기에서 로그아웃 (#363). 끝나면 로그아웃 화면을 거쳐 홈으로 간다 */
function DevicesSection() {
  const navigate = useNavigate()
  const logoutAll = useLogoutAll()
  const [asking, setAsking] = useState(false)

  return (
    <Section title="로그인한 기기" hint="잃어버린 기기나 공용 PC가 걱정될 때 쓰세요.">
      {logoutAll.error && <Notice kind="error">{logoutAll.error.message}</Notice>}
      <button type="button" aria-haspopup="dialog" disabled={logoutAll.isPending} className={outlineButtonClass} onClick={() => setAsking(true)}>
        모든 기기에서 로그아웃
      </button>
      {asking && (
        <ConfirmDialog
          title="모든 기기에서 로그아웃할까요?"
          message="지금 쓰는 기기도 함께 로그아웃됩니다."
          confirmLabel="모두 로그아웃"
          onConfirm={() => logoutAll.mutate(undefined, { onSuccess: () => navigate('/logout', { replace: true }) })}
          onClose={() => setAsking(false)}
        />
      )}
    </Section>
  )
}

const providers = [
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
    <Section
      title="소셜 계정 연결"
      hint={
        <>
          디스코드를 연결하고 StockRadar 봇과 같은 디스코드 서버에 있으면 재고 알림을 디스코드 DM으로도 받을 수 있습니다.
          {!canUnlink && ' 비밀번호가 없어 마지막 소셜 계정은 해제할 수 없습니다.'}
        </>
      }
    >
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
      <ul className="divide-y border-y">
        {providers.map(({ id, label }) => (
          <li key={id} className="flex min-h-15 items-center justify-between gap-4 py-2">
            <span>
              <span className="block font-semibold">{label}</span>{' '}
              <span className={`block text-sm ${linked.includes(id) ? 'text-accent' : 'text-dim'}`}>{linked.includes(id) ? '연결됨' : '연결 안 됨'}</span>
            </span>
            {!linked.includes(id) ? (
              <button
                type="button"
                disabled={start.isPending}
                onClick={() => start.mutate(id)}
                aria-label={`${label} 연결`}
                className={`${outlineButtonClass} min-w-19`}
              >
                연결
              </button>
            ) : (
              canUnlink && (
                <button
                  type="button"
                  disabled={unlink.isPending}
                  onClick={() => unlink.mutate(id)}
                  aria-label={`${label} 연결 해제`}
                  className={`${outlineButtonClass} min-w-19`}
                >
                  해제
                </button>
              )
            )}
          </li>
        ))}
      </ul>
    </Section>
  )
}
