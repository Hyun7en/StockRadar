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

const REFRESH_PATH = '/api/v1/auth/refresh'

/**
 * JSON API 호출. 성공하면 body.data를 돌려주고, 실패하면 ApiError를 던진다.
 * 401이면 ACCESS_TOKEN 쿠키를 한 번 갱신하고 다시 요청한다 (인증은 HttpOnly 쿠키라 JS가 토큰을 만지지 않는다).
 */
export async function api<T>(path: string, init: RequestInit = {}): Promise<T> {
  let res = await send(path, init)
  if (res.status === 401 && path !== REFRESH_PATH) {
    const refreshed = await send(REFRESH_PATH, { method: 'POST' })
    if (refreshed.ok) {
      res = await send(path, init)
    }
  }
  return unwrap<T>(res)
}

function send(path: string, init: RequestInit): Promise<Response> {
  const headers = new Headers(init.headers)
  if (init.body !== undefined && !headers.has('Content-Type')) {
    headers.set('Content-Type', 'application/json')
  }
  return fetch(path, { ...init, headers, credentials: 'same-origin' })
}

async function unwrap<T>(res: Response): Promise<T> {
  // 401/403은 Security가 본문 없이 돌려줄 수 있다
  const body = (await res.json().catch(() => null)) as ApiBody<T> | null
  if (!res.ok || !body?.success) {
    throw new ApiError(res.status, body?.message ?? `요청 실패 (${res.status})`, body?.errorCode ?? null)
  }
  return body.data
}

/** 조회를 다시 시도할지. 배포처럼 잠깐 끊긴 것은 두 번까지 다시 보내고, 4xx는 다시 보내도 같은 결과라 바로 포기한다 (#178) */
export function shouldRetry(failureCount: number, error: Error): boolean {
  if (error instanceof ApiError && error.status < 500) return false
  return failureCount < 2
}
