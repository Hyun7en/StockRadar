import { useQuery, type QueryClient } from '@tanstack/react-query'
import { api, type Schemas } from './client'

const TODO = ['admin-todo']

/** 처리할 문의와 신고의 수 (#389). 헤더에 있어 다른 창에 다녀오면 다시 받지만, 부를 때마다 접속 기록이 남아(ADR 0030) 1분에 한 번까지만 받는다 */
export function useAdminTodo({ enabled }: { enabled: boolean }) {
  return useQuery({
    queryKey: TODO,
    queryFn: () => api<Schemas['AdminTodoDto']>('/api/v1/admin/todo'),
    refetchOnWindowFocus: true,
    staleTime: 60_000,
    enabled,
  })
}

/** 문의나 신고를 처리했거나 신고됐을 수 있는 글을 지웠을 때 부른다 */
export const refreshAdminTodo = (client: QueryClient) => void client.invalidateQueries({ queryKey: TODO })
