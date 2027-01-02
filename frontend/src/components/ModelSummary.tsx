import { formatWon, soldOutText, trendPath, type PriceTrend, type ProductModel } from '../api/products'

/* 모델의 재고 수, 지금 최저가, 30일 시세. 홈과 제품 목록이 함께 써서 같은 값과 문구를 보여 준다 (#249) */

export function ModelStock({ model }: { model: Pick<ProductModel, 'productCount' | 'inStockCount'> }) {
  return model.inStockCount === 0 ? <span className="text-dim">{soldOutText(model)}</span> : <span className="text-accent">재고 {model.inStockCount}개</span>
}

export function ModelPrice({ model }: { model: Pick<ProductModel, 'productCount' | 'inStockCount' | 'lowestPrice'> }) {
  if (model.inStockCount === 0) return soldOutText(model, '모두 품절')
  if (!model.lowestPrice) return '가격 정보 없음'
  return (
    <>
      {formatWon(model.lowestPrice)}
      <span className="ml-1 text-sm font-normal tracking-normal text-dim">부터</span>
    </>
  )
}

/** 하루 최저가를 잇는 선. 값은 옆에 글자로 있으므로 장식이다 */
export function TrendLine({ trend, soldOut, className }: { trend: PriceTrend; soldOut: boolean; className: string }) {
  return (
    <svg viewBox="0 0 300 66" preserveAspectRatio="none" aria-hidden="true" className={`block w-full ${className}`}>
      <path
        d={trendPath(trend.dailyLowestPrices)}
        className={`fill-none ${soldOut ? 'stroke-dim' : 'stroke-accent'}`}
        strokeWidth="2"
        vectorEffect="non-scaling-stroke"
      />
    </svg>
  )
}
