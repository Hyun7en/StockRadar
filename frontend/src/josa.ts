/** 이름 뒤에 붙일 "로"나 "으로". 받침이 없거나 ㄹ이면 "로". 영문과 숫자로 끝나면 읽는 소리를 알 수 없어 둘 다 쓴다 */
export function ro(name: string) {
  const code = name.charCodeAt(name.length - 1) - 0xac00
  if (!(code >= 0 && code < 11172)) return '(으)로'
  return code % 28 === 0 || code % 28 === 8 ? '로' : '으로'
}
