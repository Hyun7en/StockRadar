import { keepPreviousData, useIsMutating, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useEffect, useRef } from 'react'
import { refreshAdminTodo } from './admin'
import { api, isAlreadyDone, type Page, type Schemas } from './client'

/** 문의 분류 (CustomerInquiryUserRequestDto.category). 이름은 여기에만 있다. 자주 묻는 질문도 같은 이름으로 나눈다 */
export const INQUIRY_CATEGORIES = {
  1: '알림',
  2: '제품과 가격',
  3: '계정',
  4: '커뮤니티',
  5: '기타',
} as const

export type InquiryCategory = (typeof INQUIRY_CATEGORIES)[keyof typeof INQUIRY_CATEGORIES]

export const categoryLabel = (category: number): InquiryCategory => INQUIRY_CATEGORIES[category as keyof typeof INQUIRY_CATEGORIES] ?? '기타'

export type InquiryInput = Schemas['CustomerInquiryUserRequestDto']

/** 보낸 답변. mailStatus가 null이면 상태를 남기기 전에 보낸 답변이라 메일이 갔는지 모른다 (#336) */
export type InquiryAnswer = Schemas['InquiryAnswerDto']

/** 관리자용 문의. inquiryStatus: 0 미처리, 1 답변 완료. 객체 필드는 null이 올 수 있어도 타입에 나오지 않아 여기서 밝힌다 */
export type AdminInquiry = Omit<Schemas['CustomerInquiryProcessingResponseDto'], 'answer'> & { answer: InquiryAnswer | null }

export type AnswerInput = Schemas['CustomerInquiryProcessingRequestDto']

/** 내 문의의 목록과 새 답변의 수. 문의하거나 답변을 열어 보면 이 아래를 모두 다시 받는다 */
const MINE = ['my-inquiries']
const MY_URL = '/api/v1/members/me/inquiries'

export function useSubmitInquiry() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (input: InquiryInput) =>
      api<Schemas['CustomerInquiryResponseDto']>('/api/v1/inquiries', { method: 'POST', body: JSON.stringify(input) }),
    onSuccess: () => void client.invalidateQueries({ queryKey: MINE }),
  })
}

/** 내가 보낸 문의 (#342). 답변이 없으면 answer가 null이다 */
export type MyInquiry = Omit<Schemas['MyInquiryDto'], 'answer'> & { answer: Schemas['MyAnswerDto'] | null }

export type MyInquiryEdit = Schemas['MyInquiryEditDto']

export function useMyInquiries(page: number, category?: number) {
  return useQuery({
    queryKey: [...MINE, 'list', { page, category }],
    queryFn: () => api<Page<MyInquiry>>(`${MY_URL}?page=${page}${category ? `&category=${category}` : ''}`),
    placeholderData: keepPreviousData,
    refetchOnWindowFocus: true, // 아래의 새 답변 수와 함께. 수만 새로 받으면 줄은 답변 대기로 남는다
  })
}

/** 새 답변의 수와 내가 문의한 분류. 헤더에도 있어, 다른 창에 다녀오면 다시 받는다 */
export function useMyInquirySummary({ enabled = true } = {}) {
  return useQuery({
    queryKey: [...MINE, 'summary'],
    queryFn: () => api<Schemas['MyInquirySummaryDto']>(`${MY_URL}/summary`),
    refetchOnWindowFocus: true,
    enabled,
  })
}

/** 답변을 열어 봤다고 알린다. 그사이 고친 답변이 오면 화면도 그것으로 바뀐다 */
export function useReadAnswer() {
  const replace = useReplaceMine()
  return useMutation({ mutationFn: (inquiryId: number) => api<MyInquiry>(`${MY_URL}/${inquiryId}/read`, { method: 'POST' }), onSuccess: replace })
}

/** 답변이 오기 전에 문의를 고친다 */
export function useEditInquiry(inquiryId: number) {
  const replace = useReplaceMine()
  return useMutation({
    mutationFn: (input: MyInquiryEdit) => api<MyInquiry>(`${MY_URL}/${inquiryId}`, { method: 'PUT', body: JSON.stringify(input) }),
    onSuccess: replace,
  })
}

/** 답변이 오기 전에 문의를 취소한다. 취소하면 지워진다. 목록은 부른 쪽이 useRefreshMine으로 다시 받는다 */
export function useCancelInquiry(inquiryId: number) {
  return useMutation({ mutationFn: () => api<null>(`${MY_URL}/${inquiryId}`, { method: 'DELETE' }) })
}

export function useRefreshMine() {
  const client = useQueryClient()
  return () => client.invalidateQueries({ queryKey: MINE })
}

/** 서버가 준 문의로 목록의 줄을 바로 바꾸고, 새 답변의 수까지 다시 받는다 */
function useReplaceMine() {
  const client = useQueryClient()
  const refresh = useRefreshMine()
  return (inquiry: MyInquiry) => {
    client.setQueriesData<Page<MyInquiry>>(
      { queryKey: [...MINE, 'list'] },
      (page) => page && { ...page, content: page.content.map((i) => (i.inquiryId === inquiry.inquiryId ? inquiry : i)) },
    )
    void refresh()
  }
}

/** 목록과 탭의 개수. 답변하거나 메일 상태가 바뀌면 이 아래를 모두 다시 받는다 */
const LISTS = ['admin-inquiries']
const detailKey = (inquiryId?: number) => ['admin-inquiry', inquiryId]

/** 답변하지 않은 문의 목록 */
export function useAdminInquiries(enabled: boolean) {
  return useQuery({ queryKey: [...LISTS, 'waiting'], queryFn: () => api<AdminInquiry[]>('/api/v1/admin/inquiries'), enabled })
}

/** 답변한 문의. 최근에 답변한 것부터 */
export function useAnsweredInquiries(page: number, enabled: boolean) {
  return useQuery({
    queryKey: [...LISTS, 'answered', page],
    queryFn: () => api<Page<AdminInquiry>>(`/api/v1/admin/inquiries/answered?page=${page}`),
    placeholderData: keepPreviousData,
    enabled,
  })
}

/** 답변할 문의와 메일을 못 보낸 답변의 수 */
export function useInquiryCounts() {
  return useQuery({ queryKey: [...LISTS, 'counts'], queryFn: () => api<Schemas['InquiryCountsDto']>('/api/v1/admin/inquiries/counts') })
}

const MAIL_POLL_MS = 3000
/** 볼 때마다 접속 기록이 남으므로(ADR 0030) 끝없이 다시 읽지 않는다 */
const MAIL_POLL_LIMIT_MS = 60_000

/** 문의 하나. 답변 메일을 보내는 중이면 결과가 나올 때까지 1분 동안 다시 읽는다 */
export function useAdminInquiry(inquiryId?: number) {
  const client = useQueryClient()
  const sendingSince = useRef<number>(undefined)
  const query = useQuery({
    queryKey: detailKey(inquiryId),
    queryFn: () => api<AdminInquiry>(`/api/v1/admin/inquiries/${inquiryId}`),
    enabled: inquiryId !== undefined,
    refetchInterval: ({ state }) => {
      if (state.data?.answer?.mailStatus !== 'SENDING') {
        sendingSince.current = undefined
        return false
      }
      sendingSince.current ??= Date.now()
      return Date.now() - sendingSince.current < MAIL_POLL_LIMIT_MS && MAIL_POLL_MS
    },
  })
  // 보내던 메일이 실패하면 목록과 탭에도 알린다
  const status = query.data?.answer?.mailStatus
  const before = useRef({ inquiryId, status })
  useEffect(() => {
    if (before.current.inquiryId === inquiryId && before.current.status === 'SENDING' && status === 'FAILED') client.invalidateQueries({ queryKey: LISTS })
    before.current = { inquiryId, status }
  }, [client, inquiryId, status])
  return query
}

const answerKey = (inquiryId: number) => ['answer-inquiry', inquiryId]

/** 답변을 보내는 중인지. 다른 문의를 보다가 돌아와도 안다 */
export const useAnswering = (inquiryId: number) => useIsMutating({ mutationKey: answerKey(inquiryId) }) > 0

export function useAnswerInquiry(inquiryId: number) {
  return useMutation({
    mutationKey: answerKey(inquiryId),
    mutationFn: (input: AnswerInput) =>
      api<AdminInquiry>(`/api/v1/admin/inquiries/${inquiryId}/answer`, { method: 'POST', body: JSON.stringify(input) }),
    ...useInquiryUpdate(inquiryId),
  })
}

/** 보낸 답변을 고친다. 메일은 다시 보내지 않는다 (#342) */
export function useEditAnswer(inquiryId: number) {
  return useMutation({
    mutationFn: (content: string) =>
      api<AdminInquiry>(`/api/v1/admin/inquiries/${inquiryId}/answer`, { method: 'PUT', body: JSON.stringify({ content }) }),
    ...useInquiryUpdate(inquiryId),
  })
}

/** 못 보낸 답변 메일을 다시 보낸다 */
export function useResendAnswerMail(inquiryId: number) {
  return useMutation({
    mutationFn: () => api<AdminInquiry>(`/api/v1/admin/inquiries/${inquiryId}/answer/mail`, { method: 'POST' }),
    ...useInquiryUpdate(inquiryId),
  })
}

/** 서버가 준 문의로 화면을 바꾼다. 다른 창에서 먼저 했으면 목록과 내용을 다시 받는다 */
function useInquiryUpdate(inquiryId: number) {
  const client = useQueryClient()
  return {
    onSuccess: (inquiry: AdminInquiry) => {
      client.setQueryData(detailKey(inquiryId), inquiry)
      client.invalidateQueries({ queryKey: LISTS })
      refreshAdminTodo(client)
    },
    onError: (e: Error) => {
      if (!isAlreadyDone(e)) return
      client.invalidateQueries({ queryKey: LISTS })
      client.invalidateQueries({ queryKey: detailKey(inquiryId) })
      refreshAdminTodo(client)
    },
  }
}
