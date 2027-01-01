import type { components } from './schema'

/**
 * 백엔드 DTO 타입. `npm run gen:api`가 openapi.json(백엔드 OpenApiSpecTest가 만든다)에서 생성한다 (#96).
 * 키는 Java 클래스 이름. 백엔드가 필드를 바꾸면 여기서 타입 오류가 난다
 */
export type Schemas = components['schemas']

/** 백엔드 공통 응답 형식 (global/response/ApiResponse) */
type ApiBody<T> = {
  success: boolean
  data: T
  message: string | null
  errorCode: string | null
}

/** 페이지 응답(PageResponse, #127). 모양은 생성된 스키마를 따르고 content만 제네릭으로 둔다 */
export type Page<T> = Omit<Schemas['PageResponseBoardResponseDto'], 'content'> & { content: T[] }

/** 실패 응답. 화면은 status나 errorCode(ERR-xxx)로 분기한다 */
export class ApiError extends Error {
  readonly status: number
  readonly errorCode: string | null

  constructor(status: number, message: string, errorCode: string | null) {
    super(message)
    this.status = status
    this.errorCode = errorCode
  }
}

/** 아이디·비밀번호가 틀린 로그인(LOGIN_FAILED). 이 401은 로그인이 끝난 것이 아니다 */
const LOGIN_FAILED = 'ERR-027'

/** 로그인이 끝났거나 로그인하지 않아 거절된 요청 (#226) */
export function isLoginNeeded(error: unknown): boolean {
  return error instanceof ApiError && error.status === 401 && error.errorCode !== LOGIN_FAILED
}

/** 글이나 댓글을 저장하지 못한 이유. 쓰다가 로그인이 풀렸으면 할 일을 말한다. 서버는 비회원 칸까지 함께 말하는데 회원이 쓰는 화면에는 그 칸이 없다 (#387) */
export function writeErrorMessage(error: Error): string {
  return isLoginNeeded(error) ? '로그인이 풀렸습니다. 새 탭에서 로그인한 뒤 다시 눌러 주세요.' : error.message
}

/** 다른 창이나 다른 사람이 먼저 처리했거나 지웠다 */
export function isAlreadyDone(error: unknown): boolean {
  return error instanceof ApiError && (error.status === 404 || error.status === 409)
}

/** 답변을 쓰는 사이 문의한 사람이 문의를 고쳤다 (INQUIRY_CHANGED). 고친 문의를 보고 다시 답할 수 있다 */
export function isInquiryChanged(error: unknown): boolean {
  return error instanceof ApiError && error.errorCode === 'ERR-053'
}

/** 비밀번호가 없는 회원의 본인 확인을 하지 않았거나 10분이 지났을 때 (#366) */
export function isIdentityNeeded(error: unknown): boolean {
  return error instanceof ApiError && error.errorCode === 'ERR-059'
}

/** 비밀번호가 틀렸다 (PASSWORD_MISMATCH) */
export function isPasswordMismatch(error: unknown): boolean {
  return error instanceof ApiError && error.errorCode === 'ERR-017'
}

/** 비밀번호 재설정 링크가 만료됐거나 이미 썼다 (INVALID_RESET_TOKEN) */
export function isResetLinkExpired(error: unknown): boolean {
  return error instanceof ApiError && error.errorCode === 'ERR-030'
}

/** 소셜 가입을 마칠 시간이 지났거나 이미 마쳤다 (SOCIAL_SIGNUP_EXPIRED) */
export function isSocialSignupExpired(error: unknown): boolean {
  return error instanceof ApiError && error.errorCode === 'ERR-051'
}

/**
 * JSON API 호출. 성공하면 body.data를 돌려주고, 실패하면 ApiError를 던진다.
 * 로그인은 HttpOnly 세션 쿠키로 유지돼 JS가 다루지 않는다 (ADR 0019).
 */
export async function api<T>(path: string, init: RequestInit = {}): Promise<T> {
  return unwrap<T>(await send(path, init))
}

function send(path: string, init: RequestInit): Promise<Response> {
  const headers = new Headers(init.headers)
  // 사진(FormData)의 Content-Type은 브라우저가 정한다 (#277)
  if (typeof init.body === 'string' && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }
  return fetch(path, { ...init, headers, credentials: 'same-origin' })
}

async function unwrap<T>(res: Response): Promise<T> {
  // 401/403은 Security가 본문 없이 돌려줄 수 있다
  const body = (await res.json().catch(() => null)) as ApiBody<T> | null
  if (!res.ok || !body?.success) {
    const fallback = res.status === 401 ? '로그인이 필요합니다.' : `요청 실패 (${res.status})`
    throw new ApiError(res.status, body?.message ?? fallback, body?.errorCode ?? null)
  }
  return body.data
}

/** 서버에 닿지 못했다 (#326). fetch는 연결하지 못하면 TypeError를 던지고, 서버가 꺼져 있으면 앞의 프록시가 502~504로 답한다 */
export function isServerDown(error: unknown): boolean {
  return error instanceof TypeError || (error instanceof ApiError && error.status >= 502 && error.status <= 504)
}

/** 조회를 다시 시도할지. 배포처럼 잠깐 끊긴 것은 두 번까지 다시 보내고, 4xx는 다시 보내도 같은 결과라 바로 포기한다 (#178) */
export function shouldRetry(failureCount: number, error: Error): boolean {
  if (error instanceof ApiError && error.status < 500) return false
  return failureCount < 2
}
