import { Link } from 'react-router'

/** 없는 주소. React로 아직 옮기지 않은 화면도 여기로 온다 (이슈 #61~#68에서 하나씩 채움) */
export default function NotFoundPage() {
  return (
    <section className="space-y-4 text-center">
      <h1 className="text-xl font-bold">페이지를 찾을 수 없습니다</h1>
      <p className="text-gray-600">없는 주소이거나 아직 준비 중인 화면입니다.</p>
      <Link to="/" className="text-blue-600 hover:underline">
        홈으로
      </Link>
    </section>
  )
}
