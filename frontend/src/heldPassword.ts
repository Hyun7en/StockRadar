/**
 * 확인 창에서 맞은 비밀번호를 글 수정 화면으로 넘긴다 (#261). 비회원 글의 비밀번호이거나, 내 글이면 계정 비밀번호다 (#364).
 * 메모리에만 둔다. 주소, 라우터 state(브라우저 기록에 남는다), 저장소에 넣지 않으므로 새로고침하면 다시 묻는다.
 * 다른 글의 수정에 쓰이지 않게 글 번호와 함께 들고, 수정 화면이 열리면 바로 비운다
 */
let held: { boardId: number; password: string } | null = null

export const holdPassword = (boardId: number, password: string) => {
  held = { boardId, password }
}

export const heldPassword = (boardId: number) => (held?.boardId === boardId ? held.password : null)

export const dropPassword = () => {
  held = null
}
