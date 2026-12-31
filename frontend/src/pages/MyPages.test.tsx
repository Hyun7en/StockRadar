import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => vi.unstubAllGlobals())

const member = { memberId: 'user1@test.com', role: 'MEMBER', nickname: '홍길동' }
const profile = { memberId: 'user1@test.com', nickname: '홍길동', memberPhone: null, linkedProviders: ['google'], hasPassword: true }
const post = (boardId: number) => ({ boardId, boardTitle: `내 글 ${boardId}`, category: 'QUESTION', createdAt: '2026-12-20T10:00:00', likeCount: 3, commentCount: 2 })
const comment = (commentId: number) => ({ commentId, content: `내 댓글 ${commentId}`, boardId: 7, boardTitle: '파워는 몇 와트 쓰세요?', createdAt: '2026-12-20T10:00:00' })
const page = (content: unknown[], number = 0, totalPages = 1, totalElements = content.length) => ({
  content,
  number,
  size: 10,
  totalPages,
  totalElements,
  first: number === 0,
  last: number >= totalPages - 1,
})
const board = {
  ...post(1),
  content: '내용',
  model: null,
  viewCount: 1,
  updatedAt: null,
  nickname: '홍길동',
  guest: false,
  mine: true,
  liked: false,
}

const routes = (extra: Routes = {}): Routes => ({
  'GET /api/v1/auth/me': ok(member),
  'GET /api/v1/members/me': ok(profile),
  'GET /api/v1/members/me/notification-settings': ok({ emailNotification: true, smsNotification: false, discordNotification: false }),
  'GET /api/v1/members/me/interests?page=0': ok(page([])),
  'GET /api/v1/members/me/boards?page=0': ok(page([post(2), post(1)])),
  'GET /api/v1/members/me/comments?page=0': ok(page([comment(5), comment(4)])),
  'GET /api/v1/members/me/inquiries?page=0': ok(page([])),
  'GET /api/v1/members/me/inquiries/summary': ok({ newAnswers: 0, categories: [] }),
  'GET /api/v1/product-models': ok([]),
  ...extra,
})
const sent = (fetchMock: ReturnType<typeof renderApp>, key: string) =>
  fetchMock.mock.calls.filter(([url, init]) => `${init?.method ?? 'GET'} ${url}` === key).map(([, init]) => init?.body && JSON.parse(String(init.body)))

/** 비밀번호 → 정말 지울까요? → 지우기 */
async function confirmDelete() {
  await userEvent.type(await screen.findByLabelText('비밀번호'), 'pw')
  await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '다음' }))
  await userEvent.click(await screen.findByRole('button', { name: '지우기' }))
}

describe('내 정보의 메뉴', () => {
  it.each([
    ['/wishlist', '내 상품'],
    ['/profile/posts', '내 글'],
    ['/profile/comments', '내 댓글'],
    ['/profile/inquiries', '내 문의'],
    ['/profile', '회원 정보'],
  ])('%s에서는 "%s" 메뉴 하나와 헤더의 닉네임이 지금 화면으로 표시된다', async (path, label) => {
    renderApp(path, routes())
    const tabs = within(await screen.findByRole('navigation', { name: '내 정보 메뉴' })).getAllByRole('link')
    expect(tabs.map((tab) => tab.textContent!.trim())).toEqual(['내 상품', '내 글', '내 댓글', '내 문의', '회원 정보'])
    expect(tabs.filter((tab) => tab.getAttribute('aria-current') === 'page').map((tab) => tab.textContent!.trim())).toEqual([label])
    expect(screen.getByRole('button', { name: '홍길동' })).toHaveAttribute('aria-current', 'page')
    expect(screen.getByRole('heading', { level: 1, name: '내 정보' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: '로그아웃' })).not.toBeInTheDocument() // 헤더의 메뉴를 열어야 나온다 (#340)
  })

  it('탈퇴 화면에서도 헤더의 닉네임이 지금 화면이다', async () => {
    renderApp('/profile/withdraw', routes())
    expect(await screen.findByRole('button', { name: '홍길동' })).toHaveAttribute('aria-current', 'page')
  })

  it('메뉴를 옮겨도 머리를 다시 그리지 않는다', async () => {
    renderApp('/wishlist', routes())
    const heading = await screen.findByRole('heading', { level: 1, name: '내 정보' })
    await userEvent.click(screen.getByRole('link', { name: '내 댓글' }))
    expect(await screen.findByText('내 댓글 5')).toBeInTheDocument()
    expect(screen.getByRole('heading', { level: 1, name: '내 정보' })).toBe(heading)
  })
})

describe('내 글 (#263)', () => {
  it('말머리, 추천 수, 댓글 수를 보여 주고 글로 간다. 글에서 이 목록으로 돌아온다', async () => {
    renderApp('/profile/posts', routes({ 'GET /api/v1/boards/2': ok({ ...board, ...post(2) }), 'GET /api/v1/boards/2/comments?page=0': ok(page([])) }))

    const row = within((await screen.findByRole('link', { name: '내 글 2' })).closest('li')!)
    expect(row.getByText('질문')).toBeInTheDocument()
    expect(row.getByText('댓글 2')).toBeInTheDocument()
    expect(row.getByTitle('추천')).toHaveTextContent('추천 3') // 커뮤니티 목록과 같은 웃는 얼굴 (#338)
    await userEvent.click(row.getByRole('link', { name: '내 글 2' }))
    await userEvent.click(await screen.findByRole('link', { name: '내 정보로 돌아가기' }))
    expect(await screen.findByRole('list', { name: '내 글 2개' })).toBeInTheDocument()
  })

  it('수정하고 저장하거나 취소하면 보던 쪽으로 돌아온다', async () => {
    const saved = { ...board, boardTitle: '고친 제목' }
    const fetchMock = renderApp('/profile/posts?page=1', routes({
      'GET /api/v1/members/me/boards?page=1': ok(page([post(1)], 1, 2, 11)),
      'GET /api/v1/boards/1': ok(board),
      'PUT /api/v1/boards/1': ok(saved),
    }))

    await userEvent.click(await screen.findByRole('link', { name: '수정' }))
    await userEvent.click(await screen.findByRole('link', { name: '취소' }))
    await userEvent.click(await screen.findByRole('link', { name: '수정' }))
    await userEvent.click(await screen.findByRole('button', { name: '저장' }))

    expect(await screen.findByText('글을 저장했습니다.')).toBeInTheDocument()
    expect(await screen.findByRole('list', { name: '내 글 11개' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '2' })).toHaveAttribute('aria-current', 'page')
    expect(sent(fetchMock, 'PUT /api/v1/boards/1')).toHaveLength(1)
  })

  it('비밀번호와 확인을 거쳐 지우고, 마지막 하나였으면 앞 쪽으로 간다', async () => {
    let deleted = false
    const fetchMock = renderApp('/profile/posts?page=1', routes({
      'GET /api/v1/members/me/boards?page=0': () => ok(page([post(2)], 0, deleted ? 1 : 2, deleted ? 10 : 11)),
      'GET /api/v1/members/me/boards?page=1': () => ok(deleted ? page([], 1, 1, 10) : page([post(1)], 1, 2, 11)),
      'POST /api/v1/boards/1/password-check': ok(null),
      'DELETE /api/v1/boards/1': () => {
        deleted = true
        return ok(null)
      },
    }))

    await userEvent.click(await screen.findByRole('button', { name: '삭제' }))
    await confirmDelete()

    expect(await screen.findByRole('link', { name: '내 글 2' })).toBeInTheDocument()
    expect(screen.getByText('글을 지웠습니다.')).toBeInTheDocument()
    expect(sent(fetchMock, 'DELETE /api/v1/boards/1')).toEqual([{ password: 'pw' }])
    await waitFor(() => expect(screen.getByRole('heading', { name: '내 글 10개' })).toHaveFocus())
  })

  it('쓴 글이 없으면 글쓰기로 안내한다', async () => {
    renderApp('/profile/posts', routes({ 'GET /api/v1/members/me/boards?page=0': ok(page([], 0, 0)) }))
    expect(await screen.findByText('아직 쓴 글이 없습니다.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '글쓰기' })).toHaveAttribute('href', '/boards/new')
  })

  it('불러오지 못하면 이유를 보여 준다', async () => {
    renderApp('/profile/posts', routes({ 'GET /api/v1/members/me/boards?page=0': fail(500, 'ERR-500', '목록을 불러오지 못했습니다.') }))
    expect(await screen.findByRole('alert')).toHaveTextContent('목록을 불러오지 못했습니다.')
  })
})

/** url로 끝나는 요청의 답을 붙잡아 둔다. 돌려준 함수를 부르면 답이 온다 */
function hold(fetchMock: ReturnType<typeof renderApp>, url: string) {
  const reply = fetchMock.getMockImplementation()!
  let release = () => {}
  const held = new Promise<void>((resolve) => (release = resolve))
  fetchMock.mockImplementation(async (to, init) => {
    if (to.endsWith(url)) await held
    return reply(to, init)
  })
  return () => release()
}

describe('내 댓글 (#263)', () => {
  it('누르면 원래 글로 가고, 지우면 목록을 다시 받는다', async () => {
    let deleted = false
    const fetchMock = renderApp('/profile/comments', routes({
      'GET /api/v1/members/me/comments?page=0': () => ok(page(deleted ? [comment(4)] : [comment(5), comment(4)])),
      'POST /api/v1/comments/5/password-check': ok(null),
      'DELETE /api/v1/comments/5': () => {
        deleted = true
        return ok(null)
      },
    }))

    const link = await screen.findByRole('link', { name: '내 댓글 5' })
    expect(link).toHaveAttribute('href', '/boards/7')
    const row = within(link.closest('li')!)
    expect(row.getByText('파워는 몇 와트 쓰세요?')).toBeInTheDocument()
    await userEvent.click(row.getByRole('button', { name: '삭제' }))
    await confirmDelete()

    await waitFor(() => expect(screen.getByRole('heading', { name: '내 댓글 1개' })).toHaveFocus())
    expect(screen.queryByText('내 댓글 5')).not.toBeInTheDocument()
    expect(sent(fetchMock, 'DELETE /api/v1/comments/5')).toEqual([{ password: 'pw' }])
  })

  it('그 자리에서 고치고, 그사이 지워졌으면 알린다 (#344)', async () => {
    let content = '내 댓글 5'
    let gone = false
    const fetchMock = renderApp('/profile/comments', routes({
      'GET /api/v1/members/me/comments?page=0': () => ok(page(gone ? [comment(4)] : [{ ...comment(5), content }, comment(4)])),
      'PUT /api/v1/comments/5': (init) => {
        content = JSON.parse(init!.body as string).content
        return gone ? fail(404, 'ERR-020', '댓글을 찾을 수 없습니다.') : ok(null)
      },
    }))
    const row = within((await screen.findByRole('link', { name: '내 댓글 5' })).closest('li')!)
    const edit = async (text: string) => {
      await userEvent.click(row.getByRole('button', { name: '수정' }))
      expect(row.getByRole('textbox', { name: '댓글 내용' })).toHaveFocus()
      await userEvent.keyboard(text)
      await userEvent.click(row.getByRole('button', { name: '저장' }))
    }
    await edit(' 고침')
    expect(await screen.findByRole('link', { name: '내 댓글 5 고침' })).toBeInTheDocument()
    expect(row.getByRole('button', { name: '수정' })).toHaveFocus()
    expect(sent(fetchMock, 'PUT /api/v1/comments/5')).toEqual([{ content: '내 댓글 5 고침' }])

    gone = true
    await edit(' 또')
    expect(await screen.findByText('이미 지워진 댓글입니다.')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '내 댓글 1개' })).toHaveFocus()
  })

  it.each([
    ['저장이 끝나도', ok(null)],
    ['그사이 지워졌어도', fail(404, 'ERR-020', '댓글을 찾을 수 없습니다.')],
  ])('저장하는 동안 다른 댓글을 고치고 있으면 %s 커서를 옮기지 않는다 (#344)', async (_, answer) => {
    let answered = false
    const fetchMock = renderApp('/profile/comments', routes({
      'GET /api/v1/members/me/comments?page=0': () => ok(page(answered ? [comment(4)] : [comment(5), comment(4)])),
      'PUT /api/v1/comments/5': () => ((answered = answer.status === 404), answer),
    }))
    const row = async (name: string) => within((await screen.findByRole('link', { name })).closest('li')!)
    const [first, second] = [await row('내 댓글 5'), await row('내 댓글 4')]
    const release = hold(fetchMock, '/comments/5')
    await userEvent.click(first.getByRole('button', { name: '수정' }))
    await userEvent.keyboard(' 고침')
    await userEvent.click(first.getByRole('button', { name: '저장' }))
    await userEvent.click(second.getByRole('button', { name: '수정' }))
    release()

    expect(await screen.findByText(answer.status === 404 ? '이미 지워진 댓글입니다.' : '댓글을 고쳤습니다.')).toBeInTheDocument()
    await waitFor(() => expect(screen.getAllByRole('form')).toHaveLength(1))
    expect(second.getByRole('textbox', { name: '댓글 내용' })).toHaveFocus()
  })

  it('쓴 댓글이 없으면 커뮤니티로 안내한다', async () => {
    renderApp('/profile/comments', routes({ 'GET /api/v1/members/me/comments?page=0': ok(page([], 0, 0)) }))
    expect(await screen.findByText('아직 쓴 댓글이 없습니다.')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '커뮤니티 보기' })).toHaveAttribute('href', '/boards')
  })
})
