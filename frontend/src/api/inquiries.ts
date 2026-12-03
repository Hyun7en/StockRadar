import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { api } from './client'

/** 문의 카테고리 (CustomerInquiryUserRequestDto.category) */
export const INQUIRY_CATEGORIES: Record<number, string> = {
  1: '일반 문의',
  2: '기술 지원',
  3: '결제 관련',
  4: '피드백',
  5: '기타',
}

export const categoryLabel = (category: number) => INQUIRY_CATEGORIES[category] ?? '기타'

export type InquiryInput = { title: string; category: number; content: string }

/** 관리자용 문의 (CustomerInquiryProcessingResponseDto). inquiryStatus: 0 미처리, 1 답변 완료 */
export type AdminInquiry = {
  inquiryId: number
  inquiryTitle: string
  inquiryCategory: number
  inquiryContent: string | null
  inquiryStatus: number
  createdAt: string
  memberEmail: string
}

export type AnswerInput = { processingTitle: string; processingContent: string }

export function useSubmitInquiry() {
  return useMutation({
    mutationFn: (input: InquiryInput) =>
      api<{ inquiryId: number }>('/api/v1/inquiries', { method: 'POST', body: JSON.stringify(input) }),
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

export function useAnswerInquiry(inquiryId: number) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (input: AnswerInput) =>
      api<null>(`/api/v1/admin/inquiries/${inquiryId}/answer`, { method: 'POST', body: JSON.stringify(input) }),
    onSuccess: () => {
      client.setQueryData<AdminInquiry>(['admin-inquiry', inquiryId], (inquiry) => inquiry && { ...inquiry, inquiryStatus: 1 })
      return client.invalidateQueries({ queryKey: ['admin-inquiries'] })
    },
  })
}
