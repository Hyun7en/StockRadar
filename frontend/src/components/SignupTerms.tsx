import { Link } from 'react-router'
import { formLinkClass, linkClass } from './form'

/** 가입할 때 받는 약관 동의와 나이 확인 (ADR 0033). 처리방침은 동의받지 않고 알리기만 한다. 쓰던 입력이 남게 새 탭으로 연다 */
export default function SignupTerms({ agreed, onChange }: { agreed: boolean; onChange: (agreed: boolean) => void }) {
  return (
    <div>
      <label className="flex min-h-11 items-center gap-2.5 text-[15px]">
        <input type="checkbox" className="size-5 shrink-0" required checked={agreed} onChange={(e) => onChange(e.target.checked)} />
        <span>
          <Link to="/terms" target="_blank" className={linkClass}>
            이용약관
          </Link>
          에 동의하고, 만 14세 이상입니다
        </span>
      </label>
      <Link to="/privacy" target="_blank" className={formLinkClass}>
        개인정보 처리방침 보기
      </Link>
    </div>
  )
}
