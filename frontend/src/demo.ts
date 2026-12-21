/** 배포되는 사이트는 예시 데이터로만 운영한다 (ADR 0020). 개발 화면에는 실제로 수집한 데이터가 나올 수 있어 안내하지 않는다 */
export const isDemo = () => import.meta.env.PROD
