/**
 * 글이나 댓글을 고치거나 지울 때 묻는 비밀번호 (#261, #364).
 * guest: 비회원이 쓸 때 정한 것. 누가 지우든(소셜 회원도) 항상 묻는다 (#230)
 * account: 작성자의 계정 비밀번호
 */
export type PasswordKind = 'guest' | 'account'

/** 무엇을 넣어야 하는지. 뒤에 할 일을 붙여 쓴다 */
export const ASK: Record<PasswordKind, string> = { guest: '쓸 때 정한 비밀번호', account: '로그인할 때 쓰는 비밀번호' }

/** 고치던 댓글. 확인 창에서 맞은 비밀번호(비회원 댓글이면 댓글 비밀번호, 내 댓글이면 계정 비밀번호 #364)는 화면의 메모리에만 둔다 */
export type CommentDraft = { content: string; guestPassword?: string; accountPassword?: string }

/** 고치기를 연 때의 내용. password는 묻지 않았으면 null */
export function startDraft(content: string, guest: boolean, password: string | null): CommentDraft {
  if (password === null) return { content }
  return guest ? { content, guestPassword: password } : { content, accountPassword: password }
}
