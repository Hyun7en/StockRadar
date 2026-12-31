import { Link } from 'react-router'
import { buttonClass } from '../components/form'
import Guide from '../components/Guide'

/** 없는 주소 */
export default function NotFoundPage() {
  return (
    <Guide
      expression="find"
      title="여기에는 아무것도 없어요"
      description="주소가 바뀌었거나 지워진 페이지예요."
      action={
        <Link to="/" className={buttonClass}>
          홈으로
        </Link>
      }
    />
  )
}
