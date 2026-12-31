/** 글자를 넣는 칸에 커서가 있는지. 있으면 다른 줄이 지워져도 커서를 옮기지 않는다. 지워진 줄(within) 안의 칸은 곧 사라지므로 빼고 본다 */
export function isTyping(within?: Element | null) {
  const active = document.activeElement
  return (active instanceof HTMLInputElement || active instanceof HTMLTextAreaElement) && !within?.contains(active)
}
