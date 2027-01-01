import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { useProducts } from '../api/products'
import { isDemo, isTrialProduct } from '../demo'
import { outlineButtonClass } from './form'

type Band = { title: string; text: string; action: string; to: string }

const AI: Band = {
  title: '내 PC에서 AI를 돌리고 싶다면',
  text: '글쓰기, 그림 만들기에 맞는 그래픽카드를 메모리로 골라 드려요.',
  action: 'AI용 그래픽카드 고르기',
  to: '/ai',
}
const RESTOCK: Band = {
  title: '재입고를 봤다면 알려 주세요',
  text: '다른 사람도 놓치지 않게 커뮤니티에 남겨 주세요.',
  action: '재입고 제보하기',
  to: '/boards/new?category=RESTOCK',
}

/** 다음에 보여 줄 차례를 기억하는 localStorage 키. 홈과 커뮤니티가 함께 써서 이어 보면 다른 것이 나온다 */
const KEY = 'info-band'

function savedTurn() {
  try {
    return Number(localStorage.getItem(KEY)) || 0
  } catch {
    return 0 // 저장소를 막은 브라우저에서는 늘 첫 번째다
  }
}

/** 안내 배너 (#253, #365). 볼 때마다 하나씩 차례로 나오고, 보는 동안에는 바뀌지 않는다. 체험 상품 안내는 공개 사이트에만 있다 */
export default function InfoBand() {
  const [turn] = useState(savedTurn)
  useEffect(() => {
    try {
      localStorage.setItem(KEY, String((turn + 1) % 3))
    } catch {
      // 저장하지 못하면 다음에도 같은 배너가 나온다
    }
  }, [turn])
  if (isDemo() && turn === 2) return <TrialBand />
  return <BandView {...(turn === 1 ? RESTOCK : AI)} />
}

/** 체험 상품이 있는 모델 (crawlingServer/demo.py) */
const TRIAL_MODEL = 'rtx5060'

/** 5분마다 재고가 바뀌는 체험 상품의 안내 (#201). 상품을 받는 동안에는 자리만 두고, 없으면 첫 번째 배너를 보여 준다 */
function TrialBand() {
  const { data, isPending } = useProducts(TRIAL_MODEL)
  const trial = data?.find((item) => isTrialProduct(item.product.productUrl))
  if (!trial && !isPending) return <BandView {...AI} />
  return (
    <div className={trial ? undefined : 'invisible'}>
      <BandView
        title="알림이 어떻게 오는지 궁금하다면"
        text="5분마다 재고가 바뀌는 체험 제품으로 바로 받아 볼 수 있어요."
        action="체험 제품 보기"
        to={trial ? `/product-stores/${trial.product.productStoreId}` : '/products'}
      />
    </div>
  )
}

function BandView({ title, text, action, to }: Band) {
  return (
    <section className="flex flex-wrap items-center justify-between gap-x-8 gap-y-4 rounded-xl bg-panel px-8 py-7">
      <div className="space-y-1 break-keep">
        <h2 className="text-[22px] font-semibold tracking-tight">{title}</h2>
        <p className="text-dim">{text}</p>
      </div>
      <Link to={to} className={outlineButtonClass}>
        {action}
      </Link>
    </section>
  )
}
