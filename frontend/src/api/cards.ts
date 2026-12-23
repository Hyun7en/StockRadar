import { useQuery } from '@tanstack/react-query'
import { api, type Schemas } from './client'
import type { CardKind } from './products'

/** 비교하고 고르는 단위. 모델이 같아도 메모리 용량이 다르면 다른 카드다 (#253) */
export type ModelCard = Schemas['ModelCardDto']

export function useCards() {
  return useQuery({
    queryKey: ['product-models', 'cards'],
    queryFn: () => api<ModelCard[]>('/api/v1/product-models/cards'),
    staleTime: 60_000, // 사양은 그대로지만 재고 수와 최저가는 바뀐다
  })
}

/** 주소에 쓰는 이름. 예: rtx5060ti-16 */
export const cardId = (card: ModelCard) => `${card.slug}-${card.memoryGb}`

/** 이 모델로 나온 용량. 둘 이상일 때만 목록에서 고른다 */
export const memoryChoices = (cards: ModelCard[], slug: string) => {
  const own = cards.filter((c) => c.slug === slug).map((c) => c.memoryGb)
  return own.length > 1 ? own : []
}

/** 이 카드의 상품 목록. 용량이 둘인 모델은 용량까지 고른다 */
export const cardProductsPath = (card: ModelCard, cards: ModelCard[]) =>
  `/products/${card.slug}${memoryChoices(cards, card.slug).length ? `?memory=${card.memoryGb}` : ''}`

const DEFAULT_CARDS = ['rtx5070-12', 'rtx5060ti-16', 'rx9070xt-16']

/** 주소의 카드 세 개. 모델 이름만 있으면 그 모델의 첫 용량이고, 없는 카드와 앞 칸에 이미 있는 카드는 처음 값으로 채운다 */
export function comparedCards(cards: ModelCard[], asked: string[]): ModelCard[] {
  const find = (id?: string) => cards.find((c) => cardId(c) === id || c.slug === id)
  const picked = DEFAULT_CARDS.map((_, i) => find(asked[i])).map((card, i, all) => (all.indexOf(card) === i ? card : undefined))
  const spare = DEFAULT_CARDS.map(find).filter((card) => !picked.includes(card))
  return picked.map((card) => card ?? spare.shift()).filter((card) => card !== undefined)
}

/** 가장 좋은 값(여럿일 수 있다). 비교할 값이 모두 같으면 없다. null은 비교하지 않는다 */
export function bestValue(values: (number | null)[], pick: 'min' | 'max'): number | null {
  const known = values.filter((v) => v !== null)
  return new Set(known).size < 2 ? null : Math[pick](...known)
}

/** 카드에는 상품 이름이 없어서 전력으로 그림의 크기를 고른다 */
export function modelCardKind({ powerWatts }: ModelCard): CardKind {
  if (powerWatts >= 300) return 'triple'
  return powerWatts <= 130 ? 'mini' : 'dual'
}
