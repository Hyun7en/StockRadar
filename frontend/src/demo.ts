/** 배포되는 사이트는 예시 데이터로만 운영한다 (ADR 0020). 개발 화면에는 실제로 수집한 데이터가 나올 수 있어 안내하지 않는다 */
export const isDemo = () => import.meta.env.PROD

/** 재입고 알림을 한 번 보내면 관심 등록이 자동으로 해제되는 상품 (DemoCleanupScheduler와 같은 주소 규칙, #201) */
export const isTrialProduct = (productUrl: string) => isDemo() && productUrl.endsWith('-fast')

/** 네이버는 검수를 받기 전에는 등록해 둔 아이디만 로그인할 수 있어, 방문자가 눌러도 실패한다 (ADR 0021) */
export const isProviderHidden = (provider: string) => isDemo() && provider === 'naver'
