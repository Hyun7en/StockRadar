export type AnswerDraft = { title: string; content: string }

/**
 * 관리자가 쓰고 아직 보내지 않은 답변 (#267). 문의 번호 → 답변.
 * 다른 문의나 다른 화면에 다녀와도 남아 있게 화면 밖에 둔다. 보내거나 비우면 지우고, 로그인과 로그아웃 때 모두 비운다
 */
export const answerDrafts = new Map<number, AnswerDraft>()
