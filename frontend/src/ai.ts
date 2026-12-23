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
    name: '채팅·글쓰기·코딩',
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
      { name: '선명하게', short: '선명한 그림', does: '글자와 손 표현이 더 좋아요', model: 'FLUX.1 dev 용량을 줄인 판(FP8)', min: 16, roomy: 16, used: 15 },
      { name: '원본 그대로', short: '원본 화질 그림', does: '화질을 줄이지 않고', model: 'FLUX.1 dev 원본(FP16)', min: 24, roomy: 32, used: 24 },
    ],
  },
]

export const isRoomy = (card: ModelCard, level: AiLevel) => card.memoryGb >= level.roomy

/** 돌아가는 카드를 넉넉한 것, 재고 있는 것, 싼 것 순서로 */
export function recommend(cards: ModelCard[], level: AiLevel, onlyInStock: boolean): ModelCard[] {
  const price = (card: ModelCard) => card.lowestPrice ?? Number.MAX_SAFE_INTEGER
  return cards
    .filter((card) => card.memoryGb >= level.min && (!onlyInStock || card.inStockCount > 0))
    .toSorted(
      (a, b) =>
        Number(isRoomy(b, level)) - Number(isRoomy(a, level)) ||
        Number(b.inStockCount > 0) - Number(a.inStockCount > 0) ||
        price(a) - price(b),
    )
}

/** 이 카드로 할 수 있는 가장 높은 수준을 용도마다 하나씩. 예: 긴 글쓰기(빠듯해요), 작은 그림 */
export function aiAbility(card: ModelCard): string {
  const able = AI_USES.flatMap(({ levels }) => {
    const level = levels.findLast((l) => card.memoryGb >= l.min)
    return level ? [level.short + (isRoomy(card, level) ? '' : '(빠듯해요)')] : []
  })
  return able.join(', ') || '메모리가 모자라요'
}
