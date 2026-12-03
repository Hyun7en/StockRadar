import { Link } from 'react-router'
import { modelImage, useProductModels } from '../api/products'

export default function ProductCategoryPage() {
  const { data: models, isPending, error } = useProductModels()

  return (
    <section className="space-y-6">
      <h1 className="text-2xl font-bold">그래픽카드</h1>
      {isPending && <p className="text-gray-500">불러오는 중…</p>}
      {error && <p className="text-red-600">{error.message}</p>}
      <ul className="grid grid-cols-2 gap-4 md:grid-cols-4">
        {models?.map((m) => (
          <li key={m.slug}>
            <Link
              to={`/products/${m.slug}`}
              className="block rounded border bg-white p-4 text-center hover:border-blue-500 hover:shadow"
            >
              <img src={modelImage(m.slug)} alt="" className="mx-auto h-28 object-contain" />
              <p className="mt-3 text-xs text-gray-500">GPU</p>
              <p className="font-semibold">NVIDIA GeForce {m.displayName}</p>
              <p className="mt-1 text-sm text-blue-600">가격·재고 보기</p>
            </Link>
          </li>
        ))}
      </ul>
    </section>
  )
}
