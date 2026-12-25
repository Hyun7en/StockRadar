import { Link } from 'react-router'
import { hintClass, linkClass } from './form'

/** 가입하면 약관에 동의한 것으로 본다는 안내 (#281). 쓰던 입력이 남게 새 탭으로 연다 */
export default function SignupTerms({ when }: { when: '처음 로그인하면 가입되고,' | '가입하면' }) {
  return (
    <p className={`break-keep ${hintClass}`}>
      {when}{' '}
      <Link to="/terms" target="_blank" className={`text-ink ${linkClass}`}>
        이용약관
      </Link>
      에 동의하는 것으로 봅니다. 만 14세 이상만 가입할 수 있습니다.{' '}
      <Link to="/privacy" target="_blank" className={`text-ink ${linkClass}`}>
        개인정보 처리방침
      </Link>
    </p>
  )
}
