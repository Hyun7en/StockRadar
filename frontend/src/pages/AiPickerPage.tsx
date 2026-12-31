import { Link, useSearchParams } from 'react-router'
import { AI_USES, isRoomy, recommend, type AiLevel } from '../ai'
import { cardId, cardProductsPath, modelCardKind, useCards, type ModelCard } from '../api/cards'
import { formatWon } from '../api/products'
import { CardTile } from '../components/CardArt'
import { chipClass, outlineButtonClass, selectedChipClass } from '../components/form'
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

  const shown = cards && recommend(cards, level, onlyInStock)

  return (
    <section className="space-y-7">
      <div className="space-y-1.5">
        {/* 휴대폰에서 글꼴을 받기 전에도 한 줄에 들어가는 크기. 두 줄이었다가 한 줄이 되면 아래가 밀린다 */}
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em] break-keep max-sm:text-[28px]">AI용 그래픽카드 고르기</h1>
        <p className="break-keep text-dim">하고 싶은 것을 고르면 필요한 그래픽 메모리와 맞는 카드를 보여 드려요.</p>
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

      <div className="space-y-4">
        <div className="space-y-1">
          <div className="flex flex-wrap items-center justify-between gap-x-6 gap-y-2">
            <h2 className="text-[22px] font-semibold tracking-tight break-keep">
              {level.min === level.roomy ? `메모리 ${level.min}GB 이상이면 됩니다` : `메모리 ${level.min}GB부터, ${level.roomy}GB면 넉넉합니다`}
            </h2>
            <label className="flex min-h-11 cursor-pointer items-center gap-2.5 text-[15px]">
              <input type="checkbox" className="size-4.5" checked={onlyInStock} onChange={(e) => change({ stock: e.target.checked })} />
              재고 있는 것만
            </label>
          </div>
          <p className="text-sm break-keep text-dim">필요한 메모리는 대략의 값이고 프로그램과 설정에 따라 다릅니다.</p>
        </div>

        {error ? (
          <LoadError error={error} />
        ) : !cards || !shown ? (
          <ul className="divide-y border-y">
            {Array.from({ length: 6 }, (_, i) => (
              <li key={i} className="h-54 md:h-28">
                {i === 0 && <span className="sr-only">불러오는 중…</span>}
              </li>
            ))}
          </ul>
        ) : shown.length > 0 ? (
          <ul aria-label="맞는 카드" className="divide-y border-y">
            {shown.map((card) => (
              <CardRow key={cardId(card)} card={card} level={level} cards={cards} />
            ))}
          </ul>
        ) : (
          <p className="border-y py-10 break-keep text-dim">
            맞는 카드가 지금은 모두 품절입니다. "재고 있는 것만"을 끄면 알림을 받을 카드를 고를 수 있어요.
          </p>
        )}
      </div>

      <section className="space-y-2 rounded-xl bg-panel p-6">
        <h2 className="text-lg font-semibold">고르기 전에 알아 두세요</h2>
        <ul className="list-disc space-y-1 pl-4.5 break-keep">
          <li>글쓰기 AI는 용량을 4비트로 줄인 파일을 기준으로 했습니다. 대화가 길어지면 메모리를 더 씁니다.</li>
          <li>메모리가 모자라도 돌아가는 경우가 있지만 많이 느려집니다.</li>
          <li>라데온(RX)은 프로그램에 따라 설정이 더 필요하거나 안 될 수 있습니다. 쓰려는 프로그램이 지원하는지 먼저 확인하세요.</li>
          <li>700억 매개변수(70B)급 모델은 이 목록의 카드 한 장에 다 들어가지 않습니다.</li>
        </ul>
      </section>
    </section>
  )
}

function CardRow({ card, level, cards }: { card: ModelCard; level: AiLevel; cards: ModelCard[] }) {
  const roomy = isRoomy(card, level)
  const largest = Math.max(...cards.map((c) => c.memoryGb))
  return (
    <li className="grid grid-cols-[130px_minmax(0,1fr)] items-center gap-x-4 gap-y-3 py-4 md:grid-cols-[104px_minmax(0,1fr)_minmax(0,340px)_130px_auto] md:gap-x-7">
      <div className="w-26 rounded-lg bg-panel px-1.5 py-2">
        <CardTile kind={modelCardKind(card)} />
      </div>
      <div>
        <p className="text-[17px] font-semibold">{card.name}</p>
        <p className={`text-sm font-semibold ${roomy ? 'text-accent' : 'text-dim'}`}>{roomy ? '넉넉해요' : '돌아가지만 빠듯해요'}</p>
      </div>
      <div className="space-y-1.5 max-md:col-span-2">
        {/* 막대의 길이는 카드의 메모리, 찬 부분은 쓰는 양. 같은 내용을 아래에 글로 쓴다 */}
        <div aria-hidden="true" className="h-3.5 overflow-hidden rounded-[3px] bg-line" style={{ width: `${(card.memoryGb / largest) * 100}%` }}>
          <div className={`h-full ${roomy ? 'bg-accent' : 'bg-mute'}`} style={{ width: `${(level.used / card.memoryGb) * 100}%` }} />
        </div>
        <p className="text-sm tabular-nums text-dim">
          메모리 {card.memoryGb}GB 중 약 {level.used}GB 사용
        </p>
      </div>
      <div className="font-semibold">
        {card.inStockCount > 0 && (
          <p className="text-lg tabular-nums">{card.lowestPrice ? formatWon(card.lowestPrice) : '가격 정보 없음'}</p>
        )}
        <p className="text-sm">
          <ModelStock model={card} />
        </p>
      </div>
      <Link to={cardProductsPath(card, cards)} aria-label={`${card.name} 상품 보기`} className={`${outlineButtonClass} justify-self-start`}>
        상품 보기
      </Link>
    </li>
  )
}
