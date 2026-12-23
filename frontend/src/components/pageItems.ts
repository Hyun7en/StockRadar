/** 번호는 최대 7칸. 휴대폰 너비에서도 이전·다음과 한 줄에 들어간다 (#224) */
const SLOTS = 7

/**
 * 보여 줄 페이지(0부터). 처음·끝과 지금 페이지 앞뒤 하나를 두고 사이는 null(…)로 줄인다.
 * 처음이나 끝에 가까우면 그쪽 번호를 더 보여 줘 늘 7칸이다.
 */
export function pageItems(current: number, total: number): (number | null)[] {
  if (total <= SLOTS) return Array.from({ length: total }, (_, i) => i)
  const start = Math.min(Math.max(current - 1, 2), total - 5)
  const end = start + 2
  const middle = [start, start + 1, end]
  return [0, start === 2 ? 1 : null, ...middle, end === total - 3 ? total - 2 : null, total - 1]
}
