import { act, cleanup, fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useLocation, useNavigate } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { heldPassword, holdPassword } from '../heldPassword'
import { item, model, product } from '../test/home'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => vi.unstubAllGlobals())

const member = { memberId: 'user1@test.com', nickname: '나', role: 'MEMBER' }
const guest = { memberId: null, role: 'GUEST' }

const board = (id: number, extra: object = {}) => ({
  boardId: id,
  boardTitle: `글 ${id}`,
  content: `본문 ${id}\n둘째 줄`,
  category: 'FREE',
  model: null,
  viewCount: 3,
  commentCount: 0,
  likeCount: 0,
  liked: false,
  createdAt: '2026-12-02T10:15:30',
  updatedAt: null,
  nickname: '작성자',
  mine: false,
  guest: false,
  ...extra,
})
const comment = (id: number, extra: object = {}) => ({
  commentId: id,
  content: `댓글 내용 ${id}`,
  createdAt: '2026-12-02T11:00:00',
  nickname: '댓글러',
  mine: false,
  guest: false,
  deleted: false,
  replies: [] as unknown[],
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

const withModels: Routes = { 'GET /api/v1/product-models': ok([model('rtx5070', 'RTX 5070'), model('rtx5060', 'RTX 5060')]) }

/** 글 화면 아래의 "이어서 볼 글"도 이 목록을 부른다 (#338) */
const noBoards: Routes = { 'GET /api/v1/boards?page=0': ok(page([])) }
const asGuest: Routes = {
  ...noBoards,
  'GET /api/v1/auth/me': ok(guest),
}
const profile = { memberId: 'user1@test.com', nickname: '나', memberPhone: null, linkedProviders: [], hasPassword: true }
const asMember: Routes = { ...noBoards, 'GET /api/v1/auth/me': ok(member), 'GET /api/v1/members/me': ok(profile) }
const asAdmin: Routes = {
  ...noBoards,
  'GET /api/v1/auth/me': ok({ memberId: 'admin@test.com', role: 'ADMIN' }),
  'GET /api/v1/members/me': ok({ ...profile, memberId: 'admin@test.com' }),
}

const calls = (fetchMock: ReturnType<typeof renderApp>, key: string) =>
  fetchMock.mock.calls.filter(([url, init]) => `${init?.method ?? 'GET'} ${url}` === key)
const CHECK = 'POST /api/v1/boards/1/password-check'
/** 비로그인인데 비회원 닉네임과 비밀번호도 없을 때의 서버 응답 */
const loginOrGuest = fail(401, 'ERR-002', '로그인하거나 닉네임과 비밀번호를 넣어 주세요.')
const LOGIN_AGAIN = '로그인이 풀렸습니다. 새 탭에서 로그인한 뒤 다시 눌러 주세요.'
const CHECK_COMMENT = 'POST /api/v1/comments/1/password-check'
/** 이 비밀번호만 맞다고 답한다 */
const onlyRight = (init?: RequestInit) =>
  JSON.parse(init!.body as string).password === 'right' ? ok(null) : fail(400, 'ERR-017', '비밀번호가 올바르지 않습니다.')
/** 열린 확인 창(dialog)에서 단추를 누른다. 비밀번호를 주면 먼저 넣는다 */
async function answer(title: string, button: string, password?: string) {
  const dialog = await screen.findByRole('dialog', { name: title })
  if (password) await userEvent.type(within(dialog).getByLabelText('비밀번호'), password)
  await userEvent.click(within(dialog).getByRole('button', { name: button }))
  return dialog
}
const bodyOf = (fetchMock: ReturnType<typeof renderApp>, key: string) => JSON.parse(calls(fetchMock, key)[0][1]!.body as string)

describe('게시글 목록', () => {
  it('목록을 보여 주고, 비회원 글에는 비회원 표시를 붙이고, 비로그인에게도 글쓰기 버튼이 있다 (#230)', async () => {
    renderApp('/boards', {
      ...asGuest,
      'GET /api/v1/boards?page=0': ok(page([board(1, { commentCount: 2, category: 'QUESTION' }), board(2, { nickname: '손님', guest: true })])),
    })

    expect(await screen.findByRole('link', { name: '글 1' })).toHaveAttribute('href', '/boards/1')
    expect(screen.getByLabelText('댓글 2개')).toBeInTheDocument()
    const rows = within(screen.getByRole('list', { name: '글' })).getAllByRole('listitem')
    expect(within(rows[0]).getByTitle('2026-12-02 10:15')).toHaveAttribute('datetime', '2026-12-02T10:15:30')
    expect(rows[0]).toHaveTextContent('질문')
    expect(rows[0]).not.toHaveTextContent('비회원')
    expect(rows[1]).toHaveTextContent('자유')
    expect(rows[1]).toHaveTextContent('손님비회원')
    expect(screen.getByRole('link', { name: '글쓰기' })).toHaveAttribute('href', '/boards/new')
  })

  it('제목으로 검색하고 결과가 없으면 알려 준다', async () => {
    const fetchMock = renderApp('/boards', {
      ...asMember,
      'GET /api/v1/boards?page=0': ok(page([board(1)])),
      'GET /api/v1/boards?page=0&keyword=rtx': ok(page([])),
    })

    expect(await screen.findByRole('link', { name: '글쓰기' })).toHaveAttribute('href', '/boards/new')
    await userEvent.type(await screen.findByLabelText('제목 검색'), ' rtx ')

    expect(await screen.findByRole('heading', { name: '찾는 글이 없어요' })).toBeInTheDocument()
    expect(calls(fetchMock, 'GET /api/v1/boards?page=0&keyword=rtx')).toHaveLength(1)

    await userEvent.click(screen.getByRole('button', { name: '전체 글 보기' }))
    expect(await screen.findByRole('link', { name: '글 1' })).toBeInTheDocument()
    expect(screen.getByLabelText('제목 검색')).toHaveValue('')
  })

  it('미리보기를 누르면 앞부분과 글 보기 링크가 펼쳐진다. 다시 요청하지 않고, 사진이 있으면 작은 사진이 보인다 (#338)', async () => {
    const fetchMock = renderApp('/boards', {
      ...asGuest,
      'GET /api/v1/boards?page=0': ok(page([board(1, { content: `첫 줄\n\n둘째  줄 ${'가'.repeat(200)}`, thumbnail: 'abc' }), board(2)])),
    })

    await screen.findByRole('link', { name: '글 1' })
    const rows = within(screen.getByRole('list', { name: '글' })).getAllByRole('listitem')
    expect(rows[0].querySelector('img')).toHaveAttribute('src', '/api/v1/images/abc/small')
    expect(rows[1].querySelector('img')).toBeNull()
    expect(rows[0]).not.toHaveTextContent('첫 줄')

    const before = fetchMock.mock.calls.length
    const preview = within(rows[0]).getByRole('button', { name: '미리보기' })
    await userEvent.click(preview)
    expect(preview).toHaveAttribute('aria-expanded', 'true')
    expect(rows[0]).toHaveTextContent(`첫 줄 둘째 줄 ${'가'.repeat(141)}… 글 보기`)
    expect(within(rows[0]).getByRole('link', { name: '글 보기' })).toHaveAttribute('href', '/boards/1')
    expect(rows[1]).not.toHaveTextContent('본문')
    expect(fetchMock.mock.calls).toHaveLength(before)

    await userEvent.click(preview)
    expect(rows[0]).not.toHaveTextContent('첫 줄')
  })

  it('쓴 때는 오늘이면 시각, 다른 날이면 날짜로 보인다 (#338)', async () => {
    const now = new Date()
    const pad = (n: number) => String(n).padStart(2, '0')
    const today = `${now.getFullYear()}-${pad(now.getMonth() + 1)}-${pad(now.getDate())}T06:30:15`
    renderApp('/boards', { ...asGuest, 'GET /api/v1/boards?page=0': ok(page([board(1, { createdAt: today }), board(2)])) })

    await screen.findByRole('link', { name: '글 1' })
    const rows = within(screen.getByRole('list', { name: '글' })).getAllByRole('listitem')
    expect(rows[0].querySelector('time')).toHaveTextContent(/^06:30$/)
    expect(rows[1].querySelector('time')).toHaveTextContent(/^2026\.12\.02$/)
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

  it('말머리와 검색어를 함께 쓰고, 말머리를 바꾸면 첫 쪽으로 간다 (#255)', async () => {
    const fetchMock = renderApp('/boards?category=QUESTION&keyword=rtx&page=1', {
      ...asGuest,
      'GET /api/v1/boards?page=1&category=QUESTION&keyword=rtx': ok(page([board(1)], 1, 2)),
      'GET /api/v1/boards?page=0&category=REVIEW&keyword=rtx': ok(page([board(2)])),
      'GET /api/v1/boards?page=0&keyword=rtx': ok(page([board(3)])),
    })

    expect(await screen.findByRole('link', { name: '글 1' })).toBeInTheDocument()
    const categories = within(screen.getByRole('group', { name: '말머리' }))
    expect(categories.getAllByRole('button').map((b) => b.textContent)).toEqual(['전체', '재입고 제보', '질문', '후기', '자유'])
    expect(categories.getByRole('button', { pressed: true })).toHaveTextContent('질문')
    expect(screen.getByLabelText('제목 검색')).toHaveValue('rtx')

    await userEvent.click(categories.getByRole('button', { name: '후기' }))
    expect(await screen.findByRole('link', { name: '글 2' })).toBeInTheDocument()
    expect(categories.getByRole('button', { pressed: true })).toHaveTextContent('후기')

    await userEvent.click(categories.getByRole('button', { name: '전체' }))
    expect(await screen.findByRole('link', { name: '글 3' })).toBeInTheDocument()
    expect(calls(fetchMock, 'GET /api/v1/boards?page=0&keyword=rtx')).toHaveLength(1)
  })

  it('말머리에 글이 없으면 그렇게 알리고, 주소의 없는 말머리는 무시한다', async () => {
    renderApp('/boards?category=NOTICE', {
      ...asGuest,
      'GET /api/v1/boards?page=0': ok(page([board(1)])),
      'GET /api/v1/boards?page=0&category=REVIEW': ok(page([])),
    })

    expect(await screen.findByRole('link', { name: '글 1' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '전체' })).toHaveAttribute('aria-pressed', 'true')
    await userEvent.click(screen.getByRole('button', { name: '후기' }))
    expect(await screen.findByRole('heading', { name: '이 말머리의 글이 아직 없어요' })).toBeInTheDocument()
  })

  it('글을 지우고 돌아온 목록에는 지운 글이 잠깐도 보이지 않는다 (#338)', async () => {
    let boards = [board(1, { mine: true, thumbnail: 'abc' }), board(2)]
    const fetchMock = renderApp('/boards?category=FREE', {
      ...asMember,
      'GET /api/v1/boards?page=0&category=FREE': () => ok(page(boards)),
      'GET /api/v1/boards/1': ok(boards[0]),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      [CHECK]: ok(null),
      'DELETE /api/v1/boards/1': () => {
        boards = [board(2)]
        return ok(null)
      },
    })
    await userEvent.click(await screen.findByRole('link', { name: '글 1' }))
    await userEvent.click(await screen.findByRole('button', { name: '삭제' }))
    await answer('글 삭제', '다음', 'right')

    // 새 목록이 늦게 온다
    const reply = fetchMock.getMockImplementation()!
    let release = () => {}
    const held = new Promise<void>((resolve) => (release = resolve))
    fetchMock.mockImplementation(async (url, init) => {
      if (url.endsWith('category=FREE')) await held
      return reply(url, init)
    })
    await answer('정말 지울까요?', '지우기')
    expect(await screen.findByRole('heading', { name: '커뮤니티' })).toBeInTheDocument()
    expect(document.querySelector('img')).toBeNull()
    expect(screen.queryByRole('link', { name: '글 1' })).not.toBeInTheDocument()
    release()
    expect(await screen.findByRole('link', { name: '글 2' })).toBeInTheDocument()
  })

  it('첫 사진이 바뀌면 못 불러온 앞 사진과 상관없이 새 사진이 보인다 (#338)', async () => {
    let boards = [board(1, { thumbnail: 'old' })]
    renderApp('/boards', { ...asGuest, 'GET /api/v1/boards?page=0': () => ok(page(boards)), 'GET /api/v1/boards?page=0&category=FREE': () => ok(page(boards)) })
    await screen.findByRole('link', { name: '글 1' })
    fireEvent.error(document.querySelector('img')!)
    expect(document.querySelector('img')).not.toBeVisible()

    boards = [board(1, { thumbnail: 'new' })]
    await userEvent.click(screen.getByRole('button', { name: '자유' }))
    await waitFor(() => expect(document.querySelector('img')).toHaveAttribute('src', '/api/v1/images/new/small'))
    expect(document.querySelector('img')).toBeVisible()
  })

  it('글쓰기는 보던 말머리와 모델을 넘긴다. 검색어와 쪽은 넘기지 않고, 없는 말머리는 뺀다 (#334)', async () => {
    renderApp('/boards?category=RESTOCK&model=rtx5070&keyword=rtx&page=1', {
      ...asGuest,
      ...withModels,
      'GET /api/v1/boards?page=1&category=RESTOCK&model=rtx5070&keyword=rtx': ok(page([board(1)], 1, 2)),
    })
    await screen.findByRole('link', { name: '글 1' })
    expect(screen.getByRole('link', { name: '글쓰기' })).toHaveAttribute('href', '/boards/new?category=RESTOCK&model=rtx5070')

    cleanup()
    renderApp('/boards?category=NOPE', { ...asGuest, 'GET /api/v1/boards?page=0': ok(page([board(1)])) })
    await screen.findByRole('link', { name: '글 1' })
    expect(screen.getByRole('link', { name: '글쓰기' })).toHaveAttribute('href', '/boards/new')
  })

  it('모델로 들어오면 어떤 모델의 글인지 보여 주고, 풀어도 말머리는 남는다', async () => {
    renderApp('/boards?model=rtx5070&category=QUESTION', {
      ...asGuest,
      ...withModels,
      'GET /api/v1/boards?page=0&category=QUESTION&model=rtx5070': ok(page([board(1)])),
      'GET /api/v1/boards?page=0&category=QUESTION': ok(page([board(2)])),
    })

    expect(await screen.findByText('RTX 5070 글')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '모든 모델 보기' }))
    expect(await screen.findByRole('link', { name: '글 2' })).toBeInTheDocument()
    expect(screen.queryByText('RTX 5070 글')).not.toBeInTheDocument()
    expect(screen.getByRole('button', { name: '질문' })).toHaveAttribute('aria-pressed', 'true')
  })

  it('글을 보고, 고치러 갔다가 취소해도, 보던 말머리와 검색어와 쪽으로 돌아간다', async () => {
    renderApp('/boards?category=QUESTION&keyword=rtx&page=1', {
      ...asMember,
      ...withModels,
      'GET /api/v1/boards?page=1&category=QUESTION&keyword=rtx': ok(page([board(1)], 1, 2)),
      'GET /api/v1/boards/1': ok(board(1, { mine: true })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
    })

    await userEvent.click(await screen.findByRole('link', { name: '글 1' }))
    await userEvent.click(await screen.findByRole('link', { name: '수정' }))
    await userEvent.click(await screen.findByRole('link', { name: '취소' }))
    expect(await screen.findByRole('heading', { name: '글 1' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('link', { name: '커뮤니티로 돌아가기' }))

    expect(await screen.findByRole('button', { name: '질문' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.getByLabelText('제목 검색')).toHaveValue('rtx')
    expect(await screen.findByRole('button', { name: '2' })).toHaveAttribute('aria-current', 'page')
  })
})

describe('치는 대로 검색 (#298)', () => {
  const routes: Routes = {
    ...asGuest,
    'GET /api/v1/boards/popular': ok([board(9, { boardTitle: '인기 9' })]),
    'GET /api/v1/boards?page=0': ok(page([board(1)], 0, 2)),
    'GET /api/v1/boards?page=1': ok(page([board(2)], 1, 2)),
    'GET /api/v1/boards?page=0&keyword=rtx': ok(page([board(3), board(4)])),
    'GET /api/v1/boards?page=0&category=QUESTION': ok(page([board(5)])),
    'GET /api/v1/boards?page=0&category=QUESTION&keyword=rtx': ok(page([board(6)])),
  }
  const field = () => screen.getByLabelText('제목 검색')
  const link = (name: string) => screen.findByRole('link', { name })
  /** 검색어가 들어간 목록 요청들 */
  const searches = (fetchMock: ReturnType<typeof renderApp>) =>
    fetchMock.mock.calls.map(([url]) => new URL(url, 'http://t')).filter((u) => u.searchParams.has('keyword')).map((u) => u.searchParams.get('keyword'))
  const wait = (ms: number) => act(() => new Promise((resolve) => setTimeout(resolve, ms)))

  function Address() {
    const { pathname, search } = useLocation()
    const navigate = useNavigate()
    return (
      <>
        <output>{pathname + search}</output>
        <button onClick={() => navigate(-1)}>뒤로</button>
      </>
    )
  }
  async function open(path = '/boards', extra: Routes = {}) {
    const fetchMock = renderApp(path, { ...routes, ...extra }, <Address />)
    await screen.findByRole('list', { name: '글' })
    return fetchMock
  }

  it('글자마다 요청하지 않고, 멈추면 마지막 말로 한 번만 요청한다. 칸의 포커스와 글자, 인기글은 그대로다', async () => {
    const fetchMock = await open()
    const input = field()
    await userEvent.type(input, 'rtx')
    expect(searches(fetchMock)).toEqual([])

    expect(await link('글 3')).toBeInTheDocument()
    expect(searches(fetchMock)).toEqual(['rtx'])
    expect(field()).toBe(input)
    expect(input).toHaveFocus()
    expect(input).toHaveValue('rtx')
    expect(screen.getByRole('heading', { name: '인기글' })).toBeInTheDocument()
    expect(screen.getByText('글 2개를 찾았습니다.').parentElement).toHaveAttribute('role', 'status')

    // 공백만 더하면 찾는 말이 같다
    await userEvent.type(input, ' ')
    await wait(400)
    expect(searches(fetchMock)).toEqual(['rtx'])
    expect(input).toHaveValue('rtx ')
  })

  it('엔터는 기다리지 않고 검색하고, 비우면 바로 전체 목록이다', async () => {
    const fetchMock = await open()
    await userEvent.type(field(), 'rtx{Enter}')
    expect(searches(fetchMock)).toEqual(['rtx'])
    expect(await link('글 3')).toBeInTheDocument()

    await userEvent.clear(field())
    await wait(50)
    expect(screen.getByText('/boards')).toBeInTheDocument()
    expect(await link('글 1')).toBeInTheDocument()
  })

  it('치는 동안의 검색어는 뒤로 가기에 쌓이지 않고, 뒤로 가면 칸도 그때의 말로 바뀐다', async () => {
    await open('/boards?page=1')
    await userEvent.click(screen.getByRole('button', { name: '질문' }))
    await link('글 5')
    await userEvent.type(field(), 'rt')
    await wait(400)
    await userEvent.type(field(), 'x')
    await link('글 6')
    expect(screen.getByText('/boards?category=QUESTION&keyword=rtx')).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: '뒤로' }))
    expect(await link('글 2')).toBeInTheDocument()
    expect(screen.getByText('/boards?page=1')).toBeInTheDocument()
    expect(field()).toHaveValue('')
  })

  it('메뉴의 커뮤니티를 누르면 칸을 비우고, 아직 검색하지 않은 말도 버린다', async () => {
    const fetchMock = await open()
    await userEvent.type(field(), 'rtx')
    await userEvent.click(within(screen.getAllByRole('navigation')[0]).getByRole('link', { name: '커뮤니티' }))
    expect(field()).toHaveValue('')
    await wait(400)
    expect(searches(fetchMock)).toEqual([])
  })

  it('멈추기 전에 말머리를 눌러도 검색어와 말머리가 모두 반영된다', async () => {
    const fetchMock = await open()
    await userEvent.type(field(), 'rtx')
    await userEvent.click(screen.getByRole('button', { name: '질문' }))
    expect(await link('글 6')).toBeInTheDocument()
    await wait(400)
    expect(screen.getByText('/boards?category=QUESTION&keyword=rtx')).toBeInTheDocument()
    expect(searches(fetchMock)).toEqual(['rtx'])
  })

  it('멈추기 전에 글을 열면 검색하지 않고 글에 머문다', async () => {
    const fetchMock = await open('/boards', { 'GET /api/v1/boards/1': ok(board(1)), 'GET /api/v1/boards/1/comments?page=0': ok(page([])) })
    await userEvent.type(field(), 'rtx')
    await userEvent.click(await link('글 1'))
    await wait(400)
    expect(screen.getByRole('heading', { name: '글 1' })).toBeInTheDocument()
    expect(searches(fetchMock)).toEqual([])
  })

  it('둘째 쪽에서 검색하면 첫 쪽으로 간다', async () => {
    await open('/boards?page=1')
    await userEvent.type(field(), 'rtx')
    expect(await link('글 3')).toBeInTheDocument()
    expect(screen.getByText('/boards?keyword=rtx')).toBeInTheDocument()
  })

  it('한글은 조합 중에도 멈추면 찾고, 끝에 홀로 남은 자음은 빼고 찾는다. 엔터는 쓴 그대로 찾는다', async () => {
    const fetchMock = await open()
    const input = field()
    fireEvent.compositionStart(input)
    fireEvent.change(input, { target: { value: '그래ㅍ' } })
    await wait(400)
    expect(searches(fetchMock)).toEqual(['그래'])
    expect(input).toHaveValue('그래ㅍ')

    fireEvent.change(input, { target: { value: '그래픽' } })
    await wait(400)
    expect(searches(fetchMock)).toEqual(['그래', '그래픽'])

    fireEvent.change(input, { target: { value: '그래픽ㅋ' } })
    fireEvent.submit(screen.getByRole('search'))
    await wait(400)
    expect(searches(fetchMock)).toEqual(['그래', '그래픽', '그래픽ㅋ'])
  })

  it('검색에 실패해도 칸은 남아 다시 찾을 수 있다', async () => {
    await open('/boards', { 'GET /api/v1/boards?page=0&keyword=rt': fail(500, 'ERR-005', '서버 오류') })
    await userEvent.type(field(), 'rt{Enter}')
    expect(await screen.findByRole('alert')).toHaveTextContent('서버 오류')
    await userEvent.type(field(), 'x')
    expect(await link('글 3')).toBeInTheDocument()
  })
})

describe('이 글의 모델 (#255)', () => {
  const openPost = (models: Routes) =>
    renderApp('/boards/1', {
      ...asGuest,
      'GET /api/v1/boards/1': ok(board(1, { category: 'QUESTION', model: 'rtx5070' })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([comment(1)])),
      ...models,
    })

  it('재고 수와 최저가를 보여 주고 상품 목록으로 간다', async () => {
    openPost(withModels)

    const box = await screen.findByRole('link', { name: /이 글의 모델/ })
    expect(box).toHaveAttribute('href', '/products/rtx5070')
    expect(box).toHaveTextContent('RTX 5070 재고 2개 ₩900,000부터')
    expect(screen.getByRole('article')).toHaveTextContent('질문')
    expect(screen.getByRole('link', { name: '커뮤니티로 돌아가기' })).toHaveAttribute('href', '/boards')
  })

  it('모두 품절이면 품절만 쓰고 가격은 없다', async () => {
    openPost({ 'GET /api/v1/product-models': ok([model('rtx5070', 'RTX 5070', { inStockCount: 0, lowestPrice: null })]) })

    expect(await screen.findByRole('link', { name: /이 글의 모델/ })).toHaveTextContent(/RTX 5070 품절\s*$/)
  })

  it.each([
    ['추적을 그만둔 모델이면', ok([model('rtx5060', 'RTX 5060')])],
    ['모델 조회가 실패하면', { status: 500 }],
  ])('%s 칸을 그리지 않고 글과 댓글은 그대로다', async (_, models) => {
    const fetchMock = openPost({ 'GET /api/v1/product-models': models })

    expect(await screen.findByText('댓글 내용 1')).toBeInTheDocument()
    await vi.waitFor(() => expect(calls(fetchMock, 'GET /api/v1/product-models')).toHaveLength(1))
    expect(screen.getByRole('heading', { name: '글 1' })).toBeInTheDocument()
    expect(screen.queryByText('이 글의 모델')).not.toBeInTheDocument()
  })
})

describe('인기글 (#257)', () => {
  const popular = [1, 2, 3, 4].map((id) => board(id, { boardTitle: `인기 ${id}`, likeCount: 10 - id, commentCount: 2, category: 'REVIEW' }))
  const routes: Routes = {
    ...asGuest,
    'GET /api/v1/boards/popular': ok(popular),
    'GET /api/v1/boards?page=0': ok(page([board(11, { likeCount: 12 }), board(12)], 0, 2)),
    'GET /api/v1/boards?page=1': ok(page([board(21)], 1, 2)),
    'GET /api/v1/boards?page=0&category=QUESTION': ok(page([board(31)])),
  }

  it('옆 칸에 3개까지 늘 보이고, 목록 줄에는 추천 수가 있다 (0이면 비움)', async () => {
    renderApp('/boards', routes)

    await screen.findByRole('link', { name: '인기 1' })
    const box = screen.getByRole('list', { name: '인기글' })
    const cards = within(box).getAllByRole('listitem')
    expect(cards).toHaveLength(3)
    expect(cards[0]).toHaveTextContent('1인기 1추천 9댓글 2조회 3')
    expect(within(cards[0]).getByRole('link', { name: '인기 1' })).toHaveAttribute('href', '/boards/1')
    const rows = within(await screen.findByRole('list', { name: '글' })).getAllByRole('listitem')
    expect(rows[0]).toHaveTextContent('추천 12')
    expect(rows[1]).not.toHaveTextContent('추천')

    await userEvent.click(screen.getByRole('button', { name: '다음' }))
    expect(await screen.findByRole('link', { name: '글 21' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '인기글' })).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '질문' }))
    expect(await screen.findByRole('link', { name: '글 31' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '인기글' })).toBeInTheDocument()
  })

  it('인기글이 없거나 받지 못하면 칸을 숨기고 목록은 그대로 보인다', async () => {
    for (const reply of [ok([]), fail(500, 'ERR-005', '서버 오류')]) {
      renderApp('/boards', { ...routes, 'GET /api/v1/boards/popular': reply })
      expect(await screen.findByRole('link', { name: '글 11' })).toBeInTheDocument()
      expect(screen.queryByRole('heading', { name: '인기글' })).not.toBeInTheDocument()
      cleanup()
    }
  })

  it('인기글이 늦게 와도 말머리와 목록은 바로 보인다', async () => {
    const fetchMock = renderApp('/about', routes)
    const reply = fetchMock.getMockImplementation()!
    let answer = () => {}
    const waiting = new Promise<void>((resolve) => (answer = resolve))
    fetchMock.mockImplementation(async (url, init) => {
      if (url.endsWith('/popular')) await waiting
      return reply(url, init)
    })
    await userEvent.click(within(screen.getByRole('navigation')).getByRole('link', { name: '커뮤니티' }))
    expect(await screen.findByRole('link', { name: '글 11' })).toBeInTheDocument()
    expect(screen.getByRole('group', { name: '말머리' })).toBeInTheDocument()
    expect(within(screen.getByRole('list', { name: '인기글' })).queryByRole('link')).not.toBeInTheDocument()
    answer()
    expect(await screen.findByRole('link', { name: '인기 1' })).toBeInTheDocument()
  })
})

describe('옆 칸 (#338)', () => {
  const restocks = [1, 2, 3, 4, 5].map((id) => item(product(id, `상품 ${id}`, { price: id === 2 ? null : 900_000 }), new Date().toISOString()))

  it('목록에는 다시 들어온 상품 4개와 많이 이야기하는 모델이 있다', async () => {
    renderApp('/boards', {
      ...asGuest,
      'GET /api/v1/restocks': ok({ restocks, available: [] }),
      'GET /api/v1/boards/models': ok([{ model: 'rtx5070', displayName: 'RTX 5070', boardCount: 6 }]),
    })

    expect(await screen.findByRole('link', { name: '상품 1' })).toHaveAttribute('href', '/product-stores/1')
    const rows = within(screen.getByRole('list', { name: '방금 다시 들어온 상품' })).getAllByRole('listitem')
    expect(rows).toHaveLength(4)
    expect(rows[0]).toHaveTextContent('상품 1예시몰 A, ₩900,000방금')
    expect(rows[1]).toHaveTextContent('상품 2예시몰 A방금')
    expect(await screen.findByRole('link', { name: 'RTX 5070' })).toHaveAttribute('href', '/boards?model=rtx5070')
    expect(screen.getByRole('list', { name: '많이 이야기하는 모델' })).toHaveTextContent('RTX 5070글 6개')
  })

  it('비었거나 받지 못한 상자는 그리지 않는다', async () => {
    renderApp('/boards', { ...asGuest, 'GET /api/v1/boards?page=0': ok(page([board(1)])), 'GET /api/v1/boards/models': ok([]) })

    expect(await screen.findByRole('link', { name: '글 1' })).toBeInTheDocument()
    // 목록 아래의 안내 배너(#365)는 옆 칸이 아니다
    await vi.waitFor(() => expect(within(screen.getByRole('complementary')).queryAllByRole('heading')).toEqual([]))
  })

  it('글 화면에는 보는 글을 뺀 인기글과 같은 모델의 다른 글이 있다. 추적하지 않는 모델이면 묻지 않는다', async () => {
    const routes: Routes = {
      ...asGuest,
      ...withModels,
      'GET /api/v1/boards/1': ok(board(1, { model: 'rtx5070' })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      'GET /api/v1/boards/popular': ok([1, 2, 3, 4, 5].map((id) => board(id, { boardTitle: `인기 ${id}` }))),
      'GET /api/v1/boards?page=0&model=rtx5070': ok(page([1, 6, 7, 8, 9].map((id) => board(id, { boardTitle: `모델 ${id}`, category: 'QUESTION' })))),
    }
    renderApp('/boards/1', routes)
    const titles = (name: string) => within(screen.getByRole('list', { name })).getAllByRole('link').map((link) => link.textContent)
    await screen.findByRole('link', { name: '모델 6' })
    expect(titles('인기글')).toEqual(['인기 2', '인기 3', '인기 4'])
    expect(titles('같은 모델의 다른 글')).toEqual(['모델 6', '모델 7', '모델 8'])
    cleanup()

    const fetchMock = renderApp('/boards/1', { ...routes, 'GET /api/v1/product-models': ok([]) })
    await screen.findByRole('link', { name: '인기 2' })
    await vi.waitFor(() => expect(screen.queryByText('이 글의 모델')).not.toBeInTheDocument())
    expect(calls(fetchMock, 'GET /api/v1/boards?page=0&model=rtx5070')).toHaveLength(0)
  })
})

describe('이어서 볼 글 (#338)', () => {
  const range = (from: number, to: number) => Array.from({ length: to - from + 1 }, (_, i) => board(from + i))
  const routes: Routes = {
    ...asGuest,
    'GET /api/v1/boards/1': ok(board(1)),
    'GET /api/v1/boards/1/comments?page=0': ok(page([])),
    'GET /api/v1/boards?page=0': ok(page(range(1, 10), 0, 2)),
    // 그사이 새 글이 올라와 앞 쪽의 마지막 글이 밀려 내려왔다
    'GET /api/v1/boards?page=1': ok(page(range(10, 13), 1, 2)),
    'GET /api/v1/boards?page=0&category=REVIEW': ok(page([board(1), board(31)])),
    'GET /api/v1/boards?page=0&category=FREE': ok(page([board(1)])),
  }
  const list = () => within(screen.getByRole('list', { name: '이어서 볼 글' }))
  const titles = () => list().getAllByRole('link').map((link) => link.textContent)
  const names = (from: number, to: number) => range(from, to).map((b) => b.boardTitle)

  it('보는 글을 뺀 최신 글을 5개씩 더 보고, 끝까지 보면 더 보기가 없다', async () => {
    const fetchMock = renderApp('/boards/1', routes)
    await screen.findByRole('link', { name: '글 2' })
    expect(titles()).toEqual(names(2, 6))
    expect(calls(fetchMock, 'GET /api/v1/boards?page=1')).toHaveLength(0)

    await userEvent.click(screen.getByRole('button', { name: '더 보기' }))
    await screen.findByRole('link', { name: '글 11' })
    expect(titles()).toEqual(names(2, 11))
    await userEvent.click(screen.getByRole('button', { name: '더 보기' }))
    expect(titles()).toEqual(names(2, 13))
    expect(screen.queryByRole('button', { name: '더 보기' })).not.toBeInTheDocument()
    expect(calls(fetchMock, 'GET /api/v1/boards/1')).toHaveLength(1) // 조회수는 그대로다
  })

  it('말머리를 고르고, 그 말머리에 다른 글이 없으면 알린다', async () => {
    renderApp('/boards/1', routes)
    await screen.findByRole('link', { name: '글 2' })
    const group = within(screen.getByRole('group', { name: '이어서 볼 글의 말머리' }))
    await userEvent.click(group.getByRole('button', { name: '후기' }))
    await screen.findByRole('link', { name: '글 31' })
    expect(titles()).toEqual(['글 31'])
    await userEvent.click(group.getByRole('button', { name: '자유' }))
    expect(await screen.findByText('다른 글이 아직 없습니다.')).toBeInTheDocument()
  })

  it('글이 없는 말머리에서 다른 말머리로 옮기는 동안에는 글이 없다고 하지 않는다', async () => {
    const fetchMock = renderApp('/boards/1', routes)
    await screen.findByRole('link', { name: '글 2' })
    const group = within(screen.getByRole('group', { name: '이어서 볼 글의 말머리' }))
    await userEvent.click(group.getByRole('button', { name: '자유' }))
    await screen.findByText('다른 글이 아직 없습니다.')

    const reply = fetchMock.getMockImplementation()!
    let release = () => {}
    const held = new Promise<void>((resolve) => (release = resolve))
    fetchMock.mockImplementation(async (url, init) => {
      if (url.endsWith('category=REVIEW')) await held
      return reply(url, init)
    })
    await userEvent.click(group.getByRole('button', { name: '후기' }))
    expect(screen.queryByText('다른 글이 아직 없습니다.')).not.toBeInTheDocument()
    release()
    expect(await screen.findByRole('link', { name: '글 31' })).toBeInTheDocument()
  })

  it('다른 글로 옮겨 가면 쓰던 댓글이 따라가지 않고, 보던 목록은 이어진다', async () => {
    renderApp('/boards?keyword=rtx', {
      ...routes,
      ...asMember,
      'GET /api/v1/boards?page=0': routes['GET /api/v1/boards?page=0'],
      'GET /api/v1/boards?page=0&keyword=rtx': ok(page([board(1)])),
      'GET /api/v1/boards/2': ok(board(2)),
      'GET /api/v1/boards/2/comments?page=0': ok(page([])),
    })
    await userEvent.click(await screen.findByRole('link', { name: '글 1' }))
    await userEvent.type(await screen.findByRole('textbox', { name: '나로 댓글 쓰기' }), '쓰던 댓글')
    expect(screen.getByText('5 / 225')).toBeInTheDocument()

    await userEvent.click(await screen.findByRole('link', { name: '글 2' }))
    expect(await screen.findByRole('heading', { name: '글 2' })).toBeInTheDocument()
    expect(await screen.findByRole('textbox', { name: '나로 댓글 쓰기' })).toHaveValue('')
    expect(screen.getByRole('link', { name: '커뮤니티로 돌아가기' })).toHaveAttribute('href', '/boards?keyword=rtx')
  })
})

describe('글 추천 (#257)', () => {
  const PUT = 'PUT /api/v1/boards/1/like'
  const DELETE = 'DELETE /api/v1/boards/1/like'
  const post = (extra: object = {}): Routes => ({
    'GET /api/v1/boards/1': ok(board(1, { likeCount: 7, ...extra })),
    'GET /api/v1/boards/1/comments?page=0': ok(page([])),
  })
  const button = () => screen.findByRole('button', { name: /^추천 \d+$/ })

  /** 추천 요청의 답을 풀어 줄 때까지 붙잡는다 */
  function hold(fetchMock: ReturnType<typeof renderApp>) {
    const reply = fetchMock.getMockImplementation()!
    let release = () => {}
    const held = new Promise<void>((resolve) => (release = resolve))
    fetchMock.mockImplementation(async (url, init) => {
      if (url.endsWith('/like')) await held
      return reply(url, init)
    })
    return () => release()
  }

  it('누르면 바로 바뀌고 다시 누르면 취소된다. 글을 다시 받지 않고, 수는 서버가 준 값으로 맞춘다', async () => {
    const fetchMock = renderApp('/boards/1', {
      ...asMember,
      ...post(),
      [PUT]: ok({ likeCount: 9, liked: true }), // 그사이 다른 사람도 추천했다
      [DELETE]: ok({ likeCount: 8, liked: false }),
    })

    const like = await button()
    expect(like).toHaveAttribute('aria-pressed', 'false')
    const release = hold(fetchMock)
    await userEvent.click(like)
    expect(like).toHaveTextContent('추천 8')
    expect(like).toHaveAttribute('aria-pressed', 'true')
    release()
    await waitFor(() => expect(like).toHaveTextContent('추천 9'))

    await userEvent.click(like)
    await waitFor(() => expect(like).toHaveTextContent('추천 8'))
    expect(like).toHaveAttribute('aria-pressed', 'false')
    expect(calls(fetchMock, 'GET /api/v1/boards/1')).toHaveLength(1)
  })

  it('실패하면 원래대로 되돌리고 이유를 보여 준다', async () => {
    const fetchMock = renderApp('/boards/1', { ...asMember, ...post({ liked: true }), [DELETE]: fail(404, 'ERR-019', '게시글을 찾을 수 없습니다.') })

    const like = await button()
    const release = hold(fetchMock)
    await userEvent.click(like)
    expect(like).toHaveTextContent('추천 6')
    release()
    expect(await screen.findByText('게시글을 찾을 수 없습니다.')).toBeInTheDocument()
    expect(like).toHaveTextContent('추천 7')
    expect(like).toHaveAttribute('aria-pressed', 'true')
  })

  it.each([
    [2, [PUT, DELETE], 'false'],
    [3, [PUT], 'true'],
  ])('답이 오기 전에 %i번 눌러도 요청은 하나씩 가고 마지막에 누른 상태로 끝난다', async (clicks, sent, pressed) => {
    let liked = false
    const set = (value: boolean) => () => {
      liked = value
      return ok({ likeCount: value ? 8 : 7, liked: value })
    }
    const fetchMock = renderApp('/boards/1', { ...asMember, ...post(), [PUT]: set(true), [DELETE]: set(false) })

    const like = await button()
    const release = hold(fetchMock)
    for (let i = 0; i < clicks; i++) await userEvent.click(like)
    expect([...calls(fetchMock, PUT), ...calls(fetchMock, DELETE)]).toHaveLength(1)
    release()
    await waitFor(() => expect([...calls(fetchMock, PUT), ...calls(fetchMock, DELETE)]).toHaveLength(sent.length))
    await waitFor(() => expect(like).toHaveTextContent(liked ? '추천 8' : '추천 7'))
    expect(like).toHaveAttribute('aria-pressed', pressed)
    expect(String(liked)).toBe(pressed)
  })

  it('비로그인으로 누르면 요청하지 않고 로그인한 뒤 이 글로 돌아온다. 자동으로 추천하지 않는다', async () => {
    const fetchMock = renderApp('/boards/1', { ...asGuest, ...post(), 'POST /api/v1/auth/login': ok(member), 'GET /api/v1/members/me': ok(profile) })

    await userEvent.click(await button())
    await userEvent.type(await screen.findByLabelText('이메일'), 'user1@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'pw')
    await userEvent.click(screen.getByRole('button', { name: '로그인' }))

    expect(await button()).toHaveAttribute('aria-pressed', 'false')
    expect(screen.getByRole('heading', { name: '글 1' })).toBeInTheDocument()
    expect(calls(fetchMock, PUT)).toHaveLength(0)
  })

  it('쓰는 동안 로그인이 풀렸으면 되돌리고 로그인 화면으로 보낸다', async () => {
    renderApp('/boards/1', { ...asMember, ...post(), [PUT]: fail(401, 'ERR-002', '로그인이 필요합니다.') })

    await userEvent.click(await button())
    expect(await screen.findByLabelText('이메일')).toBeInTheDocument()
  })

  it('내 글이면 추천할 수 없다고 알리고, 요청하지 않고 수도 그대로다 (#334)', async () => {
    const fetchMock = renderApp('/boards/1', { ...asMember, ...post({ mine: true }) })

    expect(await button()).not.toHaveAttribute('aria-pressed')
    await userEvent.click(await button())

    expect(await screen.findByText('내 글은 추천할 수 없어요')).toBeInTheDocument()
    expect(await button()).toHaveTextContent('추천 7')
    expect(calls(fetchMock, PUT)).toHaveLength(0)
  })
})

describe('게시글 상세', () => {
  it('남의 회원 글·댓글에는 수정·삭제가 없고, 비로그인은 비회원으로 댓글을 쓰는 칸을 본다 (#230)', async () => {
    const fetchMock = renderApp('/boards/1', {
      ...asGuest,
      'GET /api/v1/boards/1': ok(board(1, { commentCount: 1 })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([comment(1)])),
    })

    expect(await screen.findByRole('heading', { name: '글 1' })).toBeInTheDocument()
    expect(screen.getByText(/본문 1/)).toHaveTextContent('본문 1 둘째 줄')
    expect(await screen.findByText('댓글 내용 1')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '댓글 1' })).toBeInTheDocument()
    const guestFields = screen.getByRole('group', { name: '비회원으로 쓰기' })
    expect(within(guestFields).getByLabelText('닉네임')).toBeInTheDocument()
    expect(within(guestFields).getByLabelText('댓글 비밀번호')).toHaveAttribute('autocomplete', 'new-password')
    expect(screen.queryByRole('link', { name: '수정' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '삭제' })).not.toBeInTheDocument()
    expect(calls(fetchMock, 'GET /api/v1/members/me')).toHaveLength(0)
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
    expect(await screen.findByRole('heading', { name: '여기에는 아무것도 없어요' })).toBeInTheDocument()
  })

  it('내 글은 비밀번호를 확인하고 지운 뒤 목록으로 간다', async () => {
    const fetchMock = renderApp('/boards/1', {
      ...asMember,
      'GET /api/v1/boards/1': ok(board(1, { mine: true })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      [CHECK]: onlyRight,
      'DELETE /api/v1/boards/1': ok(null),
      'GET /api/v1/boards?page=0': ok(page([])),
    })

    expect(await screen.findByRole('link', { name: '수정' })).toHaveAttribute('href', '/boards/1/edit')
    await userEvent.click(screen.getByRole('button', { name: '삭제' }))
    const dialog = await answer('글 삭제', '다음')
    const password = within(dialog).getByLabelText('비밀번호')
    expect(within(dialog).getByRole('alert')).toHaveTextContent('비밀번호를 넣어 주세요.')
    expect(calls(fetchMock, CHECK)).toHaveLength(0)
    expect(dialog).toHaveTextContent('로그인할 때 쓰는 비밀번호')
    expect(password).toHaveAttribute('autocomplete', 'current-password')

    await answer('글 삭제', '다음', 'wrong')
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('비밀번호가 올바르지 않습니다.')
    expect(password).toHaveFocus()
    expect(password).toHaveAccessibleDescription('비밀번호가 올바르지 않습니다.')

    // 틀린 글자가 골라져 있어 바로 다시 쓴다. Enter를 이어서 눌러도 취소일 뿐 지워지지 않는다
    await userEvent.keyboard('right{Enter}')
    await screen.findByRole('dialog', { name: '정말 지울까요?' })
    expect(within(dialog).getByRole('button', { name: '취소' })).toHaveFocus()
    await userEvent.keyboard('{Enter}')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(calls(fetchMock, 'DELETE /api/v1/boards/1')).toHaveLength(0)

    // 다시 열면 비밀번호부터 묻고, 넣었던 글자는 없다
    await userEvent.click(screen.getByRole('button', { name: '삭제' }))
    expect(await screen.findByLabelText('비밀번호')).toHaveValue('')
    await answer('글 삭제', '다음', 'right')
    await answer('정말 지울까요?', '지우기')

    expect(await screen.findByText('아직 글이 없어요')).toBeInTheDocument()
    expect(screen.getByText('글을 지웠습니다.')).toBeInTheDocument()
    expect(calls(fetchMock, 'DELETE /api/v1/boards/1')).toHaveLength(1)
    expect(bodyOf(fetchMock, 'DELETE /api/v1/boards/1')).toEqual({ password: 'right' })
  })

  it('확인을 기다리는 동안 닫으면 다음으로 넘어가지 않고, 막혔으면 이유를 보여 준다', async () => {
    const fetchMock = renderApp('/boards/1', {
      ...asMember,
      'GET /api/v1/boards/1': ok(board(1, { mine: true })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      [CHECK]: fail(429, 'ERR-024', '비밀번호를 여러 번 틀렸습니다.'),
    })
    await userEvent.click(await screen.findByRole('button', { name: '삭제' }))
    await answer('글 삭제', '다음', 'pw')
    expect(await screen.findByRole('alert')).toHaveTextContent('비밀번호를 여러 번 틀렸습니다.')

    const reply = fetchMock.getMockImplementation()!
    let release = () => {}
    const held = new Promise<void>((resolve) => (release = resolve))
    fetchMock.mockImplementation(async (url, init) => {
      if (!url.endsWith('/password-check')) return reply(url, init)
      await held
      return new Response(JSON.stringify(ok(null).body))
    })
    await answer('글 삭제', '다음', 'pw')
    expect(screen.getByRole('button', { name: '다음' })).toBeDisabled()
    await userEvent.click(screen.getByRole('button', { name: '취소' }))
    release()
    await new Promise((resolve) => setTimeout(resolve, 50))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('지우는 동안에는 다시 누를 수 없고, 실패하면 창에 이유를 보여 준다', async () => {
    const fetchMock = renderApp('/boards/1', {
      ...asMember,
      'GET /api/v1/boards/1': ok(board(1, { mine: true })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      [CHECK]: ok(null),
      'DELETE /api/v1/boards/1': fail(503, 'ERR-033', '잠시 후 다시 시도해 주세요.'),
    })
    await userEvent.click(await screen.findByRole('button', { name: '삭제' }))
    await answer('글 삭제', '다음', 'pw')
    const reply = fetchMock.getMockImplementation()!
    let release = () => {}
    const held = new Promise<void>((resolve) => (release = resolve))
    fetchMock.mockImplementation(async (url, init) => {
      if (init?.method === 'DELETE') await held
      return reply(url, init)
    })

    const dialog = await answer('정말 지울까요?', '지우기')
    expect(within(dialog).getByRole('button', { name: '지우기' })).toBeDisabled()
    expect(within(dialog).getByRole('button', { name: '취소' })).toBeDisabled()
    release()
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('잠시 후 다시 시도해 주세요.')
    expect(within(dialog).getByRole('button', { name: '취소' })).toHaveFocus()
    expect(calls(fetchMock, 'DELETE /api/v1/boards/1')).toHaveLength(1)
  })

  it('보던 말머리와 검색어의 목록으로 돌아가고, 그사이 지워진 글이면 이유를 알린다', async () => {
    const LIST = '/api/v1/boards?page=0&category=QUESTION&keyword=%EA%B8%80'
    renderApp('/boards?category=QUESTION&keyword=글', {
      ...asMember,
      'GET /api/v1/boards/popular': ok([]),
      [`GET ${LIST}`]: ok(page([board(1)])),
      'GET /api/v1/boards/1': ok(board(1, { mine: true })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      [CHECK]: fail(404, 'ERR-019', '게시글을 찾을 수 없습니다.'),
    })
    await userEvent.click(await screen.findByRole('link', { name: '글 1' }))
    await userEvent.click(await screen.findByRole('button', { name: '삭제' }))
    await answer('글 삭제', '다음', 'pw')

    expect(await screen.findByText('이미 지워진 글입니다.')).toBeInTheDocument()
    expect(within(await screen.findByRole('group', { name: '말머리' })).getByRole('button', { name: '질문' })).toHaveAttribute('aria-pressed', 'true')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('확인하다 로그인이 끝났으면 창을 닫고 로그인 안내를 보여 준다', async () => {
    renderApp('/boards/1', {
      ...asMember,
      'GET /api/v1/boards/1': ok(board(1, { mine: true })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      [CHECK]: fail(401, 'ERR-002', '로그인 해주세요.'),
    })
    await userEvent.click(await screen.findByRole('button', { name: '삭제' }))
    await answer('글 삭제', '다음', 'pw')
    expect(await screen.findByRole('status', { name: '로그인 필요' })).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('비밀번호가 없는 소셜 회원은 비밀번호 대신 한 번 더 확인하고 지운다 (#168)', async () => {
    const fetchMock = renderApp('/boards/1', {
      ...asMember,
      'GET /api/v1/members/me': ok({ ...profile, linkedProviders: ['google'], hasPassword: false }),
      'GET /api/v1/boards/1': ok(board(1, { mine: true })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      'DELETE /api/v1/boards/1': ok(null),
      'GET /api/v1/boards?page=0': ok(page([])),
    })

    await userEvent.click(await screen.findByRole('button', { name: '삭제' }))
    const dialog = await screen.findByRole('dialog', { name: '글 삭제' })
    expect(dialog).toHaveTextContent('이 글을 지울까요? 되돌릴 수 없습니다.')
    expect(within(dialog).queryByLabelText('비밀번호')).not.toBeInTheDocument()
    expect(within(dialog).getByRole('button', { name: '취소' })).toHaveFocus()
    expect(calls(fetchMock, 'DELETE /api/v1/boards/1')).toHaveLength(0)
    await userEvent.click(within(dialog).getByRole('button', { name: '지우기' }))

    expect(await screen.findByText('아직 글이 없어요')).toBeInTheDocument()
    expect(bodyOf(fetchMock, 'DELETE /api/v1/boards/1')).toEqual({ password: null })
  })

  it('댓글을 달면 목록과 댓글 수가 바뀌고, 글은 다시 받지 않는다 (조회수 유지)', async () => {
    let comments = [comment(1)]
    const fetchMock = renderApp('/boards/1', {
      ...asMember,
      'GET /api/v1/boards/1': ok(board(1, { commentCount: 1 })),
      'GET /api/v1/boards/1/comments?page=0': () => ok(page(comments)),
      'POST /api/v1/boards/1/comments': () => {
        comments = [...comments, comment(2, { content: '새 댓글', mine: true })]
        return { status: 201, body: { success: true, data: { commentId: 2, page: 0 } } }
      },
    })

    await screen.findByText('댓글 내용 1')
    await userEvent.type(screen.getByRole('textbox', { name: '나로 댓글 쓰기' }), '  새 댓글 ')
    await userEvent.click(screen.getByRole('button', { name: '댓글 쓰기' }))

    expect(await screen.findByText('새 댓글')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '댓글 2' })).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: '나로 댓글 쓰기' })).toHaveValue('')
    expect(bodyOf(fetchMock, 'POST /api/v1/boards/1/comments')).toEqual({ content: '새 댓글' })
    expect(calls(fetchMock, 'GET /api/v1/boards/1')).toHaveLength(1)
  })

  it('글을 쓴 회원의 댓글과 답글에는 글쓴이라고 표시한다 (#338)', async () => {
    renderApp('/boards/1', {
      ...asGuest,
      'GET /api/v1/boards/1': ok(board(1)),
      'GET /api/v1/boards/1/comments?page=0': ok(page([comment(1, { replies: [comment(2, { postWriter: true })] }), comment(3)])),
    })

    expect(await screen.findByText('글쓴이')).toBeInTheDocument()
    expect(within(screen.getByRole('list', { name: '답글' })).getByText('글쓴이')).toBeInTheDocument()
  })

  it.each([
    ['나무', '나무로'],
    ['연필', '연필로'],
    ['컵', '컵으로'],
    ['gpu7', 'gpu7(으)로'],
  ])('%s 회원의 쓰기 칸은 "%s 댓글 쓰기"다 (#338)', async (nickname, label) => {
    renderApp('/boards/1', {
      ...asMember,
      'GET /api/v1/auth/me': ok({ ...member, nickname }),
      'GET /api/v1/boards/1': ok(board(1)),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
    })
    expect(await screen.findByRole('textbox', { name: `${label} 댓글 쓰기` })).toBeInTheDocument()
  })

  it('댓글을 쓰는 동안 로그인이 풀리면 쓰기 칸 이름에서 닉네임만 빼고 쓰던 내용은 둔다 (#338)', async () => {
    let me: { memberId: string | null; role: string } = member
    renderApp('/boards/1', {
      'GET /api/v1/auth/me': () => ok(me),
      'GET /api/v1/boards/1': ok(board(1)),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
    })
    await userEvent.type(await screen.findByRole('textbox', { name: '나로 댓글 쓰기' }), '쓰던 댓글')

    me = guest
    window.dispatchEvent(new Event('offline'))
    window.dispatchEvent(new Event('online'))
    expect(await screen.findByRole('link', { name: '로그인' })).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: '댓글 쓰기' })).toHaveValue('쓰던 댓글')
    expect(screen.queryByRole('group', { name: '비회원으로 쓰기' })).not.toBeInTheDocument()
  })

  it('내 댓글만 지울 수 있다', async () => {
    let comments = [comment(1, { mine: true }), comment(2)]
    const fetchMock = renderApp('/boards/1', {
      ...asMember,
      'GET /api/v1/boards/1': ok(board(1, { commentCount: 2 })),
      'GET /api/v1/boards/1/comments?page=0': () => ok(page(comments)),
      [CHECK_COMMENT]: ok(null),
      'DELETE /api/v1/comments/1': () => {
        comments = comments.slice(1)
        return ok(null)
      },
    })

    await screen.findByText('댓글 내용 2')
    expect(screen.getAllByRole('button', { name: '삭제' })).toHaveLength(1)
    expect(screen.queryByRole('button', { name: '관리자 삭제' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '삭제' }))
    await answer('댓글 삭제', '다음', 'pw')
    await answer('정말 지울까요?', '지우기')

    expect(await screen.findByRole('heading', { name: '댓글 1' })).toBeInTheDocument()
    expect(await screen.findByText('댓글을 지웠습니다.')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '댓글 1' })).toHaveFocus() // 누른 버튼은 댓글과 함께 사라졌다
    await vi.waitFor(() => expect(screen.queryByText('댓글 내용 1')).not.toBeInTheDocument())
    expect(bodyOf(fetchMock, 'DELETE /api/v1/comments/1')).toEqual({ password: 'pw' })
  })
})

describe('댓글과 답글 (#259)', () => {
  const POST = 'POST /api/v1/boards/1/comments'
  const replied = comment(1, { replies: [comment(11, { content: '답글 하나' }), comment(12, { content: '답글 둘', nickname: '손님', guest: true })] })
  const open = (comments: unknown[] | (() => unknown[]), extra: Routes = {}, who: Routes = asMember) =>
    renderApp('/boards/1', {
      ...who,
      'GET /api/v1/boards/1': ok(board(1, { commentCount: 4 })),
      'GET /api/v1/boards/1/comments?page=0': () => ok(page(typeof comments === 'function' ? comments() : comments)),
      ...extra,
    })
  const created = (commentId: number, inPage = 0) => ({ status: 201, body: { success: true, data: { commentId, page: inPage } } })
  const item = (id: number) => document.getElementById(`comment-${id}`)!

  it('답글은 그 댓글 아래에 모두 보이고, 쓰기 칸은 목록 아래에 있다', async () => {
    open([replied, comment(2)])

    const replies = within(await screen.findByRole('list', { name: '답글' })).getAllByRole('listitem')
    expect(replies.map((r) => r.textContent)).toEqual([expect.stringContaining('답글 하나'), expect.stringContaining('손님비회원')])
    const list = screen.getByRole('list', { name: '댓글' })
    const form = await screen.findByRole('form', { name: '댓글 쓰기' })
    expect(list.compareDocumentPosition(form) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  })

  it('지운 댓글은 자리와 답글만 보이고, 답글 쓰기와 삭제가 없다', async () => {
    open([{ ...replied, deleted: true, content: '', nickname: '', replies: [comment(11, { content: '남은 답글' })] }], {}, asAdmin)

    expect(await screen.findByText('삭제된 댓글입니다')).toBeInTheDocument()
    expect(screen.getByText('남은 답글')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '답글 쓰기' })).not.toBeInTheDocument()
    expect(within(item(1)).getAllByRole('button', { name: '관리자 삭제' })).toHaveLength(1) // 답글의 것만
  })

  it('답글을 쓰면 그 자리에 보이고, 커서가 답글 쓰기 버튼으로 돌아오고, 등록됐다고 알린다', async () => {
    let comments = [comment(1), comment(2)]
    const fetchMock = open(() => comments, {
      [POST]: () => {
        comments = [comment(1, { replies: [comment(3, { content: '새 답글', mine: true })] }), comment(2)]
        return created(3)
      },
    })

    await screen.findByText('댓글 내용 1')
    const button = within(item(1)).getByRole('button', { name: '답글 쓰기' })
    await userEvent.click(button)
    expect(screen.getByRole('textbox', { name: '나로 답글 쓰기' })).toHaveFocus()
    expect(button).toHaveAttribute('aria-expanded', 'true')
    await userEvent.keyboard(' 새 답글 ')
    await userEvent.click(screen.getByRole('button', { name: '답글 올리기' }))

    expect(await within(item(1)).findByText('새 답글')).toBeInTheDocument()
    expect(bodyOf(fetchMock, POST)).toEqual({ content: '새 답글', parentId: 1 })
    await waitFor(() => expect(screen.queryByRole('form', { name: '답글 쓰기' })).not.toBeInTheDocument())
    expect(button).toHaveFocus()
    expect(button).toHaveTextContent('답글 쓰기')
    expect(screen.getByText('답글을 올렸습니다.')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '댓글 5' })).toBeInTheDocument()
    expect(calls(fetchMock, 'GET /api/v1/boards/1')).toHaveLength(1)
  })

  it('쓰기 칸은 하나만 열리고, 다른 댓글로 옮겨도 쓰던 내용이 남는다. 취소하면 지우고 버튼으로 돌아온다', async () => {
    open([comment(1), comment(2)])

    await screen.findByText('댓글 내용 1')
    await userEvent.click(within(item(1)).getByRole('button', { name: '답글 쓰기' }))
    await userEvent.keyboard('쓰던 말')
    await userEvent.click(within(item(2)).getByRole('button', { name: '답글 쓰기' }))
    expect(screen.getAllByRole('form', { name: '답글 쓰기' })).toHaveLength(1)
    expect(screen.getByRole('textbox', { name: '나로 답글 쓰기' })).toHaveValue('')

    await userEvent.click(within(item(1)).getByRole('button', { name: '쓰던 답글 이어 쓰기' }))
    expect(screen.getByRole('textbox', { name: '나로 답글 쓰기' })).toHaveValue('쓰던 말')
    expect(screen.getByRole('textbox', { name: '나로 답글 쓰기' })).toHaveFocus()

    await userEvent.click(screen.getByRole('button', { name: '취소' }))
    expect(screen.queryByRole('form', { name: '답글 쓰기' })).not.toBeInTheDocument()
    expect(within(item(1)).getByRole('button', { name: '답글 쓰기' })).toHaveFocus()
  })

  it('올리는 동안 다른 댓글의 칸으로 옮겨도, 올린 답글이 쓰던 내용으로 남지 않고 커서를 뺏지 않는다', async () => {
    const fetchMock = open([comment(1), comment(2)], { [POST]: created(3) })
    await screen.findByText('댓글 내용 1')
    const reply = fetchMock.getMockImplementation()!
    let release = () => {}
    const held = new Promise<void>((resolve) => (release = resolve))
    fetchMock.mockImplementation(async (url, init) => {
      if (init?.method === 'POST') await held
      return reply(url, init)
    })

    await userEvent.click(within(item(1)).getByRole('button', { name: '답글 쓰기' }))
    await userEvent.keyboard('올린 답글')
    await userEvent.click(screen.getByRole('button', { name: '답글 올리기' }))
    await userEvent.click(within(item(2)).getByRole('button', { name: '답글 쓰기' }))
    release()

    expect(await screen.findByText('답글을 올렸습니다.')).toBeInTheDocument()
    expect(within(item(1)).getByRole('button', { name: '답글 쓰기' })).toBeInTheDocument()
    expect(within(item(2)).getByRole('textbox', { name: '나로 답글 쓰기' })).toHaveFocus()
  })

  it('답글을 올리지 못하면 이유를 보여 주고 쓰던 내용을 둔다', async () => {
    open([comment(1)], { [POST]: fail(400, 'ERR-040', '지웠거나 없는 댓글에는 답글을 쓸 수 없습니다.') })

    await userEvent.click(await screen.findByRole('button', { name: '답글 쓰기' }))
    await userEvent.keyboard('답글')
    await userEvent.click(screen.getByRole('button', { name: '답글 올리기' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('지웠거나 없는 댓글에는')
    expect(screen.getByRole('textbox', { name: '나로 답글 쓰기' })).toHaveValue('답글')
  })

  describe('답글에 답글 쓰기 (#334)', () => {
    const replyBox = () => screen.getByRole<HTMLTextAreaElement>('textbox', { name: '나로 답글 쓰기' })
    const press = (id: number, name = '답글 쓰기') => userEvent.click(within(item(id)).getByRole('button', { name }))

    it('칸에 @닉네임이 들어 있고 커서는 그 뒤에 있다. 같은 댓글의 답글로 올리고 누른 버튼으로 돌아온다', async () => {
      const fetchMock = open([replied], { [POST]: created(13) })
      await screen.findByText('답글 하나')

      await press(12)
      expect(replyBox()).toHaveValue('@손님 ')
      expect(replyBox()).toHaveFocus()
      expect(replyBox().selectionStart).toBe('@손님 '.length)
      expect(screen.getByRole('button', { name: '답글 올리기' })).toBeDisabled() // 이름만 있고 쓴 말이 없다
      await userEvent.keyboard('고마워요')
      await userEvent.click(screen.getByRole('button', { name: '답글 올리기' }))

      expect(await screen.findByText('답글을 올렸습니다.')).toBeInTheDocument()
      expect(bodyOf(fetchMock, POST)).toEqual({ content: '@손님 고마워요', parentId: 1 })
      expect(within(item(12)).getByRole('button', { name: '답글 쓰기' })).toHaveFocus()
    })

    it('@닉네임은 지울 수 있고, 쓰던 말은 누른 답글마다 따로 남는다. 열었다 닫기만 하면 남지 않는다', async () => {
      open([replied])
      await screen.findByText('답글 하나')

      await press(11)
      await userEvent.clear(replyBox())
      await userEvent.keyboard('이름 없이')
      await press(12)
      expect(replyBox()).toHaveValue('@손님 ')
      await press(11, '쓰던 답글 이어 쓰기')
      expect(replyBox()).toHaveValue('이름 없이')
      expect(within(item(12)).getByRole('button', { name: '답글 쓰기' })).toBeInTheDocument()
    })

    it('댓글에 바로 다는 답글과 탈퇴한 회원에게 다는 답글에는 @를 넣지 않는다', async () => {
      open([comment(1, { replies: [comment(11, { nickname: '탈퇴한 회원' })] })])
      await screen.findByText('댓글 내용 11')

      await userEvent.click(document.getElementById('reply-to-1')!)
      expect(replyBox()).toHaveValue('')
      await press(11)
      expect(replyBox()).toHaveValue('')
    })

    it('답글 맨 앞의 @닉네임만 색으로 구분한다', async () => {
      open([
        comment(1, {
          content: '@댓글은 그대로',
          replies: [comment(11, { content: '@손님, me@test.com 으로' }), comment(12, { content: '<b>@중간</b>' })],
        }),
      ])

      expect(await screen.findByText('@손님')).toHaveClass('text-accent')
      expect(within(item(11)).getByText(/me@test\.com/)).toHaveTextContent('@손님, me@test.com 으로')
      expect(screen.getByText('<b>@중간</b>')).not.toHaveClass('text-accent')
      expect(screen.getByText('@댓글은 그대로')).not.toHaveClass('text-accent')
    })
  })

  it('비회원은 닉네임을 한 번만 넣고, 비밀번호는 칸마다 넣는다', async () => {
    const fetchMock = open([comment(1), comment(2)], { [POST]: created(3) }, asGuest)

    const form = await screen.findByRole('form', { name: '댓글 쓰기' })
    await userEvent.type(within(form).getByLabelText('닉네임'), '나그네')
    await userEvent.type(within(form).getByLabelText('댓글 비밀번호'), 'pw5678')
    await userEvent.type(within(form).getByLabelText('댓글'), '새 댓글')
    await userEvent.click(within(form).getByRole('button', { name: '댓글 쓰기' }))
    await waitFor(() => expect(within(form).getByLabelText('댓글 비밀번호')).toHaveValue(''))
    expect(within(form).getByLabelText('닉네임')).toHaveValue('나그네')

    await userEvent.click(within(item(1)).getByRole('button', { name: '답글 쓰기' }))
    const reply = screen.getByRole('form', { name: '답글 쓰기' })
    expect(within(reply).getByLabelText('닉네임')).toHaveValue('나그네')
    expect(within(reply).getByLabelText('답글 비밀번호')).toHaveFocus() // 비어 있는 첫 칸
    await userEvent.keyboard('pw0000')
    await userEvent.type(within(reply).getByLabelText('답글'), '새 답글')
    await userEvent.click(within(reply).getByRole('button', { name: '답글 올리기' }))
    await waitFor(() => expect(calls(fetchMock, POST)).toHaveLength(2))
    expect(JSON.parse(calls(fetchMock, POST)[1][1]!.body as string)).toEqual({ content: '새 답글', parentId: 1, guestNickname: '나그네', guestPassword: 'pw0000' })
  })

  it('댓글을 쓰면 새 댓글이 있는 쪽으로 가서 보이는 곳까지 옮긴다', async () => {
    const scroll = vi.spyOn(Element.prototype, 'scrollIntoView')
    open([], {
      'GET /api/v1/boards/1/comments?page=0': ok(page([comment(1)], 0, 2)),
      'GET /api/v1/boards/1/comments?page=1': ok(page([comment(20, { content: '새 댓글' })], 1, 2)),
      [POST]: created(20, 1),
    })

    await userEvent.type(await screen.findByRole('textbox', { name: '나로 댓글 쓰기' }), '새 댓글')
    await userEvent.click(screen.getByRole('button', { name: '댓글 쓰기' }))

    expect(await within(await screen.findByRole('list', { name: '댓글' })).findByText('새 댓글')).toBeInTheDocument()
    expect(scroll.mock.contexts).toEqual([item(20)])
    expect(screen.getByText('댓글을 올렸습니다.')).toBeInTheDocument()
  })

  it('답글을 지울 때 그사이 지워졌으면 이유를 알리고 목록과 댓글 수를 고친다', async () => {
    let gone = false
    open(() => [comment(1, { replies: gone ? [] : [comment(11, { content: '내 답글', mine: true })] })], {
      'POST /api/v1/comments/11/password-check': () => {
        gone = true
        return fail(404, 'ERR-020', '댓글을 찾을 수 없습니다.')
      },
    })

    await screen.findByText('내 답글')
    await userEvent.click(screen.getByRole('button', { name: '삭제' }))
    await answer('답글 삭제', '다음', 'pw')
    expect(await screen.findByText('이미 지워진 답글입니다.')).toBeInTheDocument()
    expect(screen.queryByText('내 답글')).not.toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '댓글 3' })).toHaveFocus()
  })

  it('마지막 쪽의 하나 남은 댓글을 지우면 앞 쪽으로 간다', async () => {
    let gone = false
    open([], {
      'GET /api/v1/boards/1/comments?page=0': () => ok(page([comment(1)], 0, gone ? 1 : 2)),
      'GET /api/v1/boards/1/comments?page=1': () => ok(gone ? { ...page([], 1, 1), totalElements: 10 } : page([comment(20, { mine: true })], 1, 2)),
      'POST /api/v1/comments/20/password-check': ok(null),
      'DELETE /api/v1/comments/20': () => {
        gone = true
        return ok(null)
      },
    })

    await screen.findByText('댓글 내용 1')
    await userEvent.click(screen.getByRole('button', { name: '다음' }))
    await screen.findByText('댓글 내용 20')
    await userEvent.click(screen.getByRole('button', { name: '삭제' }))
    await answer('댓글 삭제', '다음', 'pw')
    await answer('정말 지울까요?', '지우기')

    expect(await screen.findByText('댓글 내용 1')).toBeInTheDocument()
    expect(screen.queryByText('댓글 내용 20')).not.toBeInTheDocument()
  })
})

describe('댓글과 답글 고치기 (#344)', () => {
  const EDIT = 'PUT /api/v1/comments/1'
  const LIST = 'GET /api/v1/boards/1/comments?page=0'
  type Saved = ReturnType<typeof comment> & { updatedAt?: string }
  /** 저장하면 고친 댓글이 목록에 온다 */
  const open = (first: Saved, extra: Routes = {}, as: Routes = asMember) => {
    const state = { comments: [first, comment(2)] as unknown[] }
    const fetchMock = renderApp('/boards/1', {
      ...as,
      'GET /api/v1/boards/1': ok(board(1, { commentCount: 2 })),
      [LIST]: () => ok(page(state.comments)),
      [EDIT]: (init) => {
        state.comments = [{ ...first, content: JSON.parse(init!.body as string).content, updatedAt: '2026-12-03T09:30:00' }, comment(2)]
        return ok(null)
      },
      ...extra,
    })
    return { fetchMock, state }
  }
  const mine = comment(1, { mine: true })
  const item = (id: number) => document.getElementById(`comment-${id}`)!
  const field = () => screen.getByRole('textbox', { name: '댓글 내용' })
  const editButton = async () => {
    await screen.findByRole('list', { name: '댓글' })
    return within(item(1)).findByRole('button', { name: '수정' })
  }
  const type = async (text: string) => {
    await userEvent.clear(field())
    await userEvent.type(field(), text)
  }
  const save = () => userEvent.click(screen.getByRole('button', { name: '저장' }))

  it('내 댓글을 그 자리에서 고치면 고친 때가 붙고, 커서가 수정 버튼으로 돌아온다', async () => {
    const { fetchMock } = open(mine)
    await userEvent.click(await editButton())
    expect(field()).toHaveFocus()
    expect(field()).toHaveValue('댓글 내용 1')
    expect(screen.getByRole('button', { name: '저장' })).toBeDisabled() // 바꾼 것이 없다
    expect(within(item(1)).queryByRole('button', { name: '수정' })).not.toBeInTheDocument()
    await type(' 고친 댓글 ')
    await save()

    expect(await editButton()).toHaveFocus() // 칸이 닫힌 뒤
    expect(within(item(1)).getByText('고친 댓글')).toBeInTheDocument()
    expect(item(1)).toHaveTextContent('2026.12.02 (수정 2026.12.03)')
    expect(item(2)).not.toHaveTextContent('(수정')
    expect(screen.queryByRole('form', { name: '댓글 수정' })).not.toBeInTheDocument()
    expect(screen.getByText('댓글을 고쳤습니다.')).toBeInTheDocument()
    expect(bodyOf(fetchMock, EDIT)).toEqual({ content: '고친 댓글' })
    expect(screen.getByRole('heading', { name: '댓글 2' })).toBeInTheDocument()
    expect(calls(fetchMock, 'GET /api/v1/boards/1')).toHaveLength(1) // 글을 다시 받으면 조회수가 오른다
  })

  it('저장하는 동안에는 더 쓸 수 없어, 나중에 쓴 글이 사라지거나 두 번 보내지 않는다', async () => {
    const { fetchMock } = open(mine)
    await userEvent.click(await editButton())
    await type('고친 댓글')
    const reply = fetchMock.getMockImplementation()!
    let release = () => {}
    const held = new Promise<void>((resolve) => (release = resolve))
    fetchMock.mockImplementation(async (url, init) => {
      if (init?.method === 'PUT') await held
      return reply(url, init)
    })
    await save()
    await userEvent.type(field(), ' 더 쓴 글')
    expect(field()).toHaveValue('고친 댓글')
    expect(screen.getByRole('button', { name: '저장 중…' })).toBeDisabled()
    release()
    expect(await editButton()).toHaveFocus() // 칸이 닫힌 뒤
    expect(within(item(1)).getByText('고친 댓글')).toBeInTheDocument()
    expect(calls(fetchMock, EDIT)).toHaveLength(1)
  })

  it('취소하면 그대로 두고 수정 버튼으로 돌아온다. 남의 댓글에는 수정이 없다', async () => {
    const { fetchMock } = open(mine)
    await userEvent.click(await editButton())
    await type('버릴 글')
    await userEvent.click(screen.getByRole('button', { name: '취소' }))
    expect(within(item(1)).getByText('댓글 내용 1')).toBeInTheDocument()
    expect(await editButton()).toHaveFocus()
    expect(within(item(2)).queryByRole('button', { name: '수정' })).not.toBeInTheDocument()
    expect(calls(fetchMock, EDIT)).toHaveLength(0)
  })

  it('내 답글은 지운 댓글 아래에 있어도 고친다', async () => {
    const reply = comment(3, { mine: true, content: '@손님 답글' })
    const { fetchMock } = open(comment(1, { deleted: true, content: '', nickname: '', replies: [reply] }), { 'PUT /api/v1/comments/3': ok(null) })
    await userEvent.click(await within(await screen.findByRole('list', { name: '답글' })).findByRole('button', { name: '수정' }))
    const area = screen.getByRole('textbox', { name: '답글 내용' })
    expect(area).toHaveValue('@손님 답글')
    await userEvent.type(area, ' 고침')
    await save()
    await waitFor(() => expect(screen.queryByRole('form', { name: '답글 수정' })).not.toBeInTheDocument())
    expect(bodyOf(fetchMock, 'PUT /api/v1/comments/3')).toEqual({ content: '@손님 답글 고침' })
  })

  it('비회원 댓글은 비밀번호가 맞아야 칸이 열리고, 저장할 때 그 비밀번호를 보낸다', async () => {
    const { fetchMock } = open(comment(1, { nickname: '손님', guest: true }), { [CHECK_COMMENT]: onlyRight }, asGuest)
    await userEvent.click(await editButton())
    const dialog = await answer('댓글 수정', '수정하기', 'wrong')
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('비밀번호가 올바르지 않습니다.')
    expect(screen.queryByRole('form', { name: '댓글 수정' })).not.toBeInTheDocument()
    await userEvent.clear(within(dialog).getByLabelText('비밀번호'))
    await answer('댓글 수정', '수정하기', 'right')

    await screen.findByRole('form', { name: '댓글 수정' })
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(field()).toHaveFocus()
    await type('고친 댓글')
    await save()
    expect(await editButton()).toHaveFocus() // 칸이 닫힌 뒤
    expect(within(item(1)).getByText('고친 댓글')).toBeInTheDocument()
    expect(bodyOf(fetchMock, EDIT)).toEqual({ content: '고친 댓글', guestPassword: 'right' })
  })

  it('고칠 때도 확인하도록 켰으면 내 댓글도 계정 비밀번호가 맞아야 칸이 열리고, 저장할 때 보낸다 (#364)', async () => {
    const { fetchMock } = open(mine, { [CHECK_COMMENT]: onlyRight, 'GET /api/v1/members/me': ok({ ...profile, confirmWrites: true }) })
    await screen.findByText('댓글 내용 1')
    await waitFor(async () => expect(await editButton()).toHaveAttribute('aria-haspopup', 'dialog'))
    await userEvent.click(await editButton())
    const dialog = await answer('댓글 수정', '수정하기', 'wrong')
    expect(dialog).toHaveTextContent('로그인할 때 쓰는 비밀번호를 넣으면 고칠 수 있습니다.')
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('비밀번호가 올바르지 않습니다.')
    await userEvent.clear(within(dialog).getByLabelText('비밀번호'))
    await answer('댓글 수정', '수정하기', 'right')

    await screen.findByRole('form', { name: '댓글 수정' })
    expect(field()).toHaveFocus()
    await type('고친 댓글')
    await save()
    expect(await editButton()).toHaveFocus() // 칸이 닫힌 뒤
    expect(bodyOf(fetchMock, EDIT)).toEqual({ content: '고친 댓글', accountPassword: 'right' })
  })

  it('관리자에게는 비회원 댓글의 수정이 없고, 자기 댓글에는 있다', async () => {
    open(comment(1, { nickname: '손님', guest: true, replies: [comment(3, { mine: true })] }), {}, asAdmin)
    await screen.findByText('댓글 내용 1')
    await within(item(1)).findByRole('button', { name: '관리자 삭제' })
    expect(within(item(1)).getAllByRole('button', { name: '수정' })).toHaveLength(1)
    expect(within(item(3)).getByRole('button', { name: '수정' })).toBeInTheDocument()
  })

  it('저장하지 못하면 이유를 보여 주고, 로그인이 끝났으면 로그인을 안내한다. 쓰던 글은 남아 다시 저장할 수 있다', async () => {
    const replies = [fail(500, 'ERR-001', '잠시 후 다시 시도해 주세요.'), fail(401, 'ERR-003', '로그인 해주세요.')]
    const { state } = open(mine, { [EDIT]: () => replies.shift() ?? ((state.comments = [{ ...mine, content: '고친 댓글' }]), ok(null)) })
    await userEvent.click(await editButton())
    await type('고친 댓글')
    await save()
    expect(await screen.findByRole('alert')).toHaveTextContent('잠시 후 다시 시도해 주세요.')
    await save()
    expect(await screen.findByRole('status', { name: '로그인 필요' })).toBeInTheDocument()
    expect(screen.getByRole('alert')).toHaveTextContent(LOGIN_AGAIN)
    expect(field()).toHaveValue('고친 댓글')
    await save()
    await waitFor(() => expect(screen.queryByRole('form', { name: '댓글 수정' })).not.toBeInTheDocument())
    expect(within(item(1)).getByText('고친 댓글')).toBeInTheDocument()
  })

  it('그사이 지워졌으면 알리고 목록을 다시 받는다', async () => {
    const { state } = open(mine, { [EDIT]: () => ((state.comments = [comment(2)]), fail(404, 'ERR-020', '댓글을 찾을 수 없습니다.')) })
    await userEvent.click(await editButton())
    await type('고친 댓글')
    await save()
    expect(await screen.findByText('이미 지워진 댓글입니다.')).toBeInTheDocument()
    expect(document.getElementById('comment-1')).not.toBeInTheDocument()
    expect(screen.getByRole('heading', { name: '댓글 1' })).toHaveFocus()
  })

  it('저장하는 동안 다른 칸에 쓰고 있으면, 그사이 지워졌어도 커서를 옮기지 않는다', async () => {
    const { fetchMock, state } = open(mine, { [EDIT]: () => ((state.comments = [comment(2)]), fail(404, 'ERR-020', '댓글을 찾을 수 없습니다.')) })
    await userEvent.click(await editButton())
    await type('고친 댓글')
    const reply = fetchMock.getMockImplementation()!
    let release = () => {}
    const held = new Promise<void>((resolve) => (release = resolve))
    fetchMock.mockImplementation(async (url, init) => {
      if (init?.method === 'PUT') await held
      return reply(url, init)
    })
    await save()
    await userEvent.click(screen.getByRole('textbox', { name: '나로 댓글 쓰기' }))
    release()
    expect(await screen.findByText('이미 지워진 댓글입니다.')).toBeInTheDocument()
    expect(screen.getByRole('textbox', { name: '나로 댓글 쓰기' })).toHaveFocus()
  })

  it('고치는 동안 답글을 올려 목록을 다시 받거나 쪽을 넘겨도 쓰던 글이 남는다', async () => {
    const { fetchMock } = open(mine, {
      [LIST]: ok(page([mine, comment(2)], 0, 2)),
      'GET /api/v1/boards/1/comments?page=1': ok(page([comment(20)], 1, 2)),
      'POST /api/v1/boards/1/comments': { status: 201, body: { success: true, data: { commentId: 9, page: 0 } } },
    })
    await userEvent.click(await editButton())
    await type('쓰던 글')
    await userEvent.click(within(item(2)).getByRole('button', { name: '답글 쓰기' }))
    await userEvent.type(screen.getByRole('textbox', { name: '나로 답글 쓰기' }), '답글')
    await userEvent.click(screen.getByRole('button', { name: '답글 올리기' }))
    await waitFor(() => expect(calls(fetchMock, LIST)).toHaveLength(2))
    expect(field()).toHaveValue('쓰던 글')

    await userEvent.click(screen.getByRole('button', { name: '다음' }))
    await screen.findByText('댓글 내용 20')
    await userEvent.click(screen.getByRole('button', { name: '이전' }))
    await waitFor(() => expect(field()).toHaveValue('쓰던 글'))
    expect(field()).not.toHaveFocus() // 누르던 쪽 번호에서 끌어오지 않는다
  })
})

describe('관리자 삭제 (#205)', () => {
  it('관리자는 남의 글을 비밀번호 없이 한 번 더 확인하고 지운 뒤 목록으로 간다', async () => {
    let reports = 1
    const fetchMock = renderApp('/boards/1', {
      ...asAdmin,
      'GET /api/v1/admin/todo': () => ok({ inquiries: 0, reports }),
      'GET /api/v1/boards/1': ok(board(1)),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      'DELETE /api/v1/admin/boards/1': () => ((reports = 0), ok(null)),
      'GET /api/v1/boards?page=0': ok(page([])),
    })

    await userEvent.click(await screen.findByRole('button', { name: '관리자 삭제' }))
    expect(screen.queryByRole('link', { name: '수정' })).not.toBeInTheDocument()
    const dialog = await screen.findByRole('dialog', { name: '글 삭제' })
    expect(dialog).toHaveTextContent('이 글을 지울까요? 신고 관리의 처리 완료에서 되살릴 수 있습니다.')
    expect(within(dialog).queryByLabelText('비밀번호')).not.toBeInTheDocument()
    expect(calls(fetchMock, 'DELETE /api/v1/admin/boards/1')).toHaveLength(0)
    await userEvent.click(within(dialog).getByRole('button', { name: '지우기' }))

    expect(await screen.findByText('아직 글이 없어요')).toBeInTheDocument()
    expect(calls(fetchMock, 'DELETE /api/v1/admin/boards/1')).toHaveLength(1)
    expect(await screen.findByRole('link', { name: '관리자 화면' })).toBeInTheDocument() // 글의 신고도 끝나 헤더의 수를 다시 받는다 (#389)
  })

  it('관리자는 남의 댓글을 지우고, 댓글 수가 준다', async () => {
    let comments = [comment(1), comment(2)]
    const fetchMock = renderApp('/boards/1', {
      ...asAdmin,
      'GET /api/v1/admin/todo': () => ok({ inquiries: 0, reports: comments.length - 1 }),
      'GET /api/v1/boards/1': ok(board(1, { commentCount: 2 })),
      'GET /api/v1/boards/1/comments?page=0': () => ok(page(comments)),
      'DELETE /api/v1/admin/comments/1': () => {
        comments = comments.slice(1)
        return ok(null)
      },
    })

    await screen.findByText('댓글 내용 2')
    const [first] = screen.getAllByRole('button', { name: '관리자 삭제' }).slice(1) // 첫 번째는 글의 관리자 삭제
    await userEvent.click(first)
    await answer('댓글 삭제', '지우기')

    expect(await screen.findByRole('heading', { name: '댓글 1' })).toBeInTheDocument()
    await vi.waitFor(() => expect(screen.queryByText('댓글 내용 1')).not.toBeInTheDocument())
    expect(calls(fetchMock, 'DELETE /api/v1/admin/comments/1')).toHaveLength(1)
    expect(await screen.findByRole('link', { name: '관리자 화면' })).toBeInTheDocument()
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
    await userEvent.click(screen.getByRole('button', { name: '올리기' }))

    expect(await screen.findByRole('heading', { name: '새 글' })).toBeInTheDocument()
    expect(bodyOf(fetchMock, 'POST /api/v1/boards')).toEqual({ category: 'FREE', model: null, boardTitle: '새 글', content: '내용입니다', imageIds: [] })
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
    expect(bodyOf(fetchMock, 'PUT /api/v1/boards/1')).toEqual({ category: 'FREE', model: null, boardTitle: '고친 제목', content: '본문 1\n둘째 줄' })
  })

  it('남의 글 수정 화면은 막는다', async () => {
    renderApp('/boards/1/edit', { ...asMember, 'GET /api/v1/boards/1': ok(board(1)) })
    expect(await screen.findByRole('alert')).toHaveTextContent('이 글은 쓴 사람만 고칠 수 있어요')
    expect(screen.queryByLabelText('제목')).not.toBeInTheDocument()
  })
})

describe('말머리와 모델 고르기 (#255)', () => {
  const created = { status: 201, body: { success: true, data: { boardId: 7 } } }
  const afterCreate: Routes = {
    'POST /api/v1/boards': created,
    'GET /api/v1/boards/7': ok(board(7, { mine: true })),
    'GET /api/v1/boards/7/comments?page=0': ok(page([])),
  }
  const writeAndSubmit = async (button: string) => {
    await userEvent.type(screen.getByLabelText('제목'), '새 글')
    await userEvent.type(screen.getByLabelText('내용'), '내용')
    await userEvent.click(screen.getByRole('button', { name: button }))
  }

  it('주소의 모델이 골라져 있고, 말머리는 자유로 시작해 고른 값으로 보낸다', async () => {
    const fetchMock = renderApp('/boards/new?model=rtx5070', { ...asMember, ...withModels, ...afterCreate })

    const select = await screen.findByLabelText('모델 (선택)')
    await within(select).findByRole('option', { name: 'RTX 5070' })
    expect(select).toHaveValue('rtx5070')
    const categories = within(screen.getByRole('group', { name: '말머리' }))
    expect(categories.getByRole('radio', { name: '자유' })).toBeChecked()
    await userEvent.click(categories.getByRole('radio', { name: '재입고 제보' }))
    await writeAndSubmit('올리기')

    await screen.findByRole('heading', { name: '글 7' })
    expect(bodyOf(fetchMock, 'POST /api/v1/boards')).toMatchObject({ category: 'RESTOCK', model: 'rtx5070' })
  })

  it('주소의 말머리가 골라져 있고, 로그인하고 와도 그대로다. 없는 값이면 자유 (#334)', async () => {
    let loggedIn = false
    renderApp('/boards/new?category=RESTOCK&model=rtx5070', {
      ...asMember,
      ...withModels,
      'GET /api/v1/auth/me': () => ok(loggedIn ? member : guest),
      'POST /api/v1/auth/login': () => {
        loggedIn = true
        return ok(member)
      },
    })
    expect(await screen.findByRole('radio', { name: '재입고 제보' })).toBeChecked()
    await userEvent.click(within(screen.getByRole('group', { name: '비회원으로 쓰기' })).getByRole('link', { name: '로그인' }))
    await userEvent.type(await screen.findByLabelText('이메일'), 'user1@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'pw')
    await userEvent.click(screen.getByRole('button', { name: '로그인' }))
    expect(await screen.findByRole('radio', { name: '재입고 제보' })).toBeChecked()
    expect(screen.queryByRole('group', { name: '비회원으로 쓰기' })).not.toBeInTheDocument()

    cleanup()
    renderApp('/boards/new?category=NOPE', { ...asMember, ...withModels })
    expect(await screen.findByRole('radio', { name: '자유' })).toBeChecked()
  })

  it('주소의 모델이 없는 값이면 고르지 않은 것으로 쓴다', async () => {
    const fetchMock = renderApp('/boards/new?model=rtx4070', { ...asMember, ...withModels, ...afterCreate })

    await screen.findByRole('option', { name: 'RTX 5070' })
    expect(screen.getByLabelText('모델 (선택)')).toHaveValue('')
    await writeAndSubmit('올리기')

    await screen.findByRole('heading', { name: '글 7' })
    expect(bodyOf(fetchMock, 'POST /api/v1/boards')).toMatchObject({ category: 'FREE', model: null })
  })

  const edit = (saved: string, models: Routes) =>
    renderApp('/boards/1/edit', {
      ...asMember,
      ...models,
      'GET /api/v1/boards/1': ok(board(1, { mine: true, category: 'REVIEW', model: saved })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      'PUT /api/v1/boards/1': ok(board(1, { mine: true })),
    })

  it('수정은 저장된 말머리와 모델로 시작하고, 모델 연결을 풀 수 있다', async () => {
    const fetchMock = edit('rtx5070', withModels)

    await screen.findByRole('option', { name: 'RTX 5070' })
    expect(screen.getByRole('radio', { name: '후기' })).toBeChecked()
    expect(screen.getByLabelText('모델 (선택)')).toHaveValue('rtx5070')
    await userEvent.selectOptions(screen.getByLabelText('모델 (선택)'), '고르지 않음')
    await userEvent.click(screen.getByRole('button', { name: '저장' }))

    await screen.findByRole('heading', { name: '글 1' })
    expect(bodyOf(fetchMock, 'PUT /api/v1/boards/1')).toMatchObject({ category: 'REVIEW', model: null })
  })

  it('추적을 그만둔 모델이 저장된 글도 고칠 수 있고, 저장하면 연결이 풀린다', async () => {
    const fetchMock = edit('rtx4070', withModels)

    await screen.findByRole('option', { name: 'RTX 5070' })
    expect(screen.getByLabelText('모델 (선택)')).toHaveValue('')
    await userEvent.click(screen.getByRole('button', { name: '저장' }))

    await screen.findByRole('heading', { name: '글 1' })
    expect(bodyOf(fetchMock, 'PUT /api/v1/boards/1')).toMatchObject({ model: null })
  })

  it('모델 목록을 못 받았으면 저장된 모델을 모르고 풀지 않는다', async () => {
    const fetchMock = edit('rtx5070', { 'GET /api/v1/product-models': { status: 500 } })

    expect(await screen.findByLabelText('모델 (선택)')).toHaveValue('rtx5070')
    await userEvent.click(screen.getByRole('button', { name: '저장' }))

    await screen.findByRole('heading', { name: '글 1' })
    expect(bodyOf(fetchMock, 'PUT /api/v1/boards/1')).toMatchObject({ model: 'rtx5070' })
  })
})

describe('비회원 글·댓글 (#230)', () => {
  const guestBoard = (id: number, extra: object = {}) => board(id, { nickname: '손님', guest: true, ...extra })

  async function fillGuestBoard(content = '내용입니다') {
    const fields = await screen.findByRole('group', { name: '비회원으로 쓰기' })
    await userEvent.type(within(fields).getByLabelText('닉네임'), '손님')
    await userEvent.type(within(fields).getByLabelText('글 비밀번호'), 'pw1234')
    await userEvent.type(screen.getByLabelText('제목'), '새 글')
    await userEvent.type(screen.getByLabelText('내용'), content)
    return fields
  }

  it('비로그인은 닉네임·비밀번호와 안내를 보고 비회원으로 쓴다. 회원 정보는 요청하지 않는다', async () => {
    const fetchMock = renderApp('/boards/new', {
      ...asGuest,
      'POST /api/v1/boards': { status: 201, body: { success: true, data: { boardId: 7 } } },
      'GET /api/v1/boards/7': ok(guestBoard(7, { boardTitle: '새 글' })),
      'GET /api/v1/boards/7/comments?page=0': ok(page([])),
    })

    const fields = await fillGuestBoard()
    expect(fields).toHaveTextContent('비밀번호를 잊으면 고치거나 지울 수 없습니다.')
    expect(fields).toHaveTextContent('링크와 사진은 넣을 수 없습니다.')
    expect(fields).toHaveTextContent('작성 IP를 3개월 동안 보관합니다')
    const password = within(fields).getByLabelText('글 비밀번호')
    expect(password).toHaveAttribute('type', 'password')
    expect(password).toHaveAttribute('autocomplete', 'new-password')
    await userEvent.click(screen.getByRole('button', { name: '올리기' }))

    expect(await screen.findByRole('heading', { name: '새 글' })).toBeInTheDocument()
    expect(screen.getByText('비회원')).toBeInTheDocument()
    expect(bodyOf(fetchMock, 'POST /api/v1/boards')).toEqual({
      category: 'FREE',
      model: null,
      boardTitle: '새 글',
      content: '내용입니다',
      guestNickname: '손님',
      guestPassword: 'pw1234',
    })
    expect(calls(fetchMock, 'GET /api/v1/members/me')).toHaveLength(0)
  })

  it('서버가 거절하면 그 메시지를 보여 주고 쓴 내용은 남는다', async () => {
    renderApp('/boards/new', {
      ...asGuest,
      'POST /api/v1/boards': fail(400, 'ERR-036', '비회원은 글과 댓글에 링크를 넣을 수 없습니다. 로그인하면 넣을 수 있습니다.'),
    })

    const fields = await fillGuestBoard('www.example.com 보세요')
    await userEvent.click(screen.getByRole('button', { name: '올리기' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('비회원은 글과 댓글에 링크를 넣을 수 없습니다.')
    expect(screen.getByLabelText('제목')).toHaveValue('새 글')
    expect(screen.getByLabelText('내용')).toHaveValue('www.example.com 보세요')
    expect(within(fields).getByLabelText('닉네임')).toHaveValue('손님')
    expect(within(fields).getByLabelText('글 비밀번호')).toHaveValue('pw1234')
  })

  it('로그인했는지 모르면 글쓰기 칸을 그리지 않고, 서버에 연결하지 못하면 다시 시도한다', async () => {
    let me: { status?: number; body?: unknown } = { status: 500 }
    renderApp('/boards/new', { 'GET /api/v1/auth/me': () => me })

    expect(screen.getByText('불러오는 중…')).toBeInTheDocument()
    expect(screen.queryByLabelText('제목')).not.toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: '서버에 연결하지 못했어요' })).toBeInTheDocument()
    expect(screen.queryByLabelText('닉네임')).not.toBeInTheDocument()

    me = ok(guest)
    await userEvent.click(screen.getByRole('button', { name: '다시 시도' }))
    expect(await screen.findByRole('group', { name: '비회원으로 쓰기' })).toBeInTheDocument()
  })

  it('로그인이 풀린 회원은 비회원 칸 없이 보내고 401이면 로그인 안내를 본다. 그 뒤 비로그인으로 확인돼도 비회원 칸으로 바꾸지 않는다', async () => {
    let me: { memberId: string | null; role: string } = member
    const fetchMock = renderApp('/boards/new', {
      'GET /api/v1/auth/me': () => ok(me),
      'GET /api/v1/members/me': { status: 401 },
      'POST /api/v1/boards': loginOrGuest,
    })

    await userEvent.type(await screen.findByLabelText('제목'), '쓰던 제목')
    await userEvent.type(screen.getByLabelText('내용'), '쓰던 내용')
    expect(screen.queryByRole('group', { name: '비회원으로 쓰기' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: '올리기' }))

    expect(await screen.findByRole('status', { name: '로그인 필요' })).toBeInTheDocument()
    expect(screen.getByRole('alert')).toHaveTextContent(LOGIN_AGAIN) // 이 화면에 없는 닉네임과 비밀번호 칸을 말하지 않는다 (#387)
    expect(bodyOf(fetchMock, 'POST /api/v1/boards')).toEqual({ category: 'FREE', model: null, boardTitle: '쓰던 제목', content: '쓰던 내용', imageIds: [] })

    // 끊겼던 인터넷이 다시 연결돼 me를 다시 받았더니 비로그인이다 (메뉴가 로그인으로 바뀐다)
    me = guest
    window.dispatchEvent(new Event('offline'))
    window.dispatchEvent(new Event('online'))
    expect(await screen.findByRole('link', { name: '로그인' })).toBeInTheDocument()
    expect(screen.queryByRole('group', { name: '비회원으로 쓰기' })).not.toBeInTheDocument()
    expect(screen.getByLabelText('제목')).toHaveValue('쓰던 제목')
    expect(screen.getByLabelText('내용')).toHaveValue('쓰던 내용')
  })

  it('회원이 글을 고치다 로그인이 풀리면 다시 로그인하라고 한다 (#387)', async () => {
    renderApp('/boards/1/edit', { ...asMember, 'GET /api/v1/boards/1': ok(board(1, { mine: true })), 'PUT /api/v1/boards/1': fail(401, 'ERR-002', '로그인 해주세요.') })
    await userEvent.type(await screen.findByLabelText('제목'), ' 고침')
    await userEvent.click(screen.getByRole('button', { name: '저장' }))

    expect(await screen.findByRole('alert')).toHaveTextContent(LOGIN_AGAIN)
    expect(screen.getByLabelText('제목')).toHaveValue('글 1 고침')
  })

  it.each(['댓글', '답글'])('회원이 %s을 쓰다 로그인이 풀리면 다시 로그인하라고 한다 (#387)', async (what) => {
    renderApp('/boards/1', {
      ...asMember,
      'GET /api/v1/boards/1': ok(board(1, { commentCount: 1 })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([comment(1)])),
      'POST /api/v1/boards/1/comments': loginOrGuest,
    })
    if (what === '답글') await userEvent.click(await screen.findByRole('button', { name: '답글 쓰기' }))
    const form = within(await screen.findByRole('form', { name: `${what} 쓰기` }))
    await userEvent.type(form.getByRole('textbox'), '쓰던 말')
    await userEvent.click(form.getByRole('button', { name: what === '답글' ? '답글 올리기' : '댓글 쓰기' }))

    expect(await form.findByRole('alert')).toHaveTextContent(LOGIN_AGAIN)
    expect(form.getByRole('textbox')).toHaveDisplayValue(/쓰던 말$/)
  })

  it('비로그인으로 회원 글 수정 화면을 열면 로그인 화면으로 가고, 로그인하면 돌아와 고친다', async () => {
    let loggedIn = false
    renderApp('/boards/1/edit', {
      'GET /api/v1/auth/me': () => ok(loggedIn ? member : guest),
      'GET /api/v1/boards/1': () => ok(board(1, { mine: loggedIn })),
      'POST /api/v1/auth/login': () => {
        loggedIn = true
        return ok(member)
      },
    })

    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('이메일'), 'user1@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'pw')
    await userEvent.click(screen.getByRole('button', { name: '로그인' }))

    expect(await screen.findByRole('heading', { name: '글 수정' })).toBeInTheDocument()
    expect(screen.getByLabelText('제목')).toHaveValue('글 1')
    expect(screen.queryByLabelText('글 비밀번호')).not.toBeInTheDocument()
  })

  it('비회원 글은 비밀번호가 맞아야 수정 화면으로 가고, 저장할 때 그 비밀번호를 보낸다. 주소와 기록과 저장소에는 남기지 않는다', async () => {
    const stored = vi.spyOn(Storage.prototype, 'setItem')
    const places: string[] = []
    function Watch() {
      places.push(JSON.stringify(useLocation()))
      return null
    }
    let saved = guestBoard(1)
    const fetchMock = renderApp(
      '/boards/1',
      {
        ...asGuest,
        'GET /api/v1/boards/1': () => ok(saved),
        'GET /api/v1/boards/1/comments?page=0': ok(page([])),
        [CHECK]: onlyRight,
        'PUT /api/v1/boards/1': (init) => {
          const { boardTitle, content } = JSON.parse(init!.body as string)
          saved = { ...saved, boardTitle, content }
          return ok(saved)
        },
      },
      <Watch />,
    )

    await userEvent.click(await screen.findByRole('button', { name: '수정' }))
    const dialog = await answer('글 수정', '수정하기', 'wrong')
    expect(within(dialog).getByLabelText('비밀번호')).toHaveAttribute('autocomplete', 'new-password')
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('비밀번호가 올바르지 않습니다.')
    await userEvent.clear(within(dialog).getByLabelText('비밀번호'))
    await answer('글 수정', '수정하기', 'right')

    const title = await screen.findByLabelText('제목')
    expect(screen.queryByLabelText(/비밀번호/)).not.toBeInTheDocument()
    expect(screen.getByText('비회원 글에는 링크와 사진을 넣을 수 없습니다.')).toBeInTheDocument()
    await userEvent.clear(title)
    await userEvent.type(title, '고친 제목')
    await userEvent.click(screen.getByRole('button', { name: '저장' }))

    expect(await screen.findByRole('heading', { name: '고친 제목' })).toBeInTheDocument()
    expect(bodyOf(fetchMock, 'PUT /api/v1/boards/1')).toEqual({ category: 'FREE', model: null, boardTitle: '고친 제목', content: '본문 1\n둘째 줄', guestPassword: 'right' })
    expect(calls(fetchMock, 'GET /api/v1/members/me')).toHaveLength(0)
    expect(places.join()).toContain('/boards/1/edit')
    expect(places.join() + JSON.stringify(stored.mock.calls)).not.toContain('right')
    stored.mockRestore()
  })

  it('비회원 글의 수정 화면을 새로고침하거나 떠났다 돌아오면 수정 칸 대신 비밀번호부터 묻는다', async () => {
    function Back() {
      const navigate = useNavigate()
      return (
        <>
          <button onClick={() => navigate('/about')}>떠나기</button>
          <button onClick={() => navigate(-1)}>뒤로</button>
        </>
      )
    }
    renderApp(
      '/boards/1/edit',
      { ...asGuest, 'GET /api/v1/boards/1': ok(guestBoard(1)), 'GET /api/v1/boards/1/comments?page=0': ok(page([])), [CHECK]: onlyRight },
      <Back />,
    )

    const password = await screen.findByLabelText('비밀번호')
    expect(password).toHaveFocus()
    expect(screen.queryByLabelText('제목')).not.toBeInTheDocument()
    await userEvent.type(password, 'right{Enter}')
    expect(await screen.findByLabelText('제목')).toHaveValue('글 1')

    await userEvent.click(screen.getByRole('button', { name: '떠나기' }))
    await waitFor(() => expect(screen.queryByLabelText('제목')).not.toBeInTheDocument())
    await userEvent.click(screen.getByRole('button', { name: '뒤로' }))
    expect(await screen.findByLabelText('비밀번호')).toHaveValue('')
    expect(screen.queryByLabelText('제목')).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: '취소' }))
    expect(await screen.findByRole('heading', { name: '글 1' })).toBeInTheDocument()
  })

  it('고칠 때도 확인하도록 켰으면 내 글도 계정 비밀번호가 맞아야 수정 화면으로 가고, 새로고침하면 다시 묻는다 (#364)', async () => {
    const mine = board(1, { mine: true, content: '본문 1' })
    const routes: Routes = {
      ...asMember,
      'GET /api/v1/members/me': ok({ ...profile, confirmWrites: true }),
      'GET /api/v1/boards/1': ok(mine),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      [CHECK]: onlyRight,
      'PUT /api/v1/boards/1': ok(mine),
    }
    const fetchMock = renderApp('/boards/1', routes)
    await userEvent.click(await screen.findByRole('button', { name: '수정' }))
    const dialog = await answer('글 수정', '수정하기', 'wrong')
    expect(within(dialog).getByLabelText('비밀번호')).toHaveAttribute('autocomplete', 'current-password')
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('비밀번호가 올바르지 않습니다.')
    await userEvent.clear(within(dialog).getByLabelText('비밀번호'))
    await answer('글 수정', '수정하기', 'right')
    await screen.findByLabelText('제목')
    await userEvent.click(screen.getByRole('button', { name: '저장' }))
    expect(await screen.findByRole('button', { name: '수정' })).toBeInTheDocument()
    expect(bodyOf(fetchMock, 'PUT /api/v1/boards/1')).toMatchObject({ accountPassword: 'right' })
    expect(bodyOf(fetchMock, 'PUT /api/v1/boards/1')).not.toHaveProperty('guestPassword')

    cleanup()
    renderApp('/boards/1/edit', routes)
    expect(await screen.findByText('로그인할 때 쓰는 비밀번호를 넣으면 고칠 수 있습니다.')).toBeInTheDocument()
    expect(screen.queryByLabelText('제목')).not.toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('비밀번호'), 'right{Enter}')
    expect(await screen.findByLabelText('제목')).toBeInTheDocument()
  })

  it('고치는 동안 다른 탭에서 켜도 쓰던 글은 그대로이고, 저장하지 못한 까닭을 보여 준다 (#364)', async () => {
    let on = false
    renderApp('/boards/1/edit', {
      ...asMember,
      'GET /api/v1/members/me': () => ok({ ...profile, confirmWrites: on }),
      'GET /api/v1/boards/1': ok(board(1, { mine: true })),
      'PUT /api/v1/boards/1': fail(400, 'ERR-017', '고칠 때도 비밀번호를 확인하도록 켜 두었습니다.'),
    })
    const title = await screen.findByLabelText('제목')
    await userEvent.type(title, ' 더')
    on = true
    fireEvent(window, new Event('visibilitychange')) // 다른 탭에서 돌아오면 내 정보를 다시 받는다
    await userEvent.click(screen.getByRole('button', { name: '저장' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('고칠 때도 비밀번호를 확인하도록 켜 두었습니다.')
    expect(screen.getByLabelText('제목')).toHaveValue('글 1 더')
  })

  it('다른 글에서 확인한 비밀번호는 쓰지 않는다', async () => {
    holdPassword(2, 'right')
    renderApp('/boards/1/edit', { ...asGuest, 'GET /api/v1/boards/1': ok(guestBoard(1)) })
    expect(await screen.findByLabelText('비밀번호')).toBeInTheDocument()
    expect(heldPassword(2)).toBeNull()
  })

  it('비밀번호가 없는 소셜 회원도 비회원 글은 글 비밀번호를 넣어 지운다 (회원 정보로 판단하지 않는다)', async () => {
    const fetchMock = renderApp('/boards/1', {
      ...asMember,
      'GET /api/v1/members/me': ok({ ...profile, linkedProviders: ['google'], hasPassword: false }),
      'GET /api/v1/boards/1': ok(guestBoard(1)),
      'GET /api/v1/boards/1/comments?page=0': ok(page([])),
      [CHECK]: ok(null),
      'DELETE /api/v1/boards/1': ok(null),
      'GET /api/v1/boards?page=0': ok(page([])),
    })

    await userEvent.click(await screen.findByRole('button', { name: '삭제' }))
    expect(await screen.findByRole('dialog', { name: '글 삭제' })).toHaveTextContent('쓸 때 정한 비밀번호를 넣어 주세요.')
    await answer('글 삭제', '다음', 'pw1234')
    await answer('정말 지울까요?', '지우기')

    expect(await screen.findByText('아직 글이 없어요')).toBeInTheDocument()
    expect(bodyOf(fetchMock, 'DELETE /api/v1/boards/1')).toEqual({ password: 'pw1234' })
    expect(calls(fetchMock, 'GET /api/v1/members/me')).toHaveLength(0)
  })

  it('비로그인은 비회원으로 댓글을 쓰고, 비회원 댓글을 댓글 비밀번호로 지운다', async () => {
    let comments = [comment(1, { nickname: '손님', guest: true })]
    const fetchMock = renderApp('/boards/1', {
      ...asGuest,
      'GET /api/v1/boards/1': ok(board(1, { commentCount: 1 })),
      'GET /api/v1/boards/1/comments?page=0': () => ok(page(comments)),
      'POST /api/v1/boards/1/comments': () => {
        comments = [...comments, comment(2, { content: '새 댓글', nickname: '나그네', guest: true })]
        return { status: 201, body: { success: true, data: { commentId: 2, page: 0 } } }
      },
      [CHECK_COMMENT]: ok(null),
      'DELETE /api/v1/comments/1': () => {
        comments = comments.filter((c) => c.commentId !== 1)
        return ok(null)
      },
    })

    await screen.findByText('댓글 내용 1')
    const fields = screen.getByRole('group', { name: '비회원으로 쓰기' })
    expect(fields).toHaveTextContent('고치거나 지울 때 쓰고, 잊으면 고치거나 지울 수 없습니다.')
    await userEvent.type(within(fields).getByLabelText('닉네임'), '나그네')
    await userEvent.type(within(fields).getByLabelText('댓글 비밀번호'), 'pw5678')
    await userEvent.type(screen.getByRole('textbox', { name: '댓글' }), '새 댓글')
    await userEvent.click(screen.getByRole('button', { name: '댓글 쓰기' }))

    expect(await screen.findByText('새 댓글')).toBeInTheDocument()
    expect(bodyOf(fetchMock, 'POST /api/v1/boards/1/comments')).toEqual({ content: '새 댓글', guestNickname: '나그네', guestPassword: 'pw5678' })

    const item = screen.getByText('댓글 내용 1').closest('li')!
    expect(item).toHaveTextContent('손님비회원')
    await userEvent.click(within(item).getByRole('button', { name: '삭제' }))
    await answer('댓글 삭제', '다음', 'pw0000')
    await answer('정말 지울까요?', '지우기')

    await vi.waitFor(() => expect(screen.queryByText('댓글 내용 1')).not.toBeInTheDocument())
    expect(bodyOf(fetchMock, 'DELETE /api/v1/comments/1')).toEqual({ password: 'pw0000' })
    expect(calls(fetchMock, 'GET /api/v1/members/me')).toHaveLength(0)
  })

  it('관리자는 비회원 글·댓글에 비밀번호 삭제 대신 관리자 삭제와 작성 IP 보기를 본다. IP는 눌렀을 때만 요청한다', async () => {
    const fetchMock = renderApp('/boards/1', {
      ...asAdmin,
      'GET /api/v1/boards/1': ok(guestBoard(1, { commentCount: 2 })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([comment(5, { nickname: '나그네', guest: true }), comment(6)])),
      'GET /api/v1/admin/boards/1/ip': ok({ ip: '203.0.113.7' }),
      'GET /api/v1/admin/comments/5/ip': ok({ ip: null }),
    })

    await screen.findByText('댓글 내용 6')
    expect(screen.queryByRole('link', { name: '수정' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '삭제' })).not.toBeInTheDocument()
    expect(screen.getAllByRole('button', { name: '관리자 삭제' })).toHaveLength(3)
    const ipButtons = screen.getAllByRole('button', { name: '작성 IP 보기' })
    expect(ipButtons).toHaveLength(2) // 글과 비회원 댓글. 회원 댓글에는 없다
    expect(calls(fetchMock, 'GET /api/v1/admin/boards/1/ip')).toHaveLength(0)

    await userEvent.click(ipButtons[0])
    expect(await screen.findByText('작성 IP 203.0.113.7')).toBeInTheDocument()
    expect(calls(fetchMock, 'GET /api/v1/admin/comments/5/ip')).toHaveLength(0)
    await userEvent.click(screen.getByRole('button', { name: '작성 IP 보기' }))
    expect(await screen.findByText('작성 IP는 3개월이 지나 지웠습니다.')).toBeInTheDocument()
  })
})

describe('신고 (#265)', () => {
  const REPORT = 'POST /api/v1/boards/1/reports'
  const REPORT_COMMENT = 'POST /api/v1/comments/11/reports'
  const replied = comment(1, { replies: [comment(11, { nickname: '답글러' })] })
  const open = (extra: Routes = {}, who: Routes = asGuest) =>
    renderApp('/boards/1', {
      ...who,
      'GET /api/v1/boards/1': ok(board(1, { commentCount: 2 })),
      'GET /api/v1/boards/1/comments?page=0': ok(page([replied])),
      ...extra,
    })
  const accepted = { status: 201, body: { success: true, data: null } }
  const openDialog = async () => {
    await userEvent.click(await screen.findByRole('button', { name: '신고' }))
    return within(screen.getByRole('dialog', { name: '글 신고' }))
  }

  it('이유를 고르지 않고 누르면 알려 주고 커서를 첫 이유에 둔다', async () => {
    const fetchMock = open()
    const dialog = await openDialog()
    expect(dialog.getAllByRole('radio').map((r) => r.closest('label')!.textContent)).toEqual([
      '광고·도배', '욕설·비방', '개인정보 노출', '저작권 침해', '불법 정보', '기타',
    ])

    await userEvent.click(dialog.getByRole('button', { name: '신고하기' }))
    expect(dialog.getByRole('alert')).toHaveTextContent('신고 이유를 골라 주세요.')
    expect(dialog.getByRole('radio', { name: '광고·도배' })).toHaveFocus()
    expect(dialog.getByRole('radiogroup', { name: '신고 이유' })).toHaveAccessibleDescription('신고 이유를 골라 주세요.')
    expect(calls(fetchMock, REPORT)).toHaveLength(0)

    await userEvent.click(dialog.getByRole('radio', { name: '기타' }))
    expect(dialog.queryByRole('alert')).not.toBeInTheDocument()
  })

  it('비회원이 신고하면 접수됐다고 알리고, 확인을 누르면 닫힌다', async () => {
    const fetchMock = open({ [REPORT]: accepted })
    const dialog = await openDialog()
    await userEvent.click(dialog.getByRole('radio', { name: '개인정보 노출' }))
    await userEvent.type(dialog.getByLabelText('자세한 내용 (선택)'), ' 전화번호가 있습니다 ')
    const email = dialog.getByLabelText('결과를 받을 이메일 (선택)')
    expect(email).toHaveAccessibleDescription('결과를 알려 드리는 데만 쓰고, 보낸 뒤 지웁니다.')
    await userEvent.type(email, 'a@example.com{Enter}')

    expect(await dialog.findByText('신고를 접수했습니다. 관리자가 확인한 뒤 처리합니다.')).toBeInTheDocument()
    expect(bodyOf(fetchMock, REPORT)).toEqual({ reason: 'PRIVACY', detail: '전화번호가 있습니다', email: 'a@example.com' })
    expect(dialog.queryByRole('radio')).not.toBeInTheDocument()
    expect(dialog.getByRole('button', { name: '확인' })).toHaveFocus()
    await userEvent.keyboard('{Enter}')
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
  })

  it('이메일 모양이 틀리면 보내지 않고, 비워 두면 null로 보낸다', async () => {
    const fetchMock = open({ [REPORT]: accepted })
    const dialog = await openDialog()
    await userEvent.click(dialog.getByRole('radio', { name: '기타' }))
    const email = dialog.getByLabelText('결과를 받을 이메일 (선택)')
    await userEvent.type(email, '주소아님')
    await userEvent.click(dialog.getByRole('button', { name: '신고하기' }))
    expect(dialog.getByRole('alert')).toHaveTextContent('이메일 주소를 확인해 주세요.')
    expect(email).toHaveFocus()
    expect(calls(fetchMock, REPORT)).toHaveLength(0)

    await userEvent.clear(email)
    await userEvent.click(dialog.getByRole('button', { name: '신고하기' }))
    await dialog.findByRole('button', { name: '확인' })
    expect(bodyOf(fetchMock, REPORT)).toEqual({ reason: 'OTHER', detail: null, email: null })
  })

  it.each([
    ['이미 신고했으면', fail(409, 'ERR-042', '이미 신고했습니다.'), '이미 신고했습니다.'],
    ['횟수를 넘겼으면', fail(429, 'ERR-024', '잠시 후 다시 시도해 주세요.'), '잠시 후 다시 시도해 주세요.'],
  ])('%s 이유를 보여 주고 쓰던 내용을 남긴다', async (_, reply, message) => {
    open({ [REPORT]: reply })
    const dialog = await openDialog()
    await userEvent.click(dialog.getByRole('radio', { name: '욕설·비방' }))
    await userEvent.type(dialog.getByLabelText('자세한 내용 (선택)'), '두 번째 줄')
    await userEvent.click(dialog.getByRole('button', { name: '신고하기' }))

    expect(await dialog.findByRole('alert')).toHaveTextContent(message)
    expect(dialog.getByRole('radio', { name: '욕설·비방' })).toBeChecked()
    expect(dialog.getByLabelText('자세한 내용 (선택)')).toHaveValue('두 번째 줄')
    expect(dialog.getByRole('button', { name: '신고하기' })).toHaveFocus()
  })

  it('보내는 동안에는 다시 보낼 수 없고 닫히지 않는다', async () => {
    const fetchMock = open({ [REPORT]: accepted })
    const dialog = await openDialog()
    const reply = fetchMock.getMockImplementation()!
    let release = () => {}
    const held = new Promise<void>((resolve) => (release = resolve))
    fetchMock.mockImplementation(async (url, init) => {
      if (url.endsWith('/reports')) await held
      return reply(url, init)
    })
    await userEvent.click(dialog.getByRole('radio', { name: '기타' }))
    await userEvent.dblClick(dialog.getByRole('button', { name: '신고하기' }))
    expect(dialog.getByRole('button', { name: '신고하기' })).toBeDisabled()
    expect(dialog.getByRole('button', { name: '취소' })).toBeDisabled()
    await userEvent.type(dialog.getByLabelText('결과를 받을 이메일 (선택)'), '{Enter}')
    release()
    await dialog.findByRole('button', { name: '확인' })
    expect(calls(fetchMock, REPORT)).toHaveLength(1)
  })

  it('답글도 신고한다. 그사이 지워졌으면 창을 닫고 알린다', async () => {
    const fetchMock = open({ [REPORT_COMMENT]: fail(404, 'ERR-020', '댓글을 찾을 수 없습니다.') })
    await userEvent.click(await screen.findByRole('button', { name: '답글러 답글 신고' }))
    const dialog = within(screen.getByRole('dialog', { name: '답글 신고' }))
    await userEvent.click(dialog.getByRole('radio', { name: '광고·도배' }))
    await userEvent.click(dialog.getByRole('button', { name: '신고하기' }))

    expect(await screen.findByText('이미 지워진 답글입니다.')).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(calls(fetchMock, REPORT_COMMENT)).toHaveLength(1)
  })

  it('내 글과 내 댓글, 지운 댓글, 관리자에게는 신고 버튼이 없다', async () => {
    const mine = [comment(1, { mine: true }), comment(2, { deleted: true, content: '', nickname: '', replies: [comment(21, { mine: true })] })]
    open({ 'GET /api/v1/boards/1': ok(board(1, { mine: true })), 'GET /api/v1/boards/1/comments?page=0': ok(page(mine)) }, asMember)
    await screen.findByText('삭제된 댓글입니다')
    expect(screen.queryByRole('button', { name: /신고$/ })).not.toBeInTheDocument()
    cleanup()

    open({}, asAdmin)
    await waitFor(() => expect(screen.getAllByRole('button', { name: '관리자 삭제' })).toHaveLength(3))
    expect(screen.queryByRole('button', { name: /신고$/ })).not.toBeInTheDocument()
  })
})
