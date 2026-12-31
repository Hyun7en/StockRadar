import type { ModelCard } from './api/cards'

/**
 * AI 작업에 필요한 그래픽 메모리(GB). 대략의 값이고 화면에도 그렇게 알린다 (#253).
 * - 채팅·글쓰기·코딩: Ollama qwen3 Q4_K_M 파일 크기(8B 5.2, 14B 9.3, 32B 20)에 대화에 쓰는 공간을 더한 값
 * - 그림 만들기: FLUX.1 dev는 공개된 파일 크기(FP16 약 23.8)와 FP8 안내(약 15), SDXL은 대략의 값
 */
export type AiLevel = {
  name: string
  /** 비교 화면의 "AI로 할 수 있는 일"에 쓰는 짧은 말 */
  short: string
  does: string
  model: string
  /** 이만큼부터 돌아간다 */
  min: number
  /** 이만큼이면 넉넉하다 */
  roomy: number
  /** 실제로 쓰는 양 */
  used: number
}

export const AI_USES: { id: string; name: string; levels: AiLevel[] }[] = [
  {
    id: 'chat',
    name: '채팅, 글쓰기, 코딩',
    levels: [
      { name: '가볍게', short: '짧은 질문', does: '짧은 질문, 요약, 번역', model: '80억 매개변수(8B) 모델', min: 8, roomy: 8, used: 7 },
      { name: '똑똑하게', short: '긴 글쓰기', does: '긴 글쓰기, 코드 작성 도움', model: '140억 매개변수(14B) 모델', min: 12, roomy: 16, used: 11 },
      { name: '아주 똑똑하게', short: '어려운 코드', does: '어려운 코드, 긴 문서 분석', model: '320억 매개변수(32B) 모델', min: 24, roomy: 32, used: 22 },
    ],
  },
  {
    id: 'image',
    name: '그림 만들기',
    levels: [
      { name: '가볍게', short: '작은 그림', does: '1024픽셀 그림 한 장씩', model: 'SDXL', min: 8, roomy: 8, used: 7 },
      { name: '선명하게', short: '선명한 그림', does: '글자와 손을 더 잘 그립니다', model: 'FLUX.1 dev 용량을 줄인 판(FP8)', min: 16, roomy: 16, used: 15 },
      { name: '원본 그대로', short: '원본 화질 그림', does: '화질을 줄이지 않습니다', model: 'FLUX.1 dev 원본(FP16)', min: 24, roomy: 32, used: 24 },
    ],
  },
]

export const isRoomy = (card: ModelCard, level: AiLevel) => card.memoryGb >= level.roomy

/** 쓰고 남는 메모리(GB) */
export const spare = (card: ModelCard, level: AiLevel) => card.memoryGb - level.used

export const isRadeon = (card: ModelCard) => card.slug.startsWith('rx')

export type Recommendation = {
  /** 먼저 볼 카드와 까닭. 살 수 있는 카드가 없으면 null */
  first: { card: ModelCard; reason: string } | null
  /** 옆에 두는 다른 선택. 맞는 카드가 없는 것은 뺀다 */
  others: { title: string; card: ModelCard }[]
  /** 위에 나오지 않은 카드. 넉넉한 것, 빠듯한 것, 품절 순서이고 그 안에서는 싼 것부터 */
  rest: ModelCard[]
}

/** 돌아가는 카드 가운데 먼저 볼 것을 고른다 (#357). 가격을 모르는 카드는 싸다고 할 수 없어 나머지에만 넣는다 */
export function recommend(cards: ModelCard[], level: AiLevel, onlyInStock: boolean): Recommendation {
  const price = (card: ModelCard) => card.lowestPrice ?? Number.MAX_SAFE_INTEGER
  const inStock = (card: ModelCard) => card.inStockCount > 0
  const able = cards
    .filter((card) => card.memoryGb >= level.min && (!onlyInStock || inStock(card)))
    .toSorted(
      (a, b) =>
        Number(inStock(b)) - Number(inStock(a)) || Number(isRoomy(b, level)) - Number(isRoomy(a, level)) || price(a) - price(b),
    )
  const buyable = able.filter((card) => inStock(card) && card.lowestPrice !== null).toSorted((a, b) => price(a) - price(b))
  const roomy = buyable.filter((card) => isRoomy(card, level))
  const first = roomy[0] ?? buyable[0]
  if (!first) return { first: null, others: [], rest: able }

  const [title, next] = isRadeon(first)
    ? ['지포스로 고르면', roomy.find((card) => !isRadeon(card))]
    : ['다음으로 싼 카드', roomy[1]]
  const bigger = buyable.find((card) => card.memoryGb > first.memoryGb && card !== next)
  const others = [
    { title, card: next },
    { title: '메모리를 더 넉넉하게', card: bigger },
  ].flatMap(({ title, card }) => (card ? [{ title, card }] : []))

  return {
    first: { card: first, reason: reasonFor(first, level, cards) },
    others,
    rest: able.filter((card) => card !== first && others.every((o) => o.card !== card)),
  }
}

function reasonFor(first: ModelCard, level: AiLevel, cards: ModelCard[]): string {
  if (!isRoomy(first, level)) return '지금 살 수 있는 카드 중에 가장 쌉니다. 메모리는 빠듯합니다'
  const roomy = cards.filter((card) => isRoomy(card, level))
  if (roomy.length === 1) return '이 작업에 넉넉한 카드는 이것뿐입니다'
  if (roomy.filter((card) => card.inStockCount > 0).length === 1) return '지금 살 수 있는 넉넉한 카드는 이것뿐입니다'
  return level.min === level.roomy ? '이 작업을 할 수 있는 카드 중에 가장 쌉니다' : '넉넉한 카드 중에 가장 쌉니다'
}

/** 이 카드로 할 수 있는 가장 높은 수준을 용도마다 하나씩. 예: 긴 글쓰기(빠듯해요), 작은 그림 */
export function aiAbility(card: ModelCard): string {
  const able = AI_USES.flatMap(({ levels }) => {
    const level = levels.findLast((l) => card.memoryGb >= l.min)
    return level ? [level.short + (isRoomy(card, level) ? '' : '(빠듯해요)')] : []
  })
  return able.join(', ') || '메모리가 모자라요'
}
