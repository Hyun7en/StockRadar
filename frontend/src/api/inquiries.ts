import { useIsMutating, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api, isAlreadyDone, type Schemas } from './client'

/** 문의 카테고리 (CustomerInquiryUserRequestDto.category) */
export const INQUIRY_CATEGORIES: Record<number, string> = {
  1: '일반 문의',
  2: '기술 지원',
  3: '결제 관련',
  4: '피드백',
  5: '기타',
}

export const categoryLabel = (category: number) => INQUIRY_CATEGORIES[category] ?? '기타'

export type InquiryInput = Schemas['CustomerInquiryUserRequestDto']

/** 관리자용 문의. inquiryStatus: 0 미처리, 1 답변 완료 */
export type AdminInquiry = Schemas['CustomerInquiryProcessingResponseDto']

export type AnswerInput = Schemas['CustomerInquiryProcessingRequestDto']

export function useSubmitInquiry() {
  return useMutation({
    mutationFn: (input: InquiryInput) =>
      api<Schemas['CustomerInquiryResponseDto']>('/api/v1/inquiries', { method: 'POST', body: JSON.stringify(input) }),
  })
}

/** 답변하지 않은 문의 목록 */
export function useAdminInquiries() {
  return useQuery({ queryKey: ['admin-inquiries'], queryFn: () => api<AdminInquiry[]>('/api/v1/admin/inquiries') })
}

export function useAdminInquiry(inquiryId: number) {
  return useQuery({
    queryKey: ['admin-inquiry', inquiryId],
    queryFn: () => api<AdminInquiry>(`/api/v1/admin/inquiries/${inquiryId}`),
  })
}

const answerKey = (inquiryId: number) => ['answer-inquiry', inquiryId]

/** 답변을 보내는 중인지. 다른 문의를 보다가 돌아와도 안다 */
export const useAnswering = (inquiryId: number) => useIsMutating({ mutationKey: answerKey(inquiryId) }) > 0

export function useAnswerInquiry(inquiryId: number) {
  const client = useQueryClient()
  return useMutation({
    mutationKey: answerKey(inquiryId),
    mutationFn: (input: AnswerInput) =>
      api<Schemas['InquiryAnswerResultDto']>(`/api/v1/admin/inquiries/${inquiryId}/answer`, {
        method: 'POST',
        body: JSON.stringify(input),
      }),
    onSuccess: () => {
      client.setQueryData<AdminInquiry>(['admin-inquiry', inquiryId], (inquiry) => inquiry && { ...inquiry, inquiryStatus: 1 })
      client.invalidateQueries({ queryKey: ['admin-inquiries'] })
    },
    // 다른 창에서 먼저 답변했으면 목록과 내용을 다시 받는다
    onError: (e) => {
      if (!isAlreadyDone(e)) return
      client.invalidateQueries({ queryKey: ['admin-inquiries'] })
      client.invalidateQueries({ queryKey: ['admin-inquiry', inquiryId] })
    },
  })
}
