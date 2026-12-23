import { Link } from 'react-router'
import { useProductModels } from '../api/products'

export default function ProductCategoryPage() {
  const { data: models, isPending, error } = useProductModels()

  return (
    <section className="space-y-6">
      <h1 className="text-2xl font-semibold tracking-tight">그래픽카드</h1>
      {isPending && <p className="text-silk-dim">불러오는 중…</p>}
      {error && <p className="text-alert">{error.message}</p>}
      <ul className="grid grid-cols-2 gap-px border bg-trace md:grid-cols-4">
        {models?.map((m) => (
          <li key={m.slug} className="bg-board">
            <Link to={`/products/${m.slug}`} className="block h-full p-4 hover:bg-mask">
              {/* 줄은 나눠 보여도 읽을 때는 'NVIDIA GeForce RTX 5060'으로 이어지게 사이에 빈칸을 둔다 */}
              <span className="block text-sm text-silk-dim">NVIDIA GeForce</span>{' '}
              <span className="block text-xl font-semibold tracking-tight">{m.displayName}</span>{' '}
              <span className="mt-3 block text-sm text-silk-dim">가격·재고 보기</span>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}
