import { Link } from 'react-router'

/** 없는 주소 */
export default function NotFoundPage() {
  return (
    <section className="space-y-4 text-center">
      <h1 className="text-xl font-bold">페이지를 찾을 수 없습니다</h1>
      <p className="text-gray-600">주소를 다시 확인해 주세요.</p>
      <Link to="/" className="text-blue-600 hover:underline">
        홈으로
      </Link>
    </section>
  )
}
