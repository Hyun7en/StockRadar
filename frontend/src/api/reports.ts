import { keepPreviousData, useIsMutating, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { refreshAdminTodo } from './admin'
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

/** 처리한 신고나 관리자가 신고 없이 지운 것. 같은 글이나 댓글은 한 줄이고 결과와 때는 마지막 것이다 (#352, #353) */
export type HandledReport = Schemas['HandledReportDto']

export type ReportResult = Schemas['ReportResolveRequestDto']['result']

/** 두 목록. 처리하면 이 아래를 모두 다시 받는다 */
const LISTS = ['admin-reports']

export function useAdminReports(page: number) {
  return useQuery({
    queryKey: [...LISTS, 'open', page],
    queryFn: () => api<Page<ReportedPost>>(`/api/v1/admin/reports?page=${page}`),
    placeholderData: keepPreviousData,
  })
}

/** 처리한 신고와 관리자가 지운 것. 최근에 처리하거나 지운 것부터 */
export function useHandledReports(page: number, enabled: boolean) {
  return useQuery({
    queryKey: [...LISTS, 'done', page],
    queryFn: () => api<Page<HandledReport>>(`/api/v1/admin/reports/done?page=${page}`),
    placeholderData: keepPreviousData,
    enabled,
  })
}

const resolveKey = (kind: WriteKind, id: number) => ['resolve-report', kind, id]

/** 처리하거나 되살리는 중인지. 다른 신고를 보다가 돌아와도 안다 */
export const useResolving = (kind: WriteKind, id: number) => useIsMutating({ mutationKey: resolveKey(kind, id) }) > 0

/** 지우거나 되살리면 커뮤니티의 글과 댓글도 다시 받는다 */
const isCommunity = ({ queryKey: [name] }: { queryKey: readonly unknown[] }) => name === 'boards' || name === 'board' || name === 'comments'

/** 신고 처리. DELETED는 글이나 댓글도 지운다 */
export function useResolveReport(kind: WriteKind, id: number) {
  const client = useQueryClient()
  return useMutation({
    mutationKey: resolveKey(kind, id),
    mutationFn: (result: ReportResult) =>
      api<null>(`/api/v1/admin/${kind}/${id}/reports/resolve`, { method: 'POST', body: JSON.stringify({ result }) }),
    onSettled: (_data, _error, result) => {
      client.invalidateQueries({ queryKey: LISTS })
      refreshAdminTodo(client)
      if (result === 'DELETED') client.invalidateQueries({ predicate: isCommunity })
    },
  })
}

/** 관리자가 지운 글이나 댓글 되살리기 (#353) */
export function useRestore(kind: WriteKind, id: number) {
  const client = useQueryClient()
  return useMutation({
    mutationKey: resolveKey(kind, id),
    mutationFn: () => api<null>(`/api/v1/admin/${kind}/${id}/restore`, { method: 'POST' }),
    onSettled: () => {
      client.invalidateQueries({ queryKey: LISTS })
      client.invalidateQueries({ predicate: isCommunity })
    },
  })
}
