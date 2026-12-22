import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => vi.unstubAllGlobals())

const member = { memberId: 'user1@test.com', role: 'MEMBER' }
const guest = { memberId: null, role: 'GUEST' }

const board = (id: number, extra: object = {}) => ({
  boardId: id,
  boardTitle: `글 ${id}`,
  content: `본문 ${id}\n둘째 줄`,
  viewCount: 3,
  commentCount: 0,
  createdAt: '2026-12-02T10:15:30',
  updatedAt: null,
  nickname: '작성자',
  mine: false,
  ...extra,
})
const comment = (id: number, extra: object = {}) => ({
  commentId: id,
  content: `댓글 ${id}`,
  createdAt: '2026-12-02T11:00:00',
  nickname: '댓글러',
  mine: false,
  ...extra,
})
const page = (content: unknown[], number = 0, totalPages = 1) => ({
  content,
  number,
  totalPages,
  totalElements: content.length,
  first: number === 0,
  last: number === totalPages - 1,
})

const asGuest: Routes = {
  'GET /api/v1/auth/me': ok(guest),
}
const profile = { memberId: 'user1@test.com', nickname: '나', memberPhone: null, linkedProviders: [], hasPassword: true }
const asMember: Routes = { 'GET /api/v1/auth/me': ok(member), 'GET /api/v1/members/me': ok(profile) }
const asAdmin: Routes = {
  'GET /api/v1/auth/me': ok({ memberId: 'admin@test.com', role: 'ADMIN' }),
  'GET /api/v1/members/me': ok({ ...profile, memberId: 'admin@test.com' }),
}

const calls = (fetchMock: ReturnType<typeof renderApp>, key: string) =>
  fetchMock.mock.calls.filter(([url, init]) => `${init?.method ?? 'GET'} ${url}` === key)
const bodyOf = (fetchMock: ReturnType<typeof renderApp>, key: string) => JSON.parse(calls(fetchMock, key)[0][1]!.body as string)

describe('게시글 목록', () => {
  it('목록을 보여 주고, 비로그인에게는 글쓰기 버튼이 없다', async () => {
    renderApp('/boards', {
      ...asGuest,
      'GET /api/v1/boards?page=0': ok(page([board(1, { commentCount: 2 }), board(2)])),
    })

    expect(await screen.findByRole('link', { name: '글 1' })).toHaveAttribute('href', '/boards/1')
    expect(screen.getByLabelText('댓글 2개')).toBeInTheDocument()
    expect(screen.getAllByText('2026-12-02 10:15', { selector: 'td' })).toHaveLength(2)
    expect(screen.queryByRole('link', { name: '글쓰기' })).not.toBeInTheDocument()
  })

  it('제목으로 검색하고 결과가 없으면 알려 준다', async () => {
    const fetchMock = renderApp('/boards', {
      ...asMember,
      'GET /api/v1/boards?page=0': ok(page([board(1)])),
      'GET /api/v1/boards?page=0&keyword=rtx': ok(page([])),
    })

    expect(await screen.findByRole('link', { name: '글쓰기' })).toHaveAttribute('href', '/boards/new')
    await userEvent.type(screen.getByLabelText('제목 검색'), ' rtx ')
    await userEvent.click(screen.getByRole('button', { name: '검색' }))

    expect(await screen.findByText("'rtx' 검색 결과가 없습니다.")).toBeInTheDocument()
    expect(calls(fetchMock, 'GET /api/v1/boards?page=0&keyword=rtx')).toHaveLength(1)
  })

  it('페이지를 넘긴다', async () => {
    renderApp('/boards', {
      ...asGuest,
      'GET /api/v1/boards?page=0': ok(page([board(1)], 0, 2)),
      'GET /api/v1/boards?page=1': ok(page([board(11)], 1, 2)),
    })

    await screen.findByRole('link', { name: '글 1' })
    await userEvent.click(screen.getByRole('button', { name: '다음' }))
    expect(await screen.findByRole('link', { name: '글 11' })).toBeInTheDocument()
  })
})

describe('게시글 상세', () => {
  it('남의 글에는 수정·삭제가 없고, 비로그인은 댓글 대신 로그인 안내를 본다', async () => {
    renderApp('/boards/1', {
      ...asGuest,
      'GET /api/v1/boards/1': ok(board(1, { commentCount: 1 })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([comment(1)])),
    })

    expect(await screen.findByRole('heading', { name: '글 1' })).toBeInTheDocument()
    expect(screen.getByText(/본문 1/)).toHaveTextContent('본문 1 둘째 줄')
    expect(await screen.findByText('댓글 1')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '댓글 1개' })).toBeInTheDocument()
    expect(screen.getByText(/댓글을 쓰려면/)).toContainElement(screen.getAllByRole('link', { name: '로그인' })[1])
    expect(screen.queryByRole('link', { name: '수정' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '삭제' })).not.toBeInTheDocument()
  })

  it('없는 글이면 서버 메시지를 보여 준다', async () => {
    renderApp('/boards/9', {
      ...asGuest,
      'GET /api/v1/boards/9': fail(404, 'ERR-019', '게시글을 찾을 수 없습니다.'),
      'GET /api/v1/boards/9/comments?page=0': ok(page([])),
    })
    expect(await screen.findByRole('alert')).toHaveTextContent('게시글을 찾을 수 없습니다.')
  })

  it('숫자가 아닌 주소는 없는 페이지', async () => {
    renderApp('/boards/list', asGuest)
    expect(await screen.findByRole('heading', { name: '페이지를 찾을 수 없습니다' })).toBeInTheDocument()
  })

  it('내 글은 비밀번호를 확인하고 지운 뒤 목록으로 간다', async () => {
    const fetchMock = renderApp('/boards/1', {
      ...asMember,
      'GET /api/v1/boards/1': ok(board(1, { mine: true })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      'DELETE /api/v1/boards/1': (init) =>
        JSON.parse(init!.body as string).password === 'right'
          ? ok(null)
          : fail(400, 'ERR-017', '비밀번호가 올바르지 않습니다.'),
      'GET /api/v1/boards?page=0': ok(page([])),
    })

    expect(await screen.findByRole('link', { name: '수정' })).toHaveAttribute('href', '/boards/1/edit')
    await userEvent.click(screen.getByRole('button', { name: '삭제' }))
    const form = await screen.findByRole('form', { name: '게시글 삭제' })
    await userEvent.type(within(form).getByLabelText('비밀번호 확인'), 'wrong')
    await userEvent.click(within(form).getByRole('button', { name: '삭제 확인' }))
    expect(await within(form).findByRole('alert')).toHaveTextContent('비밀번호가 올바르지 않습니다.')

    await userEvent.clear(within(form).getByLabelText('비밀번호 확인'))
    await userEvent.type(within(form).getByLabelText('비밀번호 확인'), 'right')
    await userEvent.click(within(form).getByRole('button', { name: '삭제 확인' }))

    expect(await screen.findByText('아직 게시글이 없습니다.')).toBeInTheDocument()
    expect(calls(fetchMock, 'DELETE /api/v1/boards/1')).toHaveLength(2)
  })

  it('비밀번호가 없는 소셜 회원은 비밀번호 대신 한 번 더 확인하고 지운다 (#168)', async () => {
    const fetchMock = renderApp('/boards/1', {
      ...asMember,
      'GET /api/v1/members/me': ok({ ...profile, linkedProviders: ['naver'], hasPassword: false }),
      'GET /api/v1/boards/1': ok(board(1, { mine: true })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      'DELETE /api/v1/boards/1': ok(null),
      'GET /api/v1/boards?page=0': ok(page([])),
    })

    await userEvent.click(await screen.findByRole('button', { name: '삭제' }))
    const form = await screen.findByRole('form', { name: '게시글 삭제' })
    expect(within(form).getByText('삭제할까요?')).toBeInTheDocument()
    expect(within(form).queryByLabelText('비밀번호 확인')).not.toBeInTheDocument()
    expect(calls(fetchMock, 'DELETE /api/v1/boards/1')).toHaveLength(0)
    await userEvent.click(within(form).getByRole('button', { name: '삭제 확인' }))

    expect(await screen.findByText('아직 게시글이 없습니다.')).toBeInTheDocument()
    expect(bodyOf(fetchMock, 'DELETE /api/v1/boards/1')).toEqual({ password: null })
  })

  it('댓글을 달면 목록과 댓글 수가 바뀌고, 글은 다시 받지 않는다 (조회수 유지)', async () => {
    let comments = [comment(1)]
    const fetchMock = renderApp('/boards/1', {
      ...asMember,
      'GET /api/v1/boards/1': ok(board(1, { commentCount: 1 })),
      'GET /api/v1/boards/1/comments?page=0': () => ok(page(comments)),
      'POST /api/v1/boards/1/comments': () => {
        comments = [comment(2, { content: '새 댓글', mine: true }), ...comments]
        return { status: 201, body: { success: true, data: { boardId: 1, content: '새 댓글' } } }
      },
    })

    await screen.findByText('댓글 1')
    await userEvent.type(screen.getByLabelText('댓글'), '  새 댓글 ')
    await userEvent.click(screen.getByRole('button', { name: '댓글 등록' }))

    expect(await screen.findByText('새 댓글')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '댓글 2개' })).toBeInTheDocument()
    expect(screen.getByLabelText('댓글')).toHaveValue('')
    expect(bodyOf(fetchMock, 'POST /api/v1/boards/1/comments')).toEqual({ content: '새 댓글' })
    expect(calls(fetchMock, 'GET /api/v1/boards/1')).toHaveLength(1)
  })

  it('내 댓글만 지울 수 있다', async () => {
    let comments = [comment(1, { mine: true }), comment(2)]
    const fetchMock = renderApp('/boards/1', {
      ...asMember,
      'GET /api/v1/boards/1': ok(board(1, { commentCount: 2 })),
      'GET /api/v1/boards/1/comments?page=0': () => ok(page(comments)),
      'DELETE /api/v1/comments/1': () => {
        comments = comments.slice(1)
        return ok(null)
      },
    })

    await screen.findByText('댓글 2')
    expect(screen.getAllByRole('button', { name: '삭제' })).toHaveLength(1)
    expect(screen.queryByRole('button', { name: '관리자 삭제' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '삭제' }))
    await userEvent.type(await screen.findByLabelText('비밀번호 확인'), 'pw')
    await userEvent.click(screen.getByRole('button', { name: '삭제 확인' }))

    expect(await screen.findByRole('heading', { name: '댓글 1개' })).toBeInTheDocument()
    await vi.waitFor(() => expect(screen.queryByText('댓글 1')).not.toBeInTheDocument())
    expect(bodyOf(fetchMock, 'DELETE /api/v1/comments/1')).toEqual({ password: 'pw' })
  })
})

describe('관리자 삭제 (#205)', () => {
  it('관리자는 남의 글을 비밀번호 없이 한 번 더 확인하고 지운 뒤 목록으로 간다', async () => {
    const fetchMock = renderApp('/boards/1', {
      ...asAdmin,
      'GET /api/v1/boards/1': ok(board(1)),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      'DELETE /api/v1/admin/boards/1': ok(null),
      'GET /api/v1/boards?page=0': ok(page([])),
    })

    await userEvent.click(await screen.findByRole('button', { name: '관리자 삭제' }))
    expect(screen.queryByRole('link', { name: '수정' })).not.toBeInTheDocument()
    const form = await screen.findByRole('form', { name: '게시글 관리자 삭제' })
    expect(within(form).getByText('삭제할까요?')).toBeInTheDocument()
    expect(within(form).queryByLabelText('비밀번호 확인')).not.toBeInTheDocument()
    expect(calls(fetchMock, 'DELETE /api/v1/admin/boards/1')).toHaveLength(0)
    await userEvent.click(within(form).getByRole('button', { name: '삭제 확인' }))

    expect(await screen.findByText('아직 게시글이 없습니다.')).toBeInTheDocument()
    expect(calls(fetchMock, 'DELETE /api/v1/admin/boards/1')).toHaveLength(1)
  })

  it('관리자는 남의 댓글을 지우고, 댓글 수가 준다', async () => {
    let comments = [comment(1), comment(2)]
    const fetchMock = renderApp('/boards/1', {
      ...asAdmin,
      'GET /api/v1/boards/1': ok(board(1, { commentCount: 2 })),
      'GET /api/v1/boards/1/comments?page=0': () => ok(page(comments)),
      'DELETE /api/v1/admin/comments/1': () => {
        comments = comments.slice(1)
        return ok(null)
      },
    })

    await screen.findByText('댓글 2')
    const [first] = screen.getAllByRole('button', { name: '관리자 삭제' }).slice(1) // 첫 번째는 글의 관리자 삭제
    await userEvent.click(first)
    await userEvent.click(within(await screen.findByRole('form', { name: '댓글 관리자 삭제' })).getByRole('button', { name: '삭제 확인' }))

    expect(await screen.findByRole('heading', { name: '댓글 1개' })).toBeInTheDocument()
    await vi.waitFor(() => expect(screen.queryByText('댓글 1')).not.toBeInTheDocument())
    expect(calls(fetchMock, 'DELETE /api/v1/admin/comments/1')).toHaveLength(1)
  })

  it('관리자 자신의 글에는 관리자 삭제 대신 작성자 수정·삭제가 나온다', async () => {
    renderApp('/boards/1', {
      ...asAdmin,
      'GET /api/v1/boards/1': ok(board(1, { mine: true })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
    })

    expect(await screen.findByRole('link', { name: '수정' })).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '관리자 삭제' })).not.toBeInTheDocument()
  })
})

describe('글쓰기·수정', () => {
  it('비로그인은 로그인 화면으로 간다', async () => {
    renderApp('/boards/new', asGuest)
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
  })

  it('어떤 닉네임으로 올라가는지 보여 주고, 새 탭에서 바꾸고 돌아오면 바뀐 닉네임이 보인다 (#199)', async () => {
    let nickname = '회원123456'
    renderApp('/boards/new', { ...asMember, 'GET /api/v1/members/me': () => ok({ ...profile, nickname }) })

    expect(await screen.findByText('회원123456')).toBeInTheDocument()
    const link = screen.getByRole('link', { name: '닉네임 바꾸기' })
    expect(link).toHaveAttribute('href', '/profile')
    expect(link).toHaveAttribute('target', '_blank')
    await userEvent.type(screen.getByLabelText('제목'), '쓰던 글')

    nickname = '레이더'
    window.dispatchEvent(new Event('visibilitychange'))

    expect(await screen.findByText('레이더')).toBeInTheDocument()
    expect(screen.getByLabelText('제목')).toHaveValue('쓰던 글')
  })

  it('글을 쓰면 새 글 상세로 간다', async () => {
    const fetchMock = renderApp('/boards/new', {
      ...asMember,
      'POST /api/v1/boards': { status: 201, body: { success: true, data: { boardId: 7 } } },
      'GET /api/v1/boards/7': ok(board(7, { boardTitle: '새 글', mine: true })),
      'GET /api/v1/boards/7/comments?page=0': ok(page([])),
    })

    await userEvent.type(await screen.findByLabelText('제목'), ' 새 글 ')
    await userEvent.type(screen.getByLabelText('내용'), '내용입니다')
    await userEvent.click(screen.getByRole('button', { name: '저장' }))

    expect(await screen.findByRole('heading', { name: '새 글' })).toBeInTheDocument()
    expect(bodyOf(fetchMock, 'POST /api/v1/boards')).toEqual({ boardTitle: '새 글', content: '내용입니다' })
  })

  it('수정 화면은 기존 글을 채우고, 저장하면 상세로 돌아간다', async () => {
    let saved = board(1, { mine: true })
    const fetchMock = renderApp('/boards/1/edit', {
      ...asMember,
      'GET /api/v1/boards/1': () => ok(saved),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      'PUT /api/v1/boards/1': (init) => {
        saved = { ...saved, ...JSON.parse(init!.body as string) }
        return ok(saved)
      },
    })

    const title = await screen.findByLabelText('제목')
    expect(title).toHaveValue('글 1')
    expect(screen.getByLabelText('내용')).toHaveValue('본문 1\n둘째 줄')
    await userEvent.clear(title)
    await userEvent.type(title, '고친 제목')
    await userEvent.click(screen.getByRole('button', { name: '저장' }))

    expect(await screen.findByRole('heading', { name: '고친 제목' })).toBeInTheDocument()
    expect(bodyOf(fetchMock, 'PUT /api/v1/boards/1')).toEqual({ boardTitle: '고친 제목', content: '본문 1\n둘째 줄' })
  })

  it('남의 글 수정 화면은 막는다', async () => {
    renderApp('/boards/1/edit', { ...asMember, 'GET /api/v1/boards/1': ok(board(1)) })
    expect(await screen.findByRole('alert')).toHaveTextContent('작성자만 수정할 수 있습니다.')
    expect(screen.queryByLabelText('제목')).not.toBeInTheDocument()
  })
})
