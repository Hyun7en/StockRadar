import { useSearchParams } from 'react-router'

/** 주소의 ?page= (0부터). 잘못된 값이면 첫 쪽 */
export function usePageParam(): number {
  const page = Number(useSearchParams()[0].get('page'))
  return Number.isInteger(page) && page > 0 ? page : 0
}
