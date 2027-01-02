import type { ReactNode } from 'react'
import { Link, useSearchParams } from 'react-router'
import { aiAbility } from '../ai'
import { bestValue, cardId, cardProductsPath, comparedCards, modelCardKind, useCards, type ModelCard } from '../api/cards'
import { formatWon, soldOutText } from '../api/products'
import { CardTile } from '../components/CardArt'
import { outlineButtonClass } from '../components/form'
import { LoadError } from '../components/Guide'
import { ModelStock } from '../components/ModelSummary'

/** 카드 세 개를 나란히 비교한다 (#253). 고른 카드는 주소(?card=...&card=...&card=...)에 둬서 공유할 수 있다 */
export default function ComparePage() {
  const { data: cards, error } = useCards()
  return (
    <section className="space-y-7">
      <div className="space-y-1.5">
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">모델 비교</h1>
        <p className="text-dim">세 모델까지 골라 나란히 볼 수 있어요.</p>
      </div>
      {error ? (
        <LoadError error={error} />
      ) : cards ? (
        <CompareTable cards={cards} />
      ) : (
        // 푸터가 화면 안에 보였다가 밀려나지 않게 한 화면 높이를 잡아 둔다
        <p className="min-h-screen text-dim">불러오는 중…</p>
      )}
      <p className="text-sm break-keep text-dim">
        전력과 권장 파워는 기준 모델 값입니다. 카드 길이는 제품마다 달라서 판매처에서 확인해 주세요.
      </p>
    </section>
  )
}

const cell = 'px-1.5 text-left align-top font-normal sm:px-4'

function CompareTable({ cards }: { cards: ModelCard[] }) {
  const [params, setParams] = useSearchParams()
  const picked = comparedCards(cards, params.getAll('card'))
  const pick = (index: number, id: string) =>
    setParams({ card: picked.map((card, i) => (i === index ? id : cardId(card))) }, { replace: true })

  return (
    // 칸 사이는 띄우고 양 끝은 화면의 다른 글과 맞춘다
    <div className="-mx-1.5 sm:-mx-4">
      <table className="w-full table-fixed">
        <caption className="sr-only">고른 카드의 가격과 사양</caption>
        <thead>
          <tr>
            {picked.map((card, i) => (
              <th key={i} scope="col" className={`${cell} pb-5`}>
                <div className="mb-3 rounded-xl bg-panel px-2.5 py-6">
                  <CardTile kind={modelCardKind(card)} />
                </div>
                <CardSelect card={card} label={`${i + 1}번째 카드`} cards={cards} others={picked.filter((c) => c !== card)} onPick={(id) => pick(i, id)} />
              </th>
            ))}
          </tr>
        </thead>
        <Row title="지금 최저가">
          <Values cards={picked} value={(c) => (c.inStockCount > 0 ? c.lowestPrice : null)} pick="min" best="가장 싸요" text={priceText} />
        </Row>
        <Row title="재고">
          {picked.map((card, i) => (
            <td key={i} className={`${cell} font-semibold`}>
              <ModelStock model={card} />
            </td>
          ))}
        </Row>
        <Row title="그래픽 메모리">
          <Values cards={picked} value={(c) => c.memoryGb} pick="max" best="가장 커요" text={(c) => `${c.memoryGb}GB`} />
        </Row>
        <Row title="전력 사용">
          <Values cards={picked} value={(c) => c.powerWatts} pick="min" best="가장 적어요" text={(c) => `${c.powerWatts}W`} />
        </Row>
        <Row title="권장 파워">
          {picked.map((card, i) => (
            <td key={i} className={`${cell} ${valueClass}`}>
              {card.recommendedPsuWatts}W 이상
            </td>
          ))}
        </Row>
        <Row title="AI로 할 수 있는 일">
          {picked.map((card, i) => (
            <td key={i} className={`${cell} break-keep`}>
              {aiAbility(card)}
            </td>
          ))}
        </Row>
        <Row title="제품 목록" titleHidden>
          {picked.map((card, i) => (
            <td key={i} className={cell}>
              <Link to={cardProductsPath(card, cards)} aria-label={`${card.name} 제품 보기`} className={`${outlineButtonClass} w-full max-sm:px-1!`}>
                제품 보기
              </Link>
            </td>
          ))}
        </Row>
      </table>
    </div>
  )
}

const valueClass = 'text-[clamp(16px,1.2vw+11px,22px)] font-semibold tracking-tight tabular-nums'

function priceText(card: ModelCard) {
  if (card.inStockCount === 0) return soldOutText(card, '모두 품절')
  return card.lowestPrice ? formatWon(card.lowestPrice) : '가격 정보 없음'
}

/** 항목 이름 한 줄과 값 한 줄. 휴대폰에서도 세 칸을 다 쓰도록 이름을 값 위에 둔다 */
function Row({ title, titleHidden, children }: { title: string; titleHidden?: boolean; children: ReactNode }) {
  return (
    <tbody>
      <tr>
        <th scope="rowgroup" colSpan={3} className={cell}>
          <span className="block border-t pt-4 text-sm text-dim">
            <span className={titleHidden ? 'sr-only' : 'block pb-1.5'}>{title}</span>
          </span>
        </th>
      </tr>
      <tr className="*:pb-4">{children}</tr>
    </tbody>
  )
}

type ValuesProps = {
  cards: ModelCard[]
  /** 막대와 "가장 ..."에 쓰는 값. 뺄 카드는 null */
  value: (card: ModelCard) => number | null
  pick: 'min' | 'max'
  best: string
  text: (card: ModelCard) => string
}

function Values({ cards, value, pick, best, text }: ValuesProps) {
  const values = cards.map(value)
  const winner = bestValue(values, pick)
  const largest = Math.max(...values.map((v) => v ?? 0))
  return cards.map((card, i) => {
    const own = values[i]
    const isBest = own !== null && own === winner
    return (
      <td key={i} className={cell}>
        <span className={`${valueClass} ${own === null ? 'text-dim' : ''}`}>{text(card)}</span>
        <span aria-hidden="true" className="mt-1.5 block h-2 overflow-hidden rounded-[3px] bg-line">
          {own !== null && <span className={`block h-full ${isBest ? 'bg-accent' : 'bg-mute'}`} style={{ width: `${(own / largest) * 100}%` }} />}
        </span>
        <span className="mt-1.5 block min-h-5 text-sm font-semibold text-accent">{isBest && best}</span>
      </td>
    )
  })
}

type CardSelectProps = { card: ModelCard; label: string; cards: ModelCard[]; others: ModelCard[]; onPick: (id: string) => void }

/** 좁은 칸에서도 이름이 잘리지 않게 글자를 직접 그리고 투명한 select를 위에 겹친다 */
function CardSelect({ card, label, cards, others, onPick }: CardSelectProps) {
  return (
    <span className="relative flex min-h-14 items-center justify-between gap-1.5 rounded-lg border border-mute px-2.5 py-1.5 outline-offset-2 outline-accent hover:border-ink has-focus-visible:outline-2">
      <span className="min-w-0 leading-[1.3] font-semibold">{card.name}</span>
      <svg viewBox="0 0 12 12" aria-hidden="true" className="size-3 shrink-0 fill-none stroke-current" strokeWidth="1.7">
        <path d="M2 4L6 8L10 4" />
      </svg>
      <select
        aria-label={label}
        value={cardId(card)}
        onChange={(e) => onPick(e.target.value)}
        className="absolute inset-0 size-full cursor-pointer opacity-0"
      >
        {cards.map((c) => (
          // 다른 칸에 있는 카드는 고를 수 없고, 품절인 카드는 고를 수 있다
          <option key={cardId(c)} value={cardId(c)} disabled={others.includes(c)}>
            {c.name + (others.includes(c) ? ' (이미 고름)' : c.inStockCount === 0 ? ` (${soldOutText(c)})` : '')}
          </option>
        ))}
      </select>
    </span>
  )
}
