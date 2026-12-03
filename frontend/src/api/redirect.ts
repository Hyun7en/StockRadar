/** 라우터 밖으로 페이지를 옮긴다 (서버가 리다이렉트하는 주소). 테스트에서 바꿔 끼우려고 따로 둔다 */
export function redirectTo(url: string) {
  window.location.assign(url)
}
