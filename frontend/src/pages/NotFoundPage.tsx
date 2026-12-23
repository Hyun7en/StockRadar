import { Link } from 'react-router'
import { linkClass } from '../components/form'

/** 없는 주소 */
export default function NotFoundPage() {
  return (
    <section className="space-y-4 py-16">
      <h1 className="text-xl font-semibold">페이지를 찾을 수 없습니다</h1>
      <p className="text-silk-dim">주소를 다시 확인해 주세요.</p>
      <Link to="/" className={linkClass}>
        홈으로
      </Link>
    </section>
  )
}
