import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => vi.unstubAllGlobals())

const URL = '/api/v1/members/me/inquiries'
const inquiry = (inquiryId: number, extra: object = {}) => ({
  inquiryId, category: 1, title: `문의 ${inquiryId}`, content: `내용 ${inquiryId}`, createdAt: '2026-12-20T10:05:00', answer: null as object | null, newAnswer: false, ...extra,
})
const answer = (content: string, updatedAt: string | null = null) => ({ content, answeredAt: '2026-12-21T09:12:00', updatedAt })
const page = (content: unknown[], number = 0, totalPages = 1, totalElements = content.length) => ({
  content, number, size: 10, totalPages, totalElements, first: number === 0, last: number >= totalPages - 1,
})
const summary = (...categories: [number, number][]) =>
  ok({ newAnswers: categories.reduce((sum, [, n]) => sum + n, 0), categories: categories.map(([category, newAnswers]) => ({ category, newAnswers })) })
const routes = (extra: Routes): Routes => ({ 'GET /api/v1/auth/me': ok({ memberId: 'user1@test.com', role: 'MEMBER', nickname: '홍길동' }), ...extra })
const calls = (fetchMock: ReturnType<typeof renderApp>, key: string) => fetchMock.mock.calls.filter(([url, init]) => `${init?.method ?? 'GET'} ${url}` === key)
const row = (name: RegExp) => screen.findByRole('button', { name })

describe('내 문의 (#342)', () => {
  it('답변 상태가 보이고, 누르면 내용과 답변이 펼쳐진다. 새 답변은 열면 표시가 모두 사라진다', async () => {
    let read = false
    const answered = () => inquiry(2, { answer: answer('메일을 켜 주세요', '2026-12-22T10:40:00.123456'), newAnswer: !read })
    const fetchMock = renderApp('/profile/inquiries', routes({
      [`GET ${URL}?page=0`]: () => ok(page([inquiry(3), answered(), inquiry(1, { answer: answer('네') })])),
      [`GET ${URL}/summary`]: () => summary([1, read ? 0 : 1]),
      [`POST ${URL}/2/read`]: () => ((read = true), ok(answered())),
    }))

    expect(await screen.findByRole('heading', { name: '보낸 문의 3개' })).toBeInTheDocument()
    expect(await row(/^문의 3 알림 2026.12.20 10:05 답변 대기/)).toHaveAttribute('aria-expanded', 'false')
    expect(await row(/^문의 1 .*답변 완료/)).toBeInTheDocument()
    expect(screen.queryByRole('navigation', { name: '분류' })).not.toBeInTheDocument() // 분류가 하나면 고를 것이 없다
    const menu = within(screen.getByRole('navigation', { name: '내 정보 메뉴' }))
    expect(menu.getByRole('link', { name: /^내 문의/ })).toHaveTextContent('새 답변')
    expect(screen.getByText('메일을 켜 주세요')).not.toBeVisible()

    await userEvent.click(await row(/^문의 2 .*새 답변/))
    expect(screen.getByText('내용 2')).toBeVisible()
    expect(screen.getByText('메일을 켜 주세요')).toBeVisible()
    expect(screen.getByText('2026.12.21 09:12, 2026.12.22 10:40에 수정됨')).toBeInTheDocument()
    expect(await row(/^문의 2 .*답변 완료/)).toHaveAttribute('aria-expanded', 'true')
    await waitFor(() => expect(screen.queryByText('새 답변')).not.toBeInTheDocument())
    expect(calls(fetchMock, `POST ${URL}/2/read`)).toHaveLength(1)

    await userEvent.click(await row(/^문의 3/)) // 새 답변이 없으면 알리지 않는다
    expect(fetchMock.mock.calls.filter(([url]) => url.endsWith('/read'))).toHaveLength(1)
  })

  it('보낸 적 있는 분류로 고르고, 새 답변이 있는 분류에 표시가 있다. 쪽을 넘겨도 분류가 남는다', async () => {
    renderApp('/profile/inquiries', routes({
      [`GET ${URL}?page=0`]: ok(page([inquiry(20, { category: 4 })], 0, 2, 13)),
      [`GET ${URL}?page=0&category=2`]: ok(page([inquiry(12, { category: 2 })], 0, 2, 11)),
      [`GET ${URL}?page=1&category=2`]: ok(page([inquiry(1, { category: 2 })], 1, 2, 11)),
      [`GET ${URL}/summary`]: summary([2, 1], [4, 0]),
    }))
    const chips = within(await screen.findByRole('navigation', { name: '분류' }))
    expect(chips.getAllByRole('link').map((chip) => chip.textContent!.trim())).toEqual(['전체', '상품과 가격 새 답변', '커뮤니티'])
    expect(chips.getByRole('link', { name: '전체' })).toHaveAttribute('aria-current', 'page')

    await userEvent.click(chips.getByRole('link', { name: /상품과 가격/ }))
    expect(await screen.findByRole('heading', { name: '보낸 문의 11개' })).toBeInTheDocument()
    vi.stubGlobal('scrollTo', vi.fn())
    await userEvent.click(screen.getByRole('button', { name: '2' }))
    expect(await row(/^문의 1 상품과 가격/)).toBeInTheDocument()
    expect(chips.getByRole('link', { name: /상품과 가격/ })).toHaveAttribute('aria-current', 'page')
  })

  it.each(['?category=3', '?category=9', '?category=abc'])('문의가 없는 분류의 주소(%s)는 전체를 보여 준다', async (search) => {
    renderApp(`/profile/inquiries${search}`, routes({
      [`GET ${URL}?page=0`]: ok(page([inquiry(1)])),
      [`GET ${URL}?page=0&category=3`]: ok(page([])),
      [`GET ${URL}/summary`]: summary([1, 0], [2, 0]),
    }))
    expect(await row(/^문의 1/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '전체' })).toHaveAttribute('aria-current', 'page')
    expect(screen.queryByText('아직 보낸 문의가 없습니다.')).not.toBeInTheDocument()
  })

  it('보낸 문의가 없으면 문의하기로 안내한다', async () => {
    renderApp('/profile/inquiries', routes({ [`GET ${URL}?page=0`]: ok(page([])), [`GET ${URL}/summary`]: summary() }))
    expect(await screen.findByText('아직 보낸 문의가 없습니다.')).toBeInTheDocument()
    expect(screen.getAllByRole('link', { name: '문의하기' })).toHaveLength(1)
  })

  const waiting = (extra: Routes) => {
    let mine = inquiry(1)
    let gone = false
    return {
      fetchMock: renderApp('/profile/inquiries', routes({
        [`GET ${URL}?page=0`]: () => ok(page(gone ? [] : [mine])),
        [`GET ${URL}/summary`]: () => (gone ? summary() : summary([1, mine.newAnswer ? 1 : 0])),
        [`PUT ${URL}/1`]: (init) => ((mine = { ...mine, ...JSON.parse(init!.body as string) }), ok(mine)),
        [`DELETE ${URL}/1`]: () => ((gone = true), ok(null)),
        ...extra,
      })),
      answered: () => (mine = inquiry(1, { answer: answer('방금 온 답변') })),
      cancelled: () => (gone = true),
    }
  }
  const openRow = async () => userEvent.click(await row(/^문의 1/))

  it('답변이 오기 전에는 고치고, 접었다 펴도 고치던 글이 남는다', async () => {
    const { fetchMock } = waiting({})
    await openRow()
    await userEvent.click(screen.getByRole('button', { name: '고치기' }))
    const form = within(screen.getByRole('form', { name: '문의 고치기' }))
    expect(form.getByLabelText('제목')).toHaveFocus()
    await userEvent.clear(form.getByLabelText('내용'))
    await userEvent.type(form.getByLabelText('내용'), '고친 내용')
    await openRow()
    await openRow()
    expect(form.getByLabelText('내용')).toHaveValue('고친 내용')
    await userEvent.click(form.getByRole('button', { name: '저장' }))

    expect(await screen.findByText('문의를 고쳤습니다.')).toBeInTheDocument()
    expect(screen.getByText('고친 내용')).toBeVisible()
    expect(screen.getByRole('button', { name: '고치기' })).toHaveFocus()
    expect(JSON.parse(calls(fetchMock, `PUT ${URL}/1`)[0][1]!.body as string)).toEqual({ title: '문의 1', content: '고친 내용' })
  })

  it('취소는 한 번 묻고, 취소하면 목록에서 사라진다', async () => {
    const { fetchMock } = waiting({})
    await openRow()
    await userEvent.click(screen.getByRole('button', { name: '문의 취소' }))
    const dialog = within(screen.getByRole('dialog', { name: '문의를 취소할까요?' }))
    await userEvent.click(dialog.getByRole('button', { name: '그대로 두기' }))
    expect(calls(fetchMock, `DELETE ${URL}/1`)).toHaveLength(0)

    await userEvent.click(screen.getByRole('button', { name: '문의 취소' }))
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '문의 취소' }))
    expect(await screen.findByText('문의를 취소했습니다.')).toBeInTheDocument()
    expect(await screen.findByText('아직 보낸 문의가 없습니다.')).toBeInTheDocument()
  })

  it('그사이 답변이 왔으면 고치거나 취소할 수 없다고 알리고 답변을 보여 준다', async () => {
    const late = fail(409, 'ERR-029', '이미 답변한 문의입니다.')
    const mine = waiting({ [`PUT ${URL}/1`]: () => (mine.answered(), late) })
    await openRow()
    await userEvent.click(screen.getByRole('button', { name: '고치기' }))
    await userEvent.click(screen.getByRole('button', { name: '저장' }))
    expect(await screen.findByText('그사이 답변이 와서 고칠 수 없습니다.')).toBeInTheDocument()
    expect(screen.getByText('방금 온 답변')).toBeVisible()
    expect(screen.queryByRole('form', { name: '문의 고치기' })).not.toBeInTheDocument()
  })

  it('다른 창에 다녀온 사이 답변이 왔으면 줄에도 새 답변이 뜨고, 열면 답변이 보인다', async () => {
    let answered = false
    renderApp('/profile/inquiries', routes({
      [`GET ${URL}?page=0`]: () => ok(page([answered ? inquiry(1, { answer: answer('방금 온 답변'), newAnswer: true }) : inquiry(1)])),
      [`GET ${URL}/summary`]: () => summary([1, answered ? 1 : 0]),
      [`POST ${URL}/1/read`]: ok(inquiry(1, { answer: answer('방금 온 답변') })),
    }))
    await row(/^문의 1 .*답변 대기/)
    answered = true
    window.dispatchEvent(new Event('visibilitychange'))
    await userEvent.click(await row(/^문의 1 .*새 답변/))
    expect(screen.getByText('방금 온 답변')).toBeVisible()
    expect(screen.queryByRole('button', { name: '고치기' })).not.toBeInTheDocument()
  })

  it('고치는 동안 다른 창에 다녀와도 답변이 오지 않았으면 쓰던 글이 남는다', async () => {
    const { fetchMock } = waiting({})
    await openRow()
    await userEvent.click(screen.getByRole('button', { name: '고치기' }))
    await userEvent.type(screen.getByLabelText('내용'), ' 더 쓴 글')
    const before = calls(fetchMock, `GET ${URL}?page=0`).length
    window.dispatchEvent(new Event('visibilitychange'))
    await waitFor(() => expect(calls(fetchMock, `GET ${URL}?page=0`)).toHaveLength(before + 1))
    expect(screen.getByLabelText('내용')).toHaveValue('내용 1 더 쓴 글')
  })

  it('다른 창에서 이미 취소했으면 알리고 목록을 다시 받는다', async () => {
    const mine = waiting({ [`DELETE ${URL}/1`]: () => (mine.cancelled(), fail(404, 'ERR-014', '취소했거나 없는 문의입니다.')) })
    await openRow()
    await userEvent.click(screen.getByRole('button', { name: '문의 취소' }))
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '문의 취소' }))
    expect(await screen.findByText('이미 취소한 문의입니다.')).toBeInTheDocument()
    expect(await screen.findByText('아직 보낸 문의가 없습니다.')).toBeInTheDocument()
  })

  it('로그인하지 않았으면 로그인한 뒤 내 문의로 돌아온다 (메일의 링크)', async () => {
    let loggedIn = false
    const me = { memberId: 'user1@test.com', role: 'MEMBER', nickname: '홍길동' }
    renderApp('/profile/inquiries', {
      'GET /api/v1/auth/me': () => ok(loggedIn ? me : { memberId: null, role: 'GUEST' }),
      'POST /api/v1/auth/login': () => ((loggedIn = true), ok(me)),
      [`GET ${URL}?page=0`]: ok(page([inquiry(1)])),
      [`GET ${URL}/summary`]: summary([1, 0]),
    })
    await userEvent.type(await screen.findByLabelText('이메일'), 'user1@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'pass1234')
    await userEvent.click(screen.getByRole('button', { name: '로그인' }))
    expect(await screen.findByRole('heading', { name: '보낸 문의 1개' })).toBeInTheDocument()
  })
})
