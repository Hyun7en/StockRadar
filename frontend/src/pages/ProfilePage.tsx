import { useId, useRef, useState, type FormEvent, type ReactNode } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router'
import { useLogoutAll } from '../api/auth'
import { formatDay } from '../api/boards'
import { isLoginNeeded } from '../api/client'
import {
  useChangePassword,
  useConfirmWrites,
  useCreatePassword,
  useProfile,
  useSendPasswordCode,
  useStartSocialLink,
  useUnlinkSocial,
  useUpdateProfile,
  type Profile,
} from '../api/members'
import { PasswordConfirmField, PasswordField } from '../components/AccountFields'
import {
  buttonClass,
  Field,
  hintClass,
  linkClass,
  NicknameField,
  Notice,
  outlineButtonClass,
  passwordHint,
} from '../components/form'
import ConfirmDialog, { Dialog } from '../components/ConfirmDialog'
import { LoadError } from '../components/Guide'
import { PhoneVerification } from '../components/CodeVerification'
import { PasswordForm as CheckPassword } from '../components/WriteConfirm'
import { ASK } from '../components/writePassword'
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
      {profile && <WritesSection profile={profile} />}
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

/**
 * 내 글과 댓글을 고칠 때도 비밀번호 확인 (#364). 지울 때는 켜지 않아도 묻는다 (#216).
 * 켜는 것은 바로 되고 끌 때는 비밀번호를 묻는다. 비밀번호가 없는 소셜 회원은 켜면서 만든다
 */
function WritesSection({ profile }: { profile: Profile }) {
  const change = useConfirmWrites()
  const create = useCreatePassword()
  const [turningOff, setTurningOff] = useState(false)
  const [making, setMaking] = useState(false)
  const box = useRef<HTMLInputElement>(null)
  const dialog = useRef<HTMLDialogElement>(null)
  const hintId = useId()
  // 이메일을 받지 못한 소셜 계정은 인증번호를 받을 곳이 없다 (ADR 0011)
  const usable = profile.hasPassword || profile.memberId.includes('@')
  const error = change.error ?? create.error

  const onToggle = (enabled: boolean) => {
    change.reset()
    create.reset()
    if (!enabled) setTurningOff(true)
    else if (profile.hasPassword) change.mutate({ enabled })
    else setMaking(true)
  }
  // 비밀번호는 답을 받으면 바로 잊는다. 로그인이 끝난 것이면 화면 위의 안내(#226)가 이 요청을 보고 나오므로 남겨 둔다
  const turnOff = async (password: string) => {
    try {
      await change.mutateAsync({ enabled: false, password })
    } catch (e) {
      if (!isLoginNeeded(e)) change.reset()
      throw e
    }
    change.reset()
  }

  const stopMaking = () => {
    setMaking(false)
    box.current!.focus()
  }

  return (
    <Section title="글을 지킬 때" hint="로그인해 둔 내 컴퓨터에서 다른 사람이 글을 건드리지 못하게 합니다.">
      <div>
        <label className="flex min-h-11 items-center gap-2.5 text-[15px]">
          <input
            ref={box}
            type="checkbox"
            className="size-5 shrink-0"
            aria-describedby={hintId}
            disabled={!usable}
            checked={profile.confirmWrites || (change.isPending && change.variables.enabled)}
            onChange={(e) => onToggle(e.target.checked)}
          />
          내 글과 댓글을 고칠 때도 비밀번호 확인
        </label>
        <p id={hintId} className={hintClass}>
          {profile.hasPassword
            ? '지울 때는 켜지 않아도 확인합니다. 끌 때도 비밀번호가 필요합니다.'
            : usable
              ? '비밀번호가 없는 계정입니다. 켜면 이메일 인증번호로 비밀번호를 먼저 만듭니다.'
              : '이메일이 없는 계정은 쓸 수 없습니다.'}
        </p>
      </div>
      {error && !turningOff && <Notice kind="error">{error.message}</Notice>}
      {making && !profile.hasPassword && <CreatePasswordForm email={profile.memberId} create={create} onClose={stopMaking} />}
      {create.isSuccess && <Notice kind="success">비밀번호를 만들고 켰습니다. 다른 기기는 모두 로그아웃됐습니다.</Notice>}
      {turningOff && (
        <Dialog ref={dialog} title="비밀번호 확인 끄기" message={`${ASK.account}를 넣어 주세요.`} onClose={() => setTurningOff(false)}>
          <CheckPassword
            check={turnOff}
            ask="account"
            submitLabel="끄기"
            onChecked={() => dialog.current?.close()}
            onCancel={() => dialog.current?.close()}
            onGone={() => {}}
          />
        </Dialog>
      )}
    </Section>
  )
}

/** 비밀번호가 없는 소셜 회원의 비밀번호 만들기 (#364). 내 이메일로 받은 인증번호로 본인인지 확인한다 */
function CreatePasswordForm({ email, create, onClose }: { email: string; create: ReturnType<typeof useCreatePassword>; onClose: () => void }) {
  const send = useSendPasswordCode()
  const [sent, setSent] = useState(false)
  const [code, setCode] = useState('')
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')

  return (
    <form
      aria-label="비밀번호 만들기"
      onSubmit={(e) => {
        e.preventDefault()
        create.mutate({ code, newPassword: next }, { onSuccess: onClose })
      }}
      className="space-y-4"
    >
      <div className="space-y-2">
        <p className="text-sm wrap-anywhere text-dim">{email} 주소로 인증번호를 보냅니다.</p>
        <button type="button" autoFocus disabled={send.isPending} className={outlineButtonClass} onClick={() => send.mutate(undefined, { onSuccess: () => setSent(true) })}>
          {sent ? '다시 받기' : '인증번호 받기'}
        </button>
      </div>
      {send.error && <Notice kind="error">{send.error.message}</Notice>}
      {sent && (
        <>
          <p role="status" className="text-sm break-keep text-dim">
            인증번호를 메일로 보냈습니다. 10분 안에 입력해 주세요.
          </p>
          <Field label="인증번호" placeholder="6자리" inputMode="numeric" autoComplete="one-time-code" required maxLength={6} value={code} onChange={(e) => setCode(e.target.value)} />
          <PasswordField label="새 비밀번호" hint={passwordHint} autoComplete="new-password" required maxLength={72} value={next} onChange={(e) => setNext(e.target.value)} />
          <PasswordConfirmField label="새 비밀번호 확인" password={next} value={confirm} onChange={setConfirm} />
          <p className={`break-keep ${hintClass}`}>만들면 다른 기기는 모두 로그아웃됩니다.</p>
        </>
      )}
      <div className="flex gap-2">
        {sent && (
          <button type="submit" disabled={create.isPending} className={buttonClass}>
            만들고 켜기
          </button>
        )}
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
