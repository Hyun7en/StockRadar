import { Link } from 'react-router'
import { buttonClass, outlineButtonClass } from '../components/form'

/** 없는 주소 */
export default function NotFoundPage() {
  return (
    <section className="flex flex-col items-center gap-6 py-14 text-center break-keep">
      {/* 14일이 모두 빈 재고 띠. 장식이다 */}
      <div aria-hidden="true" className="flex w-full max-w-80 gap-[5px]">
        {Array.from({ length: 14 }, (_, i) => (
          <span key={i} className="h-13 flex-1 rounded-xs border border-mute" />
        ))}
      </div>
      <div className="space-y-2">
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">페이지를 찾을 수 없습니다</h1>
        <p className="text-dim">주소가 바뀌었거나 지워진 글일 수 있습니다.</p>
      </div>
      <div className="flex gap-2.5">
        <Link to="/" className={buttonClass}>
          홈으로
        </Link>
        <Link to="/products" className={outlineButtonClass}>
          상품 보기
        </Link>
      </div>
    </section>
  )
}
