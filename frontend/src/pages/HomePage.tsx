import { Link } from 'react-router'
import { buttonClass } from '../components/form'

export default function HomePage() {
  return (
    <section className="space-y-4">
      <h1 className="text-2xl font-semibold tracking-tight">PC 부품 재고·가격을 한곳에서</h1>
      <p className="text-silk-dim">판매처별 재고와 현재가를 모아 보고, 관심상품의 재고가 바뀌면 알림을 받으세요.</p>
      <Link to="/products" className={buttonClass}>
        상품 보기
      </Link>
    </section>
  )
}
