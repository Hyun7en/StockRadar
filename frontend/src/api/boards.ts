import { keepPreviousData, useInfiniteQuery, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { useRef } from 'react'
import { refreshAdminTodo } from './admin'
import { api, isLoginNeeded, type Page, type Schemas } from './client'

/** 게시글. mine: 내가 쓴 글인지 (서버가 계산, 작성자 이메일은 오지 않는다) */
export type Board = Schemas['BoardResponseDto']

export type BoardCategory = Board['category']

/** 말머리 이름은 여기에만 둔다. 백엔드(BoardCategory)에 값이 늘면 타입 오류가 난다 (#255) */
export const CATEGORY_NAMES: Record<BoardCategory, string> = {
  RESTOCK: '재입고 제보',
  QUESTION: '질문',
  REVIEW: '후기',
  FREE: '자유',
}

export const CATEGORIES = Object.keys(CATEGORY_NAMES) as BoardCategory[]

export type Comment = Schemas['CommentResponseDto']

/** 새 댓글의 번호와 그 댓글이 있는 쪽 (#259) */
export type CreatedComment = Schemas['CommentCreatedDto']

export type BoardInput = Schemas['BoardRequestDto']

/** 회원은 content만, 비회원은 닉네임·비밀번호도 보낸다 (#230). parentId가 있으면 그 댓글의 답글이다 (#259) */
export type CommentInput = Pick<Schemas['CommentRequestDto'], 'content' | 'parentId' | 'guestNickname' | 'guestPassword'>

const json = (method: string, body: unknown): RequestInit => ({ method, body: JSON.stringify(body) })

/** 날짜만. 예: 12월 31일. 올해가 아니면 연도까지. day는 2026-12-31처럼 온다 */
export function formatDay(day: string, thisYear = new Date().getFullYear()): string {
  const [year, month, date] = day.split('-').map(Number)
  return `${year === thisYear ? '' : `${year}년 `}${month}월 ${date}일`
}

/** 서버 LocalDateTime(2026-12-02T10:15:30) → 2026-12-02 10:15 */
export const formatDateTime = (value: string) => value.slice(0, 16).replace('T', ' ')

/** 글과 댓글을 쓴 때 (#338). 오늘이면 06:30, 다른 날이면 2026.12.30 */
export function formatPostTime(value: string) {
  const today = new Date(value).toDateString() === new Date().toDateString()
  return today ? value.slice(11, 16) : value.slice(0, 10).replaceAll('-', '.')
}

/** 목록 조건. 비어 있으면 보지 않는다 */
export type BoardFilter = { category?: BoardCategory; model?: string; keyword?: string; page?: number }

export function useBoards({ category, model, keyword, page = 0 }: BoardFilter = {}, { enabled = true } = {}) {
  const query = new URLSearchParams({ page: String(page) })
  if (category) query.set('category', category)
  if (model) query.set('model', model)
  if (keyword) query.set('keyword', keyword)
  return useQuery({
    queryKey: ['boards', query.toString()],
    queryFn: () => api<Page<Board>>(`/api/v1/boards?${query}`),
    placeholderData: keepPreviousData,
    enabled,
  })
}

/** 최신 글을 쪽마다 이어 받는다 (글 화면의 "이어서 볼 글", #338) */
export function useNextBoards(category?: BoardCategory) {
  return useInfiniteQuery({
    queryKey: ['boards', 'next', category],
    queryFn: ({ pageParam }) => api<Page<Board>>(`/api/v1/boards?page=${pageParam}${category ? `&category=${category}` : ''}`),
    initialPageParam: 0,
    getNextPageParam: (last) => (last.last ? undefined : last.number + 1),
    placeholderData: keepPreviousData,
  })
}

/** 많이 이야기하는 모델: 최근 30일에 쓴 글이 많은 순으로 4개까지 (#338) */
export function useTalkedModels() {
  return useQuery({ queryKey: ['boards', 'models'], queryFn: () => api<Schemas['TalkedModelDto'][]>('/api/v1/boards/models') })
}

/**
 * 인기글: 최근 30일에 쓴 글 중 추천이 많은 순으로 5개까지 (#257).
 * 홈은 이 결과를 보고 나서 그리므로, 실패하면 다시 시도하지 않고 인기글 없이 그린다
 */
export function usePopularBoards() {
  return useQuery({
    queryKey: ['boards', 'popular'],
    queryFn: () => api<Board[]>('/api/v1/boards/popular'),
    retry: false,
  })
}

/**
 * 상세 조회는 서버에서 조회수를 올린다.
 * 수정 화면은 상세에서 넘어오며 받아 둔 글을 그대로 쓰도록 keepFresh로 다시 받지 않는다.
 */
export function useBoard(boardId: number, { keepFresh = false } = {}) {
  return useQuery({
    queryKey: ['board', boardId],
    queryFn: () => api<Board>(`/api/v1/boards/${boardId}`),
    staleTime: keepFresh ? Infinity : 0,
  })
}

export type MyBoard = Schemas['MyBoardDto']

export type MyComment = Schemas['MyCommentDto']

/** 내가 쓴 글 (#263). 글을 쓰거나 지우면 다른 글 목록과 함께 다시 받는다 */
export function useMyBoards(page: number) {
  return useQuery({
    queryKey: ['boards', 'mine', page],
    queryFn: () => api<Page<MyBoard>>(`/api/v1/members/me/boards?page=${page}`),
    placeholderData: keepPreviousData,
  })
}

/** 내가 쓴 댓글과 답글 (#263) */
export function useMyComments(page: number) {
  return useQuery({
    queryKey: ['comments', 'mine', page],
    queryFn: () => api<Page<MyComment>>(`/api/v1/members/me/comments?page=${page}`),
    placeholderData: keepPreviousData,
  })
}

/** 글에 붙은 사진 (#277) */
export type BoardImage = Schemas['BoardImageDto']

export const imageUrl = (imageId: string) => `/api/v1/images/${imageId}`

/** 목록에 쓰는 작은 사진 (긴 쪽 240px, #338) */
export const smallImageUrl = (imageId: string) => `${imageUrl(imageId)}/small`

/** 사진을 올리고 번호를 받는다. 글을 저장할 때 그 번호로 붙인다. 원래 파일 이름은 보내지 않는다 */
export function useUploadImage() {
  return useMutation({
    gcTime: 0, // 사진을 메모리에 오래 두지 않는다
    mutationFn: (photo: Blob) => {
      const body = new FormData()
      body.append('file', photo, 'photo.jpg')
      return api<BoardImage>('/api/v1/images', { method: 'POST', body })
    },
  })
}

export function useCreateBoard() {
  const client = useQueryClient()
  return useMutation({
    mutationFn: (input: BoardInput) => api<{ boardId: number }>('/api/v1/boards', json('POST', input)),
    onSuccess: () => client.invalidateQueries({ queryKey: ['boards'] }),
  })
}

/** 비밀번호가 든 요청은 화면을 떠나면 바로 잊는다 (기본은 5분 동안 메모리에 둔다, #261) */
const forgetPassword = { gcTime: 0 }

export function useUpdateBoard(boardId: number) {
  const client = useQueryClient()
  return useMutation({
    ...forgetPassword,
    mutationFn: (input: BoardInput) => api<Board>(`/api/v1/boards/${boardId}`, json('PUT', input)),
    onSuccess: (board) => {
      client.setQueryData(['board', boardId], board)
      return client.invalidateQueries({ queryKey: ['boards'] })
    },
  })
}

export type WriteKind = 'boards' | 'comments'

/**
 * 비밀번호가 맞는지만 본다. 고치거나 지울 때 서버가 다시 확인한다 (#261).
 * 답을 받으면 바로 잊는다. 로그인이 끝난 것이면 화면 위의 안내(#226)가 이 요청을 보고 나오므로 남겨 둔다.
 * 그래서 창보다 오래 남는 곳에서 쓴다
 */
export function usePasswordCheck(kind: WriteKind, id: number) {
  const { mutateAsync, reset } = useMutation({
    ...forgetPassword,
    mutationFn: (password: string) => api<null>(`/api/v1/${kind}/${id}/password-check`, json('POST', { password })),
  })
  return async (password: string) => {
    try {
      await mutateAsync(password)
    } catch (e) {
      if (!isLoginNeeded(e)) reset()
      throw e
    }
    reset()
  }
}

export function useDeleteBoard(boardId: number) {
  const client = useQueryClient()
  return useMutation({
    ...forgetPassword,
    mutationFn: (password: string | null) => api<null>(`/api/v1/boards/${boardId}`, json('DELETE', { password })),
    // 상세 캐시는 지우지 않는다: 아직 그려진 상세 화면이 지운 글을 다시 요청하게 된다
    onSuccess: () => client.invalidateQueries({ queryKey: ['boards'] }),
  })
}

/** 관리자 삭제 (#205). 서버가 ADMIN만 허용한다 */
export function useAdminDeleteBoard(boardId: number) {
  const client = useQueryClient()
  return useMutation({
    mutationFn: () => api<null>(`/api/v1/admin/boards/${boardId}`, { method: 'DELETE' }),
    onSuccess: () => {
      refreshAdminTodo(client)
      return client.invalidateQueries({ queryKey: ['boards'] })
    },
  })
}

export function useComments(boardId: number, page: number) {
  return useQuery({
    queryKey: ['comments', boardId, page],
    queryFn: () => api<Page<Comment>>(`/api/v1/boards/${boardId}/comments?page=${page}`),
    placeholderData: keepPreviousData,
  })
}

/** 이 글의 댓글과 내 댓글을 다시 받는다 */
function useRefreshComments(boardId: number) {
  const client = useQueryClient()
  return () => client.invalidateQueries({ predicate: ({ queryKey: [name, of] }) => name === 'comments' && (of === boardId || of === 'mine') })
}

/** 댓글 수는 게시글을 다시 받지 않고 고친다 (다시 받으면 조회수가 오른다) */
export function useCommentChanged(boardId: number) {
  const client = useQueryClient()
  const refresh = useRefreshComments(boardId)
  return (delta: number) => {
    client.setQueryData<Board>(['board', boardId], (board) =>
      board && { ...board, commentCount: Math.max(board.commentCount + delta, 0) },
    )
    client.invalidateQueries({ queryKey: ['boards'] })
    return refresh()
  }
}

type Like = Schemas['BoardLikeDto']

/**
 * 추천과 취소 (#257). 누르면 받아 둔 글을 먼저 고치고 서버에 보낸다 (다시 받으면 조회수가 오른다).
 * 요청은 한 번에 하나만 보낸다. 보내는 동안 또 누르면 화면만 바꾸고, 답이 온 뒤 화면과 다를 때만 다시 보내서 마지막에 누른 상태로 끝난다.
 * 실패하면 서버가 마지막으로 알려 준 값으로 되돌리고 오류를 던진다
 */
export function useToggleLike(boardId: number) {
  const client = useQueryClient()
  const sending = useRef(false)
  const key = ['board', boardId]
  const shown = () => client.getQueryData<Board>(key)
  const show = ({ liked, likeCount }: Like) => client.setQueryData<Board>(key, (board) => board && { ...board, liked, likeCount })

  return async () => {
    await client.cancelQueries({ queryKey: key }) // 받는 중이던 글이 늦게 와서 누른 결과를 덮지 않게
    const before = shown()
    if (!before) return
    show({ liked: !before.liked, likeCount: before.likeCount + (before.liked ? -1 : 1) })
    if (sending.current) return

    sending.current = true
    let saved: Like = before
    try {
      while ((shown()?.liked ?? saved.liked) !== saved.liked) {
        saved = await api<Like>(`/api/v1/boards/${boardId}/like`, { method: saved.liked ? 'DELETE' : 'PUT' })
      }
    } finally {
      sending.current = false
      show(saved)
      client.invalidateQueries({ queryKey: ['boards'] })
    }
  }
}

export function useAddComment(boardId: number) {
  const changed = useCommentChanged(boardId)
  return useMutation({
    mutationFn: (input: CommentInput) => api<CreatedComment>(`/api/v1/boards/${boardId}/comments`, json('POST', input)),
    onSuccess: () => changed(1),
  })
}

/** 댓글과 답글 고치기 (#344). 고친 내용이 목록에 보일 때까지 저장 중이다 */
export function useEditComment(boardId: number, commentId: number) {
  const refresh = useRefreshComments(boardId)
  return useMutation({
    ...forgetPassword,
    mutationFn: (input: Schemas['CommentEditRequestDto']) => api<null>(`/api/v1/comments/${commentId}`, json('PUT', input)),
    onSuccess: refresh,
  })
}

/** 관리자용 비회원 작성 IP (#215). 버튼을 눌렀을 때만 요청한다. 3개월이 지나 지웠으면 ip가 null */
export function useGuestIp(kind: WriteKind, id: number, enabled: boolean) {
  return useQuery({
    queryKey: ['guest-ip', kind, id],
    queryFn: () => api<Schemas['GuestIpResponse']>(`/api/v1/admin/${kind}/${id}/ip`),
    enabled,
  })
}

export function useAdminDeleteComment(boardId: number) {
  const client = useQueryClient()
  const changed = useCommentChanged(boardId)
  return useMutation({
    mutationFn: (commentId: number) => api<null>(`/api/v1/admin/comments/${commentId}`, { method: 'DELETE' }),
    onSuccess: () => {
      refreshAdminTodo(client)
      return changed(-1)
    },
  })
}

export function useDeleteComment(boardId: number) {
  const changed = useCommentChanged(boardId)
  return useMutation({
    ...forgetPassword,
    mutationFn: ({ commentId, password }: { commentId: number; password: string | null }) =>
      api<null>(`/api/v1/comments/${commentId}`, json('DELETE', { password })),
    onSuccess: () => changed(-1),
  })
}
