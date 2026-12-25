export type Theme = 'light' | 'dark'

/** 고른 화면을 기억하는 localStorage 키. index.html의 첫 스크립트도 같은 키를 읽는다 */
const KEY = 'theme'

/** 휴대폰 브라우저의 주소창 색. index.css의 page와 같은 값 */
const PAGE_COLOR: Record<Theme, string> = { light: '#ffffff', dark: '#0e1320' }

/** 브라우저 탭의 아이콘 (public/) */
const TAB_ICON: Record<Theme, string> = { light: '/logo.svg', dark: '/logo-dark.svg' }

/** 지금 화면. 처음 값은 화면이 그려지기 전에 index.html의 스크립트가 정한다 (다른 색이 번쩍이지 않게) */
export const currentTheme = (): Theme => (document.documentElement.dataset.theme === 'dark' ? 'dark' : 'light')

export function changeTheme(theme: Theme) {
  document.documentElement.dataset.theme = theme
  document.querySelector('meta[name="theme-color"]')?.setAttribute('content', PAGE_COLOR[theme])
  document.querySelector('link[rel="icon"]')?.setAttribute('href', TAB_ICON[theme])
  try {
    localStorage.setItem(KEY, theme)
  } catch {
    // 저장소를 막은 브라우저: 이번 화면만 바뀌고 다음에는 밝은 화면으로 열린다
  }
}
