import { Link, useSearchParams } from 'react-router'
import { formatDay } from '../api/boards'
import { buttonClass } from '../components/form'
import Guide from '../components/Guide'

/** 탈퇴한 지 30일이 안 된 소셜 계정으로 들어온 사람 (#367). 백엔드가 /signup/blocked?until=날짜로 보낸다 (OAuth2LoginFailureHandler) */
export default function RejoinBlockedPage() {
  const [params] = useSearchParams()
  const until = params.get('until')
  return (
    <Guide
      expression="sorry"
      title="아직 다시 가입할 수 없어요"
      description={`탈퇴한 지 30일이 지나야 해요.${until && /^\d{4}-\d{2}-\d{2}$/.test(until) ? ` ${formatDay(until)}부터 가입할 수 있어요.` : ''}`}
      action={
        <Link to="/" className={buttonClass}>
          홈으로
        </Link>
      }
    />
  )
}
