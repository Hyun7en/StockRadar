import type { WriteKind } from './boards'
import { api, type Schemas } from './client'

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
