import { useLocation } from 'react-router'

/** 글을 열기 전에 보던 목록의 주소 */
export const useListPath = () => (useLocation().state as { list?: string } | null)?.list ?? '/boards'
