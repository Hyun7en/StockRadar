import { Link, useSearchParams } from 'react-router'
import { AI_USES, isRadeon, isRoomy, recommend, spare, type AiLevel } from '../ai'
import { cardId, cardProductsPath, modelCardKind, useCards, type ModelCard } from '../api/cards'
import { formatWon, soldOutText } from '../api/products'
import { CardTile } from '../components/CardArt'
import { buttonClass, chipClass, linkClass, selectedChipClass } from '../components/form'
import { LoadError } from '../components/Guide'
import { ModelStock } from '../components/ModelSummary'

const DEFAULT_LEVEL = 2

/**
 * AI 작업에 필요한 메모리로 카드를 고른다 (#253). 정해 둔 표(ai.ts)로 고르고 AI를 부르지 않는다.
 * 용도, 수준, 재고 조건은 주소(?use=image&level=3&stock=1)에 둔다.
 */
export default function AiPickerPage() {
  const [params, setParams] = useSearchParams()
  const { data: cards, error } = useCards()

  const use = AI_USES.find((u) => u.id === params.get('use')) ?? AI_USES[0]
  const levelNumber = use.levels[Number(params.get('level')) - 1] ? Number(params.get('level')) : DEFAULT_LEVEL
  const level = use.levels[levelNumber - 1]
  const onlyInStock = params.get('stock') === '1'
  const change = (next: { use?: string; level?: number; stock?: boolean }) => {
    const q = new URLSearchParams({ use: next.use ?? use.id, level: String(next.level ?? levelNumber) })
    if (next.stock ?? onlyInStock) q.set('stock', '1')
    setParams(q, { replace: true })
  }

  const picked = cards && recommend(cards, level, onlyInStock)

  return (
    <section className="space-y-7">
      <div className="space-y-1.5">
        {/* 휴대폰에서 글꼴을 받기 전에도 한 줄에 들어가는 크기. 두 줄이었다가 한 줄이 되면 아래가 밀린다 */}
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em] break-keep max-sm:text-[28px]">AI용 그래픽카드 고르기</h1>
        <p className="break-keep text-dim">하고 싶은 것을 고르면 필요한 그래픽 메모리와 맞는 카드를 보여 줍니다.</p>
      </div>

      <div className="space-y-3.5">
        <div role="group" aria-label="하고 싶은 것" className="flex flex-wrap gap-2">
          {AI_USES.map((u) => (
            <button key={u.id} type="button" aria-pressed={u === use} onClick={() => change({ use: u.id })} className={u === use ? selectedChipClass : chipClass}>
              {u.name}
            </button>
          ))}
        </div>
        <div role="group" aria-label="수준" className="grid gap-3 md:grid-cols-3">
          {use.levels.map((l, i) => (
            <button
              key={l.name}
              type="button"
              aria-pressed={l === level}
              onClick={() => change({ level: i + 1 })}
              className={`flex flex-col gap-0.5 rounded-xl border px-5 py-4.5 text-left ${l === level ? 'border-accent bg-panel' : 'hover:border-mute'}`}
            >
              <span className="flex w-full items-baseline justify-between gap-3">
                <span className="text-lg font-semibold">{l.name}</span>
                <span className={`font-semibold tabular-nums ${l === level ? 'text-accent' : 'text-dim'}`}>{l.min}GB부터</span>
              </span>
              <span>{l.does}</span>
              <span className="text-sm text-dim">{l.model}</span>
            </button>
          ))}
        </div>
      </div>

      <div className="space-y-3.5">
        <div className="flex flex-wrap items-center justify-between gap-x-6">
          <h2 className="text-xl font-semibold tracking-tight">{picked && !picked.first ? '맞는 카드' : '이 카드를 먼저 보세요'}</h2>
          <label className="flex min-h-11 cursor-pointer items-center gap-2.5 text-[15px]">
            <input type="checkbox" className="size-4.5" checked={onlyInStock} onChange={(e) => change({ stock: e.target.checked })} />
            재고 있는 것만
          </label>
        </div>
        {error ? (
          <LoadError error={error} />
        ) : !cards || !picked ? (
          // 아래 안내가 화면 안에 보였다가 밀려나지 않게 한 화면 높이를 잡아 둔다
          <p className="min-h-screen text-dim">불러오는 중…</p>
        ) : picked.first ? (
          <div className={`grid gap-2.5 md:gap-4 ${picked.others.length > 0 ? 'lg:grid-cols-[minmax(0,1fr)_380px]' : ''}`}>
            <FirstCard {...picked.first} level={level} cards={cards} />
            {picked.others.length > 0 && (
              <div className="grid gap-2.5 md:max-lg:grid-cols-2 md:gap-4">
                {picked.others.map(({ title, card }) => (
                  <OtherCard key={title} title={title} card={card} level={level} cards={cards} />
                ))}
              </div>
            )}
          </div>
        ) : (
          picked.rest.every((card) => card.inStockCount === 0) && (
            <p className="break-keep text-dim">
              {cards.every((card) => card.memoryGb < level.min || card.productCount === 0)
                ? '맞는 카드는 판매 중인 제품이 없습니다.'
                : `맞는 카드가 지금은 모두 품절입니다. ${onlyInStock ? '"재고 있는 것만"을 끄면 알림을 받을 카드를 고를 수 있습니다.' : '제품 보기에서 재입고 알림을 받을 수 있습니다.'}`}
            </p>
          )
        )}
      </div>

      {cards && picked && picked.rest.length > 0 && (
        <div className="space-y-3">
          {picked.first && <h2 className="text-xl font-semibold tracking-tight">이 카드로도 돌아갑니다</h2>}
          <ul aria-label={picked.first ? '이 카드로도 돌아갑니다' : '맞는 카드'} className="divide-y border-t border-b border-t-mute">
            {picked.rest.map((card) => (
              <CardRow key={cardId(card)} card={card} level={level} cards={cards} />
            ))}
          </ul>
        </div>
      )}

      <section className="space-y-2 rounded-xl bg-panel p-6">
        <h2 className="text-lg font-semibold">고르기 전에 알아 두세요</h2>
        <ul className="list-disc space-y-1 pl-4.5 break-keep">
          <li>필요한 메모리는 대략의 값이고 프로그램과 설정에 따라 다릅니다.</li>
          <li>글쓰기 AI는 용량을 4비트로 줄인 파일을 기준으로 했습니다. 대화가 길어지면 메모리를 더 씁니다.</li>
          <li>메모리가 모자라도 돌아가는 경우가 있지만 많이 느려집니다.</li>
          <li>라데온(RX)은 프로그램에 따라 설정이 더 필요하거나 안 될 수 있습니다. 쓰려는 프로그램이 지원하는지 먼저 확인하세요.</li>
          <li>700억 매개변수(70B)급 모델은 이 목록의 카드 한 장에 다 들어가지 않습니다.</li>
        </ul>
      </section>
    </section>
  )
}

type CardProps = { card: ModelCard; level: AiLevel; cards: ModelCard[] }

function FirstCard({ card, reason, level, cards }: CardProps & { reason: string }) {
  const roomy = isRoomy(card, level)
  return (
    <div className="flex items-center gap-7 rounded-xl bg-panel p-5 max-sm:flex-col max-sm:gap-4 md:p-7">
      <div className="w-57.5 shrink-0 sm:w-50 md:w-62.5">
        <CardTile kind={modelCardKind(card)} />
      </div>
      <div className="w-full min-w-0 flex-1 space-y-0.5">
        <p className={`text-[15px] font-semibold break-keep ${roomy ? 'text-accent' : 'text-dim'}`}>{reason}</p>
        <h3 className="text-[32px] leading-tight font-semibold tracking-tight break-keep max-sm:text-[28px]">{card.name}</h3>
        <p className="flex items-center gap-2.5 font-semibold">
          <span className="text-xl tabular-nums">{priceText(card)}</span>
          <span className="text-sm">
            <ModelStock model={card} />
          </span>
        </p>
        <div className="space-y-1.5 pt-2.5 pb-3.5">
          <MemoryBar card={card} level={level} className="h-3.5" />
          <p className="text-[15px] break-keep">
            이 작업에 약 {level.used}GB를 씁니다. {spare(card, level) > 0 ? `${spare(card, level)}GB가 남습니다.` : '남는 메모리가 없습니다.'}
          </p>
        </div>
        <div className="flex flex-wrap items-center gap-x-3.5 gap-y-2.5">
          <Link to={cardProductsPath(card, cards)} aria-label={`${card.name} 제품 보기`} className={`${buttonClass} max-sm:w-full`}>
            제품 보기
          </Link>
          {isRadeon(card) && <p className="text-sm break-keep text-dim">라데온은 프로그램에 따라 설정이 더 필요할 수 있습니다.</p>}
        </div>
      </div>
    </div>
  )
}

function OtherCard({ title, card, level, cards }: CardProps & { title: string }) {
  return (
    <Link to={cardProductsPath(card, cards)} className="flex items-center gap-4 rounded-xl border px-4 py-3.5 hover:border-mute md:px-5 md:py-4.5">
      <span className="w-27 shrink-0 rounded-lg bg-panel p-1.5">
        <CardTile kind={modelCardKind(card)} />
      </span>
      <span className="min-w-0">
        <span className="block text-sm font-semibold text-dim">{title}</span>
        <span className="block text-lg font-semibold break-keep">{card.name}</span>
        <span className="flex flex-wrap items-center gap-x-2 font-semibold">
          <span className="tabular-nums">{priceText(card)}</span>
          <span className="text-sm">
            <ModelStock model={card} />
          </span>
        </span>
        <span className="block text-sm text-dim">{spare(card, level)}GB 남음</span>
      </span>
    </Link>
  )
}

/** 휴대폰에서는 줄 전체를 누른다. 링크 하나를 줄 크기로 늘려 화면 읽기 프로그램에는 PC와 같게 읽힌다 */
function CardRow({ card, level, cards }: CardProps) {
  return (
    <li className="relative grid grid-cols-[minmax(0,1fr)_auto_auto] items-center gap-x-2 gap-y-1.5 py-3.5 md:min-h-14 md:grid-cols-[200px_160px_minmax(0,1fr)_120px_70px_auto] md:gap-x-5 md:py-1.5">
      <p className="font-semibold">{card.name}</p>
      <MemoryBar card={card} level={level} className="h-2 max-md:order-1 max-md:col-span-3" />
      <p className="text-sm tabular-nums text-dim max-md:order-1 max-md:col-span-3">
        {card.memoryGb}GB 중 {spare(card, level)}GB 남음{!isRoomy(card, level) && ', 빠듯함'}
      </p>
      <p className={`font-semibold tabular-nums ${card.inStockCount === 0 ? 'text-dim' : ''}`}>{priceText(card)}</p>
      <p className="text-sm font-semibold">{card.inStockCount > 0 && <ModelStock model={card} />}</p>
      <Link
        to={cardProductsPath(card, cards)}
        aria-label={`${card.name} 제품 보기`}
        className={`inline-flex items-center text-sm max-md:absolute max-md:inset-0 md:min-h-11 ${linkClass}`}
      >
        <span className="max-md:sr-only">제품 보기</span>
      </Link>
    </li>
  )
}

/** 막대 전체가 카드의 메모리이고 찬 부분이 쓰는 양이다. 같은 내용을 옆에 글로 쓴다 */
function MemoryBar({ card, level, className }: { card: ModelCard; level: AiLevel; className: string }) {
  return (
    <div aria-hidden="true" className={`overflow-hidden rounded-[3px] bg-line ${className}`}>
      <div className={`h-full ${isRoomy(card, level) ? 'bg-accent' : 'bg-mute'}`} style={{ width: `${(level.used / card.memoryGb) * 100}%` }} />
    </div>
  )
}

function priceText(card: ModelCard) {
  if (card.inStockCount === 0) return soldOutText(card)
  return card.lowestPrice ? formatWon(card.lowestPrice) : '가격 정보 없음'
}
