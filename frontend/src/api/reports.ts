import { keepPreviousData, useIsMutating, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import type { WriteKind } from './boards'
import { api, type Page, type Schemas } from './client'

type ReportInput = Schemas['ReportRequestDto']

export type ReportReason = ReportInput['reason']

/** 신고 이유의 이름은 여기에만 둔다. 백엔드(ReportReason)에 값이 늘면 타입 오류가 난다 (#265) */
export const REASON_NAMES: Record<ReportReason, string> = {
  SPAM: '광고·도배',
  ABUSE: '욕설·비방',
  PRIVACY: '개인정보 노출',
  COPYRIGHT: '저작권 침해',
  ILLEGAL: '불법 정보',
  OTHER: '기타',
}

export const REASONS = Object.keys(REASON_NAMES) as ReportReason[]

/** 신고 (#265). 이메일이 메모리에 남지 않게 useMutation에 담지 않는다 */
export const sendReport = (kind: WriteKind, id: number, input: ReportInput) =>
  api<null>(`/api/v1/${kind}/${id}/reports`, { method: 'POST', body: JSON.stringify(input) })

/** 관리자가 보는 신고된 글이나 댓글 하나. 신고 여러 건이 묶여 있다 (#267) */
export type ReportedPost = Schemas['ReportedPostDto']

export type ReportResult = Schemas['ReportResolveRequestDto']['result']

export function useAdminReports(page: number) {
  return useQuery({
    queryKey: ['admin-reports', page],
    queryFn: () => api<Page<ReportedPost>>(`/api/v1/admin/reports?page=${page}`),
    placeholderData: keepPreviousData,
  })
}

const resolveKey = (kind: WriteKind, id: number) => ['resolve-report', kind, id]

/** 처리하는 중인지. 다른 신고를 보다가 돌아와도 안다 */
export const useResolving = (kind: WriteKind, id: number) => useIsMutating({ mutationKey: resolveKey(kind, id) }) > 0

/** 신고 처리. DELETED는 글이나 댓글도 지운다 */
export function useResolveReport(kind: WriteKind, id: number) {
  const client = useQueryClient()
  return useMutation({
    mutationKey: resolveKey(kind, id),
    mutationFn: (result: ReportResult) =>
      api<null>(`/api/v1/admin/${kind}/${id}/reports/resolve`, { method: 'POST', body: JSON.stringify({ result }) }),
    onSettled: (_data, _error, result) => {
      client.invalidateQueries({ queryKey: ['admin-reports'] })
      if (result === 'DELETED') client.invalidateQueries({ predicate: ({ queryKey: [name] }) => name === 'boards' || name === 'board' || name === 'comments' })
    },
  })
}
