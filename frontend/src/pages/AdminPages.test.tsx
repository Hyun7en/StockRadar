import { act, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { answerDrafts } from '../answerDrafts'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => {
  vi.unstubAllGlobals()
  answerDrafts.clear()
})

const asAdmin: Routes = { 'GET /api/v1/auth/me': ok({ memberId: 'admin@test.com', nickname: '지기', role: 'ADMIN' }) }
const asMember: Routes = { 'GET /api/v1/auth/me': ok({ memberId: 'user1@test.com', role: 'MEMBER' }) }
const calls = (fetchMock: ReturnType<typeof renderApp>, key: string) =>
  fetchMock.mock.calls.filter(([url, init]) => `${init?.method ?? 'GET'} ${url}` === key)
const bodies = (fetchMock: ReturnType<typeof renderApp>, key: string) => calls(fetchMock, key).map(([, init]) => JSON.parse(init!.body as string))

const counts = (waiting: number, mailFailed = 0) => ok({ waiting, mailFailed })

/** 조건에 맞는 요청의 답을 풀어 줄 때까지 붙잡는다 */
function hold(fetchMock: ReturnType<typeof renderApp>, part: string) {
  const reply = fetchMock.getMockImplementation()!
  let release = () => {}
  const held = new Promise<void>((resolve) => (release = resolve))
  fetchMock.mockImplementation(async (url, init) => {
    if (url.includes(part)) await held
    return reply(url, init)
  })
  return () => release()
}

describe('관리자 메뉴와 권한 (#267)', () => {
  it.each(['/admin/inquiries', '/admin/reports'])('회원은 %s를 볼 수 없고 API도 부르지 않는다', async (path) => {
    const fetchMock = renderApp(path, asMember)
    expect(await screen.findByRole('alert')).toHaveTextContent('여기는 관리자만 들어올 수 있어요')
    expect(fetchMock.mock.calls.filter(([url]) => url.includes('/admin/'))).toHaveLength(0)
    expect(screen.queryByRole('link', { name: /^관리자/ })).not.toBeInTheDocument()
  })

  it('비로그인이면 로그인 화면으로 간다', async () => {
    renderApp('/admin/reports', { 'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }) })
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
  })

  it('어느 탭에서나 헤더의 관리자가 지금 화면이고, 고른 뒤에도 탭이 표시된다', async () => {
    renderApp('/admin/inquiries/5', {
      ...asAdmin,
      'GET /api/v1/admin/inquiries': ok([]),
      'GET /api/v1/admin/inquiries/counts': counts(0),
      'GET /api/v1/admin/inquiries/5': fail(404, 'ERR-021', '문의를 찾을 수 없습니다.'),
      'GET /api/v1/admin/reports?page=0': ok(page([])),
    })
    const tabs = within(await screen.findByRole('navigation', { name: '관리자 메뉴' }))
    expect(tabs.getByRole('link', { name: '문의' })).toHaveAttribute('aria-current', 'page')
    expect(await screen.findByRole('alert')).toHaveTextContent('문의를 찾을 수 없습니다.')

    await userEvent.click(tabs.getByRole('link', { name: '신고' }))
    expect(await screen.findByText('확인할 신고가 없습니다.')).toBeInTheDocument()
    expect(tabs.getByRole('link', { name: '신고' })).toHaveAttribute('aria-current', 'page')
    expect(tabs.getByRole('link', { name: '문의' })).not.toHaveAttribute('aria-current')
    expect(screen.getByRole('link', { name: '관리자 화면' })).toHaveAttribute('aria-current', 'page')
    expect(screen.getByRole('button', { name: '지기' })).not.toHaveAttribute('aria-current')
  })

  it.each(['/admin/inquiries/abc', '/admin/reports/boards', '/admin/reports/other/1'])('잘못된 주소 %s', async (path) => {
    renderApp(path, { ...asAdmin, 'GET /api/v1/admin/inquiries': ok([]), 'GET /api/v1/admin/inquiries/counts': counts(0), 'GET /api/v1/admin/reports?page=0': ok(page([])) })
    expect(await screen.findByRole('heading', { name: '여기에는 아무것도 없어요' })).toBeInTheDocument()
  })
})

const page = (content: unknown[], number = 0, totalPages = 1, totalElements = content.length) => ({
  content, number, totalPages, totalElements, first: number === 0, last: number >= totalPages - 1,
})

describe('관리자 문의', () => {
  const inquiry = (inquiryId: number, extra: object = {}) => ({
    inquiryId,
    inquiryTitle: `문의 ${inquiryId}`,
    inquiryCategory: 2,
    inquiryContent: `내용 ${inquiryId}\n급해요`,
    inquiryStatus: 0,
    createdAt: '2026-12-03T09:30:00',
    updatedAt: null,
    memberEmail: `user${inquiryId}@test.com`,
    answer: null,
    ...extra,
  })
  const sent = (mailStatus: string | null, extra: object = {}) => ({ content: '내일 도착합니다', answeredAt: '2026-12-31T09:00:00', updatedAt: null, mailStatus, ...extra })
  const closed = (inquiryId: number, mailStatus: string | null) => inquiry(inquiryId, { inquiryStatus: 1, answer: sent(mailStatus) })
  const ANSWER = 'POST /api/v1/admin/inquiries/5/answer'
  /** 답변한 문의는 서버처럼 목록에서 빠지고, 다시 열면 답변이 있다. mail은 다시 열 때의 메일 상태 */
  const open = (path: string, answer: Routes[string] = ok(closed(5, 'SENDING')), mail = 'SENT') => {
    let waiting = [4, 5, 6]
    return renderApp(path, {
      ...asAdmin,
      'GET /api/v1/admin/inquiries': () => ok(waiting.map((id) => inquiry(id, { inquiryContent: null }))),
      'GET /api/v1/admin/inquiries/counts': () => counts(waiting.length, waiting.length < 3 && mail === 'FAILED' ? 1 : 0),
      ...Object.fromEntries([4, 5, 6].map((id) => [`GET /api/v1/admin/inquiries/${id}`, () => ok(waiting.includes(id) ? inquiry(id) : closed(id, mail))])),
      [ANSWER]: (init) => {
        const reply = typeof answer === 'function' ? answer(init) : answer
        if (!reply.status) waiting = [4, 6]
        return reply
      },
      'GET /api/v1/admin/reports?page=0': ok(page([])),
    })
  }
  const tab = (name: RegExp | string) => within(screen.getByRole('navigation', { name: '처리 상태' })).getByRole('link', { name })
  const row = (id: number) => screen.findByRole('link', { name: new RegExp(`^문의 ${id}`) })
  const write = async (content: string) => {
    const form = within(await screen.findByRole('form', { name: '답변' }))
    await userEvent.type(form.getByLabelText('답변 내용'), content)
    return form
  }

  it('줄 전체가 링크이고, 최근 문의부터 보인다. 키보드로도 고르고, 고른 줄은 표시된다', async () => {
    open('/admin/inquiries')
    const link = await row(5)
    expect(within(screen.getByRole('list', { name: '문의' })).getAllByRole('link').map((a) => a.getAttribute('href'))).toEqual(
      [6, 5, 4].map((id) => `/admin/inquiries/${id}`),
    )
    expect(link).toHaveTextContent('문의 5미처리제품과 가격user5@test.com2026-12-03 09:30')
    await waitFor(() => expect(tab('미처리 3')).toHaveAttribute('aria-current', 'page'))
    expect(tab('처리 완료')).not.toHaveAttribute('aria-current')
    expect(screen.queryByText(/메일 못 보냄/)).not.toBeInTheDocument()
    expect(screen.getByText('문의를 고르면 여기에 내용이 나옵니다.')).toBeInTheDocument()

    link.focus()
    await userEvent.keyboard('{Enter}')
    const detail = await screen.findByRole('region', { name: '문의 내용' })
    expect(await within(detail).findByRole('heading', { name: '문의 5' })).toBeInTheDocument()
    expect(within(detail).getByText(/급해요/)).toBeInTheDocument()
    expect(link).toHaveAttribute('aria-current', 'true')
    expect(link).toHaveFocus() // 넓은 화면에서는 줄에 그대로 있다

    await userEvent.click(within(detail).getByRole('link', { name: '목록으로' }))
    expect(screen.queryByRole('region', { name: '문의 내용' })).not.toBeInTheDocument()
    expect(link).toHaveFocus()
  })

  it('답변할 문의가 없으면 알려 준다', async () => {
    renderApp('/admin/inquiries', { ...asAdmin, 'GET /api/v1/admin/inquiries': ok([]), 'GET /api/v1/admin/inquiries/counts': counts(0) })
    expect(await screen.findByText('답변할 문의가 없습니다.')).toBeInTheDocument()
    expect(tab('미처리 0')).toBeInTheDocument()
  })

  it('다른 문의나 다른 탭에 다녀와도 쓰던 답변이 남고, 쓴 글자 수가 보인다', async () => {
    open('/admin/inquiries/5')
    const form = await write('쓰던 내용')
    expect(form.getByText('5/255자')).toBeInTheDocument()
    expect(form.getByLabelText('답변 내용')).toHaveAttribute('maxlength', '255')

    await userEvent.click(await row(6))
    expect(await screen.findByRole('heading', { name: '문의 6' })).toBeInTheDocument()
    expect(await screen.findByLabelText('답변 내용')).toHaveValue('')
    await userEvent.click(screen.getByRole('link', { name: '신고' }))
    await screen.findByText('확인할 신고가 없습니다.')
    await userEvent.click(screen.getByRole('link', { name: '문의' }))
    await userEvent.click(await row(5))

    expect(await screen.findByLabelText('답변 내용')).toHaveValue('쓰던 내용')
  })

  it('답변을 보내면 메일을 기다리지 않고 완료로 보이고, 다음 문의로 갈 수 있다 (#336)', async () => {
    const fetchMock = open('/admin/inquiries/5')
    const form = await write('내일 도착합니다')
    await userEvent.click(form.getByRole('button', { name: '답변 보내기' }))

    expect(await screen.findByText('답변을 등록했습니다.')).toBeInTheDocument()
    expect(screen.queryByRole('form', { name: '답변' })).not.toBeInTheDocument()
    expect(screen.getByRole('region', { name: '문의 내용' })).toHaveFocus()
    expect(bodies(fetchMock, ANSWER)).toEqual([{ processingContent: '내일 도착합니다', inquiryUpdatedAt: null }])
    const answer = within(screen.getByRole('region', { name: '보낸 답변' }))
    expect(answer.getByText('내일 도착합니다')).toBeInTheDocument()
    expect(answer.getByText('2026-12-31 09:00에 답변')).toBeInTheDocument()
    expect(answer.getByRole('status')).toHaveTextContent('메일을 보내는 중…')
    await waitFor(() => expect(tab('미처리 2')).toHaveAttribute('aria-current', 'page')) // 보던 탭에 그대로 있다
    expect(await row(5)).toHaveTextContent('답변 완료')
    expect(calls(fetchMock, 'GET /api/v1/admin/inquiries')).toHaveLength(2)
    expect(calls(fetchMock, 'GET /api/v1/admin/inquiries/answered?page=0')).toHaveLength(0)
    expect(answerDrafts.size).toBe(0)

    await userEvent.click(screen.getByRole('link', { name: '다음 문의 보기' }))
    expect(await screen.findByRole('heading', { name: '문의 4' })).toBeInTheDocument() // 바로 아래 줄
    expect(screen.getByRole('region', { name: '문의 내용' })).toHaveFocus()
    await userEvent.click(await row(5))
    expect(await screen.findByText('답변을 등록했습니다.')).toBeInTheDocument()
  })

  it('맨 아래 문의까지 답변했으면 위의 문의로 가고, 남은 것이 없으면 다 처리했다고 알린다', async () => {
    let waiting = [4, 6]
    renderApp('/admin/inquiries/4', {
      ...asAdmin,
      'GET /api/v1/admin/inquiries': () => ok(waiting.map((id) => inquiry(id))),
      'GET /api/v1/admin/inquiries/counts': () => counts(waiting.length),
      'GET /api/v1/admin/todo': () => ok({ inquiries: waiting.length, reports: 0 }),
      ...Object.fromEntries(
        [4, 6].flatMap((id) => [
          [`GET /api/v1/admin/inquiries/${id}`, () => ok(waiting.includes(id) ? inquiry(id) : closed(id, 'SENT'))],
          [`POST /api/v1/admin/inquiries/${id}/answer`, () => ((waiting = waiting.filter((w) => w !== id)), ok(closed(id, 'SENDING')))],
        ]),
      ),
    })
    await userEvent.click((await write('넷')).getByRole('button', { name: '답변 보내기' }))
    await userEvent.click(await screen.findByRole('link', { name: '다음 문의 보기' }))
    expect(await screen.findByRole('heading', { name: '문의 6' })).toBeInTheDocument()

    expect(screen.getByRole('link', { name: '관리자 화면, 처리할 문의나 신고 있음' })).toBeInTheDocument()
    await userEvent.click((await write('여섯')).getByRole('button', { name: '답변 보내기' }))
    expect(await screen.findByText('답변할 문의를 모두 처리했습니다.')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: '다음 문의 보기' })).not.toBeInTheDocument()
    expect(await screen.findByRole('link', { name: '관리자 화면' })).toBeInTheDocument() // 헤더의 캐릭터도 평소 얼굴로 (#389)
  })

  it('보내는 동안 "보내는 중…"이고, 다른 문의에 다녀와도 다시 보낼 수 없으며, 끝나면 완료로 바뀐다', async () => {
    const fetchMock = open('/admin/inquiries/5')
    const form = await write('내용')
    const release = hold(fetchMock, '/answer')
    await userEvent.dblClick(form.getByRole('button', { name: '답변 보내기' }))
    await userEvent.click(await row(6))
    await screen.findByRole('heading', { name: '문의 6' })
    await userEvent.click(await row(5))
    expect(await screen.findByRole('button', { name: '보내는 중…' })).toBeDisabled()

    await act(async () => release())
    expect(await screen.findByText('답변을 등록했습니다.')).toBeInTheDocument()
    expect(calls(fetchMock, ANSWER)).toHaveLength(1)
  })

  it('답변을 보내는 동안 다른 문의의 답변을 쓰고 있으면 커서를 빼앗지 않는다', async () => {
    const fetchMock = open('/admin/inquiries/5')
    const form = await write('내용')
    const release = hold(fetchMock, '/answer')
    await userEvent.click(form.getByRole('button', { name: '답변 보내기' }))
    await userEvent.click(await row(6))
    await screen.findByRole('heading', { name: '문의 6' })
    await userEvent.type(await screen.findByLabelText('답변 내용'), '여섯')

    await act(async () => release())
    await waitFor(() => expect(tab('미처리 2')).toBeInTheDocument())
    await userEvent.keyboard(' 번째')
    expect(screen.getByLabelText('답변 내용')).toHaveValue('여섯 번째')
  })

  describe('메일 결과 (#336)', () => {
    const DETAIL = 'GET /api/v1/admin/inquiries/5'
    const tick = (ms: number) => act(async () => vi.advanceTimersByTimeAsync(ms))
    afterEach(() => vi.useRealTimers())

    it('보내는 중이면 다시 읽어 결과를 보여 주고, 실패하면 탭 옆에도 알린다', async () => {
      const fetchMock = open('/admin/inquiries/5', undefined, 'FAILED')
      const form = await write('내용')
      vi.useFakeTimers({ shouldAdvanceTime: true })
      await userEvent.setup({ advanceTimers: vi.advanceTimersByTime }).click(form.getByRole('button', { name: '답변 보내기' }))
      await screen.findByText('메일을 보내는 중…')

      await tick(3100)
      expect(within(screen.getByRole('region', { name: '보낸 답변' })).getByRole('status')).toHaveTextContent('메일 못 보냄')
      expect(screen.getByRole('button', { name: '메일 다시 보내기' })).toBeInTheDocument()
      expect(await screen.findByText('메일 못 보냄 1')).toBeInTheDocument()
      const read = calls(fetchMock, DETAIL).length
      await tick(30_000)
      expect(calls(fetchMock, DETAIL)).toHaveLength(read) // 결과가 나왔으면 그만 읽는다
    })

    it('1분이 지나도 보내는 중이면 더 읽지 않는다', async () => {
      const fetchMock = open('/admin/inquiries/5', undefined, 'SENDING')
      const form = await write('내용')
      vi.useFakeTimers({ shouldAdvanceTime: true })
      await userEvent.setup({ advanceTimers: vi.advanceTimersByTime }).click(form.getByRole('button', { name: '답변 보내기' }))
      await screen.findByText('메일을 보내는 중…')
      await tick(70_000)
      const read = calls(fetchMock, DETAIL).length
      expect(read).toBeGreaterThan(10)
      expect(read).toBeLessThanOrEqual(22) // 3초마다 1분
      await tick(120_000)
      expect(calls(fetchMock, DETAIL)).toHaveLength(read)
    })
  })

  it('실패하면 이유를 보여 주고 쓰던 답변을 남긴다', async () => {
    open('/admin/inquiries/5', fail(503, 'ERR-033', '잠시 후 다시 시도해 주세요.'))
    const form = await write('내용')
    await userEvent.click(form.getByRole('button', { name: '답변 보내기' }))
    expect(await form.findByRole('alert')).toHaveTextContent('잠시 후 다시 시도해 주세요.')
    expect(form.getByLabelText('답변 내용')).toHaveValue('내용')
    expect(answerDrafts.size).toBe(1)
  })

  it('다른 창에서 먼저 답변했으면 쓴 답변은 보내지 않았다고 알리고 목록을 다시 받는다', async () => {
    let done = false
    const fetchMock = renderApp('/admin/inquiries/5', {
      ...asAdmin,
      'GET /api/v1/admin/inquiries': () => ok(done ? [inquiry(4)] : [inquiry(4), inquiry(5)]),
      'GET /api/v1/admin/inquiries/counts': () => counts(done ? 1 : 2),
      'GET /api/v1/admin/inquiries/5': () => ok(done ? closed(5, 'SENT') : inquiry(5)),
      [ANSWER]: () => ((done = true), fail(409, 'ERR-029', '이미 답변한 문의입니다.')),
    })
    const form = await write('내 답변')
    await userEvent.click(form.getByRole('button', { name: '답변 보내기' }))
    expect(await screen.findByText('이미 답변한 문의입니다. 방금 쓴 답변은 보내지 않았습니다.')).toBeInTheDocument()
    expect(within(screen.getByRole('region', { name: '보낸 답변' })).getByText('내일 도착합니다')).toBeInTheDocument()
    expect(calls(fetchMock, 'GET /api/v1/admin/inquiries')).toHaveLength(2)
    expect(answerDrafts.size).toBe(0)
  })

  it('쓰는 사이 문의가 바뀌었으면 고친 문의를 보여 주고, 쓴 답변은 남아 다시 보낼 수 있다 (#342)', async () => {
    const at = '2026-12-31T10:00:00.123456'
    let changed = false
    const fetchMock = renderApp('/admin/inquiries/5', {
      ...asAdmin,
      'GET /api/v1/admin/inquiries': ok([inquiry(5)]),
      'GET /api/v1/admin/inquiries/counts': counts(1),
      'GET /api/v1/admin/inquiries/5': () => ok(changed ? inquiry(5, { inquiryContent: '고친 내용', updatedAt: at }) : inquiry(5)),
      [ANSWER]: () => (changed ? ok(closed(5, 'SENDING')) : ((changed = true), fail(409, 'ERR-053', '답변을 쓰는 사이 문의한 사람이 문의를 고쳤습니다.'))),
    })
    const form = await write('내 답변')
    await userEvent.click(form.getByRole('button', { name: '답변 보내기' }))
    expect(await form.findByRole('alert')).toHaveTextContent('문의한 사람이 문의를 고쳤습니다.')
    expect(await screen.findByText('고친 내용')).toBeInTheDocument()
    expect(form.getByLabelText('답변 내용')).toHaveValue('내 답변')
    expect(answerDrafts.size).toBe(1)

    await userEvent.click(form.getByRole('button', { name: '답변 보내기' }))
    expect(await screen.findByText('답변을 등록했습니다.')).toBeInTheDocument()
    expect(bodies(fetchMock, ANSWER).map((body) => body.inquiryUpdatedAt)).toEqual([null, at])
  })

  it('보고 있는 사이 취소한 문의면 알려 주고 목록에서 뺀다 (#342)', async () => {
    let cancelled = false
    renderApp('/admin/inquiries/5', {
      ...asAdmin,
      'GET /api/v1/admin/inquiries': () => ok(cancelled ? [inquiry(4)] : [inquiry(4), inquiry(5)]),
      'GET /api/v1/admin/inquiries/counts': () => counts(cancelled ? 1 : 2),
      'GET /api/v1/admin/inquiries/5': () => (cancelled ? fail(404, 'ERR-014', '취소했거나 없는 문의입니다.') : ok(inquiry(5))),
      [ANSWER]: () => ((cancelled = true), fail(404, 'ERR-014', '취소했거나 없는 문의입니다.')),
    })
    const form = await write('내 답변')
    await userEvent.click(form.getByRole('button', { name: '답변 보내기' }))
    expect(await screen.findByText('취소된 문의입니다.')).toBeInTheDocument()
    expect(screen.queryByRole('form', { name: '답변' })).not.toBeInTheDocument()
    expect(await screen.findByText('미처리 1')).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: /^문의 5/ })).not.toBeInTheDocument()
    expect(answerDrafts.size).toBe(0)
  })

  it('다른 문의를 보는 사이 취소한 문의로 돌아오면 쓰던 답변을 지운다 (#342)', async () => {
    let cancelled = false
    renderApp('/admin/inquiries/5', {
      ...asAdmin,
      'GET /api/v1/admin/inquiries': ok([inquiry(4), inquiry(5)]),
      'GET /api/v1/admin/inquiries/counts': counts(2),
      'GET /api/v1/admin/inquiries/4': ok(inquiry(4)),
      'GET /api/v1/admin/inquiries/5': () => (cancelled ? fail(404, 'ERR-014', '취소했거나 없는 문의입니다.') : ok(inquiry(5))),
    })
    await write('내 답변')
    await userEvent.click(screen.getByRole('link', { name: /^문의 4/ }))
    expect(await screen.findByRole('heading', { name: '문의 4' })).toBeInTheDocument()
    expect(answerDrafts.size).toBe(1)
    cancelled = true
    await userEvent.click(screen.getByRole('link', { name: /^문의 5/ }))
    expect(await screen.findByText('취소된 문의입니다.')).toBeInTheDocument()
    expect(answerDrafts.size).toBe(0)
  })

  describe('처리 완료 (#336)', () => {
    const LIST = 'GET /api/v1/admin/inquiries/answered?page=0'
    const RESEND = 'POST /api/v1/admin/inquiries/9/answer/mail'
    const answered = (path: string, extra: Routes = {}) =>
      renderApp(path, {
        ...asAdmin,
        'GET /api/v1/admin/inquiries': ok([inquiry(4)]),
        'GET /api/v1/admin/inquiries/counts': counts(1, 1),
        [LIST]: ok(page([closed(9, 'FAILED'), closed(7, 'SENT'), closed(8, null)], 0, 2, 13)),
        'GET /api/v1/admin/inquiries/answered?page=1': ok(page([closed(3, 'SENT')], 1, 2, 13)),
        ...Object.fromEntries([[9, 'FAILED'], [7, 'SENT'], [8, null], [3, 'SENT']].map(([id, mail]) => [`GET /api/v1/admin/inquiries/${id}`, ok(closed(id as number, mail as string))])),
        ...extra,
      })
    const rows = async () => within(await screen.findByRole('list', { name: '처리한 문의' })).getAllByRole('link')

    it('탭을 누르면 서버가 준 순서로 보이고, 메일을 못 보낸 것을 표시한다. 답변과 답변한 때를 다시 본다', async () => {
      answered('/admin/inquiries')
      await userEvent.click(await screen.findByRole('link', { name: '처리 완료' }))
      expect((await rows()).map((a) => a.getAttribute('href'))).toEqual([9, 7, 8].map((id) => `/admin/inquiries/${id}?tab=done`))
      expect((await rows()).map((a) => a.textContent)).toEqual([
        expect.stringMatching(/^문의 9메일 못 보냄/), expect.stringMatching(/^문의 7답변 완료/), expect.stringMatching(/^문의 8답변 완료/),
      ])
      expect(tab('처리 완료')).toHaveAttribute('aria-current', 'page')
      expect(screen.getByText('메일 못 보냄 1')).toBeInTheDocument()

      await userEvent.click((await rows())[1])
      const answer = within(await screen.findByRole('region', { name: '보낸 답변' }))
      expect(screen.getByText(/내용 7/)).toBeInTheDocument()
      expect(answer.getByText('내일 도착합니다')).toBeInTheDocument()
      expect(answer.getByText('2026-12-31 09:00에 답변')).toBeInTheDocument()
      expect(answer.getByRole('status')).toHaveTextContent('답변이 왔다는 메일을 보냈습니다.')
      expect(answer.queryByRole('button', { name: /메일|보내는/ })).not.toBeInTheDocument()
      expect(screen.queryByRole('link', { name: '다음 문의 보기' })).not.toBeInTheDocument()
    })

    it('쪽과 고른 문의가 주소에 남고, 목록으로 돌아가도 그 쪽이다', async () => {
      answered('/admin/inquiries/3?tab=done&page=1')
      expect(await screen.findByRole('heading', { name: '문의 3' })).toBeInTheDocument()
      expect((await rows())[0]).toHaveAttribute('aria-current', 'true')
      expect(screen.getByRole('link', { name: '목록으로' })).toHaveAttribute('href', '/admin/inquiries?tab=done&page=1')
      await userEvent.click(screen.getByRole('button', { name: '1' }))
      expect(await rows()).toHaveLength(3)
      expect(screen.queryByRole('region', { name: '문의 내용' })).not.toBeInTheDocument()
    })

    it('탭이 없는 주소로 처리한 문의를 열어도 처리 완료 탭이다. 전에 보낸 답변은 메일이 갔는지 말하지 않는다', async () => {
      answered('/admin/inquiries/8')
      const answer = within(await screen.findByRole('region', { name: '보낸 답변' }))
      expect(answer.getByRole('status')).toBeEmptyDOMElement()
      expect(answer.queryByRole('button', { name: /메일|보내는/ })).not.toBeInTheDocument()
      expect(tab('처리 완료')).toHaveAttribute('aria-current', 'page')
      expect((await rows())[2]).toHaveAttribute('aria-current', 'true')
      expect(screen.queryByRole('form')).not.toBeInTheDocument()
    })

    it('처리한 문의가 없으면 알려 주고, 없는 쪽이면 마지막 쪽으로 간다', async () => {
      answered('/admin/inquiries?tab=done&page=7', {
        'GET /api/v1/admin/inquiries/answered?page=7': ok(page([], 7, 0, 0)),
        [LIST]: ok(page([], 0, 0)),
      })
      expect(await screen.findByText('처리한 문의가 없습니다.')).toBeInTheDocument()
    })

    it('못 보낸 메일을 다시 보내면 누르는 동안과 보내는 중을 보여 주고, 표시가 사라진다', async () => {
      let mail = 'FAILED'
      const fetchMock = answered('/admin/inquiries/9?tab=done', {
        'GET /api/v1/admin/inquiries/counts': () => counts(1, mail === 'FAILED' ? 1 : 0),
        [LIST]: () => ok(page([closed(9, mail)])),
        [RESEND]: () => ((mail = 'SENDING'), ok(closed(9, mail))),
      })
      const answer = within(await screen.findByRole('region', { name: '보낸 답변' }))
      const release = hold(fetchMock, '/answer/mail')
      await userEvent.dblClick(answer.getByRole('button', { name: '메일 다시 보내기' }))
      expect(answer.getByRole('button', { name: '보내는 중…' })).toBeDisabled()

      await act(async () => release())
      expect(await answer.findByText('메일을 보내는 중…')).toBeInTheDocument()
      expect(answer.queryByRole('button', { name: /메일|보내는/ })).not.toBeInTheDocument()
      expect(screen.getByRole('region', { name: '문의 내용' })).toHaveFocus()
      await waitFor(() => expect(screen.queryByText('메일 못 보냄 1')).not.toBeInTheDocument())
      expect((await rows())[0]).toHaveTextContent('답변 완료')
      expect(calls(fetchMock, RESEND)).toHaveLength(1)
    })

    it('보낸 답변을 고치면 고친 때가 보이고, 그대로면 저장할 수 없다 (#342)', async () => {
      const EDIT = 'PUT /api/v1/admin/inquiries/7/answer'
      const fetchMock = answered('/admin/inquiries/7?tab=done', {
        [EDIT]: ok(inquiry(7, { inquiryStatus: 1, answer: sent('SENT', { content: '모레 도착합니다', updatedAt: '2026-12-31T10:20:30.123456' }) })),
      })
      await userEvent.click(await screen.findByRole('button', { name: '답변 수정' }))
      const form = within(screen.getByRole('form', { name: '답변 수정' }))
      const field = form.getByLabelText('답변 내용')
      expect(field).toHaveFocus()
      expect(field).toHaveValue('내일 도착합니다')
      expect(form.getByRole('button', { name: '저장' })).toBeDisabled()
      expect(form.getByText(/메일은 다시 보내지 않습니다/)).toBeInTheDocument()

      await userEvent.clear(field)
      await userEvent.type(field, '모레 도착합니다')
      await userEvent.click(form.getByRole('button', { name: '저장' }))
      expect(await screen.findByText('2026-12-31 09:00에 답변, 2026-12-31 10:20에 수정')).toBeInTheDocument()
      expect(screen.getByText('모레 도착합니다')).toBeInTheDocument()
      expect(bodies(fetchMock, EDIT)).toEqual([{ content: '모레 도착합니다' }])
    })

    it('다른 창에서 먼저 다시 보냈으면 이유를 알리고 상태를 다시 읽는다', async () => {
      let mail = 'FAILED'
      answered('/admin/inquiries/9?tab=done', {
        'GET /api/v1/admin/inquiries/9': () => ok(closed(9, mail)),
        [RESEND]: () => ((mail = 'SENT'), fail(409, 'ERR-052', '보내지 못한 답변 메일만 다시 보낼 수 있습니다.')),
      })
      await userEvent.click(await screen.findByRole('button', { name: '메일 다시 보내기' }))
      expect(await screen.findByRole('alert')).toHaveTextContent('보내지 못한 답변 메일만 다시 보낼 수 있습니다.')
      expect(await screen.findByText('답변이 왔다는 메일을 보냈습니다.')).toBeInTheDocument()
      expect(screen.queryByRole('button', { name: '메일 다시 보내기' })).not.toBeInTheDocument()
    })
  })
})

describe('관리자 신고 (#267)', () => {
  const post = (boardId: number, extra: object = {}) => ({
    type: 'BOARD',
    boardId,
    commentId: null as number | null,
    boardTitle: `글 ${boardId}`,
    content: `신고된 본문 ${boardId}`,
    nickname: '새계정01',
    guest: false,
    imageCount: 0,
    editedAfterReport: false,
    lastReportedAt: `2026-12-2${boardId}T10:00:00`,
    reportCount: 1,
    reasons: [{ reason: 'OTHER', count: 1 }],
    details: [] as unknown[],
    recipientCount: 0,
    ...extra,
  })
  const spam = post(3, {
    content: '<b>싸게</b> 팝니다',
    guest: true,
    imageCount: 2,
    editedAfterReport: true,
    reportCount: 3,
    reasons: [{ reason: 'SPAM', count: 2 }, { reason: 'OTHER', count: 1 }],
    details: [{ reason: 'SPAM', text: '세 번째 봅니다', createdAt: '2026-12-23T10:00:00' }],
    recipientCount: 2,
  })
  const rude = post(2, { type: 'COMMENT', commentId: 12, content: '비꼬는 댓글', reasons: [{ reason: 'ABUSE', count: 1 }] })
  const RESOLVE = 'POST /api/v1/admin/boards/3/reports/resolve'
  const LIST = 'GET /api/v1/admin/reports?page=0'
  const row = (name: RegExp) => within(screen.getByRole('list', { name: '신고' })).getByRole('link', { name })
  /** 처리한 신고는 서버처럼 목록에서 빠진다. after는 처리한 뒤의 목록 */
  const open = (path: string, reply: Routes[string] = ok(null), after: unknown[] = [rude, post(1)]) => {
    let resolved = false
    const resolve = (init?: RequestInit) => {
      const r = typeof reply === 'function' ? reply(init) : reply
      if (r.status !== 503) resolved = true
      return r
    }
    return renderApp(path, {
      ...asAdmin,
      [LIST]: () => ok(page(resolved ? after : [spam, rude, post(1)])),
      [RESOLVE]: resolve,
      'POST /api/v1/admin/comments/12/reports/resolve': resolve,
    })
  }
  const detail = async () => {
    const shown = within(await screen.findByRole('region', { name: '신고 내용' }))
    await shown.findByRole('heading', { level: 2 }) // 목록을 받은 뒤
    return shown
  }
  const remove = async (what = '글') => {
    await userEvent.click((await detail()).getByRole('button', { name: `${what} 지우기` }))
    const dialog = within(await screen.findByRole('dialog', { name: `${what} 삭제` }))
    await userEvent.click(dialog.getByRole('button', { name: '지우기' }))
    return dialog
  }

  it('마지막 신고를 처리하면 헤더의 캐릭터가 평소 얼굴로 돌아오고 ☰의 점도 사라진다 (#389)', async () => {
    let left = [spam]
    renderApp('/admin/reports/boards/3', {
      ...asAdmin,
      [LIST]: () => ok(page(left)),
      'GET /api/v1/admin/todo': () => ok({ inquiries: 0, reports: left.length }),
      [RESOLVE]: () => ((left = []), ok(null)),
    })
    expect(await screen.findByRole('link', { name: '관리자 화면, 처리할 문의나 신고 있음' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '전체 메뉴, 처리할 문의나 신고 있음' })).toBeInTheDocument()
    await userEvent.click((await detail()).getByRole('button', { name: '문제없음' }))
    expect(await screen.findByRole('link', { name: '관리자 화면' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '전체 메뉴' }).querySelector('span')).toBeNull()
  })

  it('목록에서 고르면 내용과 이유별 개수를 보여 준다. 내용은 텍스트로만 그린다', async () => {
    open('/admin/reports')
    expect(await screen.findByRole('link', { name: '미처리 3' })).toBeInTheDocument()
    expect(row(/^글 3/)).toHaveTextContent('글 3신고 3건글광고·도배2026-12-23 10:00')
    expect(row(/^글 2/)).toHaveAttribute('href', '/admin/reports/comments/12')
    await userEvent.click(row(/^글 3/))

    const shown = await detail()
    expect(shown.getByText('<b>싸게</b> 팝니다')).toBeInTheDocument()
    expect(shown.getByText('쓴 사람 새계정01 (비회원)')).toBeInTheDocument()
    expect(shown.getByText('신고된 뒤에 고친 글입니다.')).toBeInTheDocument()
    expect(shown.getByText('사진 2장이 붙어 있습니다. 원래 글에서 볼 수 있습니다.')).toBeInTheDocument()
    expect(shown.getByRole('heading', { name: '신고 3건' })).toBeInTheDocument()
    expect(shown.getAllByRole('term').map((t) => t.textContent)).toEqual(['광고·도배 2건', '기타 1건'])
    expect(shown.getAllByRole('definition').map((d) => d.textContent)).toEqual(['세 번째 봅니다', '남긴 내용 없음'])
    expect(shown.getByText('결과를 2명에게 메일로 알립니다.')).toBeInTheDocument()
    const link = shown.getByRole('link', { name: /^원래 글 보기 ?\(새 탭\)$/ })
    expect(link).toHaveAttribute('href', '/boards/3')
    expect(link).toHaveAttribute('target', '_blank')
  })

  it('문제없음은 바로 처리하고, 줄은 결과와 함께 남고, 남은 수가 줄어든다', async () => {
    const fetchMock = open('/admin/reports/boards/3')
    await userEvent.click((await detail()).getByRole('button', { name: '문제없음' }))

    expect(await screen.findByText('문제없음으로 처리했습니다. 결과를 2명에게 메일로 알립니다.')).toBeInTheDocument()
    expect(screen.getByRole('region', { name: '신고 내용' })).toHaveFocus()
    expect(bodies(fetchMock, RESOLVE)).toEqual([{ result: 'KEPT' }])
    await waitFor(() => expect(calls(fetchMock, LIST)).toHaveLength(2))
    expect(await screen.findByRole('link', { name: '미처리 2' })).toBeInTheDocument()
    const rows = within(screen.getByRole('list', { name: '신고' })).getAllByRole('link')
    expect(rows).toHaveLength(3)
    expect(rows[0]).toHaveTextContent('글 3문제없음')
    expect(screen.queryByRole('button', { name: '문제없음' })).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: /^원래 글 보기 ?\(새 탭\)$/ })).toBeInTheDocument()
  })

  it('처리하는 동안 다른 신고를 보고 있으면 키보드 위치를 옮기지 않는다', async () => {
    const fetchMock = open('/admin/reports/boards/3')
    const release = hold(fetchMock, '/resolve')
    await userEvent.click((await detail()).getByRole('button', { name: '문제없음' }))
    await userEvent.click(row(/^글 2/))
    await screen.findByRole('heading', { name: '글 2' })
    const button = screen.getByRole('button', { name: '댓글 지우기' })
    button.focus()

    await act(async () => release())
    expect(await screen.findByRole('link', { name: '미처리 2' })).toBeInTheDocument()
    expect(button).toHaveFocus()
  })

  describe('처리하는 동안에는 다시 처리할 수 없고, 첫 처리의 결과가 남는다', () => {
    /** 서버처럼 두 번째부터는 이미 처리했다고 답한다 */
    const openHeld = () => {
      let done = false
      const fetchMock = open('/admin/reports/boards/3', () => {
        if (done) return fail(409, 'ERR-043', '이미 처리한 신고입니다.')
        done = true
        return ok(null)
      })
      return { fetchMock, release: hold(fetchMock, '/resolve') }
    }
    const visitOther = async () => {
      await userEvent.click(row(/^글 2/))
      await screen.findByRole('heading', { name: '글 2' })
      expect(screen.getByRole('button', { name: '문제없음' })).toBeEnabled()
      expect(screen.getByRole('button', { name: '댓글 지우기' })).toBeEnabled()
      await userEvent.click(row(/^글 3/))
      await screen.findByRole('heading', { name: '글 3' })
    }

    it('문제없음을 누른 뒤 바로 지우기를 눌러도 묻지 않는다', async () => {
      const { release } = openHeld()
      await userEvent.click((await detail()).getByRole('button', { name: '문제없음' }))
      await userEvent.click(screen.getByRole('button', { name: '글 지우기' }))
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
      await act(async () => release())
      expect(await screen.findByText(/^문제없음으로 처리했습니다/)).toBeInTheDocument()
    })

    it('문제없음을 처리하는 동안 다른 신고에 다녀왔을 때', async () => {
      const { fetchMock, release } = openHeld()
      await userEvent.click((await detail()).getByRole('button', { name: '문제없음' }))
      await visitOther()
      await userEvent.click(screen.getByRole('button', { name: '문제없음' }))
      await act(async () => release())
      expect(await screen.findByText(/^문제없음으로 처리했습니다/)).toBeInTheDocument()
      expect(row(/^글 3/)).toHaveTextContent('글 3문제없음')
      expect(bodies(fetchMock, RESOLVE)).toEqual([{ result: 'KEPT' }])
    })

    it('지우는 동안 다른 신고에 다녀왔을 때', async () => {
      const { fetchMock, release } = openHeld()
      await remove()
      await visitOther()
      await userEvent.click(screen.getByRole('button', { name: '문제없음' }))
      await userEvent.click(screen.getByRole('button', { name: '글 지우기' }))
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
      await act(async () => release())
      expect(await screen.findByText(/^글을 지웠습니다/)).toBeInTheDocument()
      expect(row(/^글 3/)).toHaveTextContent('글 3지움')
      expect(bodies(fetchMock, RESOLVE)).toEqual([{ result: 'DELETED' }])
    })
  })

  it('지우기는 한 번 묻고, 지운 글은 원래 글 링크가 없다', async () => {
    const fetchMock = open('/admin/reports/boards/3')
    await userEvent.click((await detail()).getByRole('button', { name: '글 지우기' }))
    await userEvent.click(within(await screen.findByRole('dialog', { name: '글 삭제' })).getByRole('button', { name: '취소' }))
    expect(calls(fetchMock, RESOLVE)).toHaveLength(0)

    await remove()
    expect(await screen.findByText('글을 지웠습니다. 결과를 2명에게 메일로 알립니다.')).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(bodies(fetchMock, RESOLVE)).toEqual([{ result: 'DELETED' }])
    expect(row(/^글 3/)).toHaveTextContent('지움')
    expect(screen.queryByRole('link', { name: /원래 글 보기/ })).not.toBeInTheDocument()
  })

  it('댓글은 댓글로 지우고 원래 글 링크가 남는다. 받을 사람이 없으면 메일 이야기를 하지 않는다', async () => {
    open('/admin/reports/comments/12', ok(null), [spam, post(1)])
    expect((await detail()).getByText('결과를 받을 이메일을 남긴 사람이 없습니다.')).toBeInTheDocument()
    await remove('댓글')
    expect((await screen.findByText('댓글을 지웠습니다.')).textContent!.trim()).toBe('댓글을 지웠습니다.')
    expect(screen.getByRole('link', { name: /원래 글 보기/ })).toHaveAttribute('href', '/boards/2')
  })

  it.each([
    ['다른 창에서 처리했으면', fail(409, 'ERR-043', '이미 처리한 신고입니다.'), '다른 창에서 이미 처리한 신고입니다.'],
    ['그사이 지워졌으면', fail(404, 'ERR-019', '게시글을 찾을 수 없습니다.'), '그사이 지워진 글입니다.'],
  ])('%s 이유를 보여 주고 목록을 다시 받는다', async (_, reply, message) => {
    const fetchMock = open('/admin/reports/boards/3', reply)
    await remove()
    expect(await screen.findByText(message)).toBeInTheDocument()
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    await waitFor(() => expect(calls(fetchMock, LIST)).toHaveLength(2))
    expect(row(/^글 3/)).toHaveTextContent('처리됨')
    expect(await screen.findByRole('link', { name: '미처리 2' })).toBeInTheDocument()
  })

  it('처리하지 못하면 이유를 보여 주고 다시 누를 수 있다', async () => {
    open('/admin/reports/boards/3', fail(503, 'ERR-033', '잠시 후 다시 시도해 주세요.'))
    await userEvent.click((await detail()).getByRole('button', { name: '문제없음' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('잠시 후 다시 시도해 주세요.')
    expect(screen.getByRole('button', { name: '문제없음' })).toBeEnabled()
    expect(screen.getByRole('link', { name: '미처리 3' })).toBeInTheDocument()
  })

  it('문제없음으로 끝낸 글이 다시 신고되면 다시 처리할 수 있다', async () => {
    open('/admin/reports/boards/3', ok(null), [{ ...spam, reportCount: 1, lastReportedAt: '2026-12-24T09:00:00' }, rude, post(1)])
    await userEvent.click((await detail()).getByRole('button', { name: '문제없음' }))
    expect(await screen.findByText('신고 1건', { selector: 'h3' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '문제없음' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '미처리 3' })).toBeInTheDocument()
  })

  it('목록에 없는 신고의 주소로 열면 알려 준다', async () => {
    open('/admin/reports/boards/99')
    expect(await screen.findByText('이미 처리했거나 이 쪽에 없는 신고입니다.')).toBeInTheDocument()
  })

  it('마지막 쪽의 신고를 모두 처리해도 줄이 남고 앞쪽으로 갈 수 있다. 고른 줄의 주소에 쪽이 남는다', async () => {
    let resolved = false
    renderApp('/admin/reports/boards/3?page=1', {
      ...asAdmin,
      [LIST]: ok(page([rude], 0, 1, 10)),
      'GET /api/v1/admin/reports?page=1': () => ok(resolved ? page([], 1, 1, 10) : page([spam], 1, 2, 11)),
      [RESOLVE]: () => {
        resolved = true
        return ok(null)
      },
    })
    const shown = await detail()
    expect(row(/^글 3/)).toHaveAttribute('href', '/admin/reports/boards/3?page=1')
    expect(screen.getByRole('link', { name: '목록으로' })).toHaveAttribute('href', '/admin/reports?page=1')
    await userEvent.click(shown.getByRole('button', { name: '문제없음' }))
    expect(await screen.findByRole('link', { name: '미처리 10' })).toBeInTheDocument()
    expect(row(/^글 3/)).toHaveTextContent('문제없음')

    await userEvent.click(screen.getByRole('button', { name: '1' }))
    await waitFor(() => expect(row(/^글 2/)).toBeInTheDocument())
    expect(screen.queryByRole('region', { name: '신고 내용' })).not.toBeInTheDocument()
  })

  it('처리한 뒤 다음 신고를 이어서 보고, 끝이면 알려 준다', async () => {
    let left = [spam, rude]
    renderApp('/admin/reports/boards/3', {
      ...asAdmin,
      [LIST]: () => ok(page(left)),
      [RESOLVE]: () => ((left = [rude]), ok(null)),
      'POST /api/v1/admin/comments/12/reports/resolve': () => ((left = []), ok(null)),
    })
    await userEvent.click((await detail()).getByRole('button', { name: '문제없음' }))
    await userEvent.click(await screen.findByRole('link', { name: '다음 신고 보기' }))
    expect(await screen.findByRole('heading', { name: '글 2' })).toBeInTheDocument()
    expect(screen.getByRole('region', { name: '신고 내용' })).toHaveFocus()

    await userEvent.click(screen.getByRole('button', { name: '문제없음' }))
    expect(await screen.findByText('확인할 신고를 모두 처리했습니다.')).toBeInTheDocument()
    expect(await screen.findByRole('link', { name: '미처리 0' })).toBeInTheDocument()
    expect(screen.queryByRole('link', { name: '다음 신고 보기' })).not.toBeInTheDocument()
  })

  it('이 쪽은 다 처리했지만 다른 쪽에 남았으면 첫 쪽으로 이어 준다', async () => {
    let resolved = false
    renderApp('/admin/reports/boards/3?page=1', {
      ...asAdmin,
      [LIST]: ok(page([rude], 0, 1, 10)),
      'GET /api/v1/admin/reports?page=1': () => ok(resolved ? page([], 1, 1, 10) : page([spam], 1, 2, 11)),
      [RESOLVE]: () => ((resolved = true), ok(null)),
    })
    await userEvent.click((await detail()).getByRole('button', { name: '문제없음' }))
    expect(await screen.findByRole('link', { name: '남은 신고 보기' })).toHaveAttribute('href', '/admin/reports')
  })

  describe('처리 완료 탭 (#352)', () => {
    const DONE = 'GET /api/v1/admin/reports/done?page='
    const closed = (report: object, extra: object = {}) => ({ post: { ...report, recipientCount: 0 }, result: 'DELETED', handledAt: '2026-12-29T21:05:00', deleted: true, deletedByAdmin: true, boardDeleted: true, ...extra })
    /** 지금 커뮤니티에 보이는 것 */
    const shownNow = { deleted: false, deletedByAdmin: false, boardDeleted: false }
    const doneRow = async (name: RegExp) => within(await screen.findByRole('list', { name: '처리한 신고' })).findByRole('link', { name })
    const openDone = (reports: unknown[], path = '/admin/reports?tab=done') =>
      renderApp(path, { ...asAdmin, [LIST]: ok(page([post(1)])), [`${DONE}0`]: ok(page(reports)) })

    it('탭을 누르면 결과와 처리한 때를 다시 볼 수 있고, 다시 처리하는 버튼은 없다. 관리자가 지운 것은 되살릴 수 있다', async () => {
      renderApp('/admin/reports', { ...asAdmin, [LIST]: ok(page([post(1)])), [`${DONE}0`]: ok(page([closed(spam)])) })
      await userEvent.click(await screen.findByRole('link', { name: '처리 완료' }))
      expect(screen.getByRole('link', { name: '처리 완료' })).toHaveAttribute('aria-current', 'page')
      expect(screen.getByRole('link', { name: '미처리 1' })).not.toHaveAttribute('aria-current')
      const line = await doneRow(/^글 3/)
      expect(line).toHaveTextContent('글 3지움글광고·도배2026-12-23 10:00')
      expect(line).toHaveAttribute('href', '/admin/reports/boards/3?tab=done')
      await userEvent.click(line)

      const shown = await detail()
      expect(shown.getByText('<b>싸게</b> 팝니다')).toBeInTheDocument()
      expect(shown.getByText('글을 지웠습니다.')).toBeInTheDocument()
      expect(shown.getByText('2026-12-29 21:05에 처리')).toBeInTheDocument()
      expect(shown.getByText('사진 2장')).toBeInTheDocument()
      expect(shown.queryByRole('link', { name: /원래 글 보기/ })).not.toBeInTheDocument()
      expect(shown.getAllByRole('button').map((button) => button.textContent)).toEqual(['되살리기'])
      expect(shown.getByRole('link', { name: '목록으로' })).toHaveAttribute('href', '/admin/reports?tab=done')
    })

    it.each([
      ['문제없음', closed(spam, { ...shownNow, result: 'KEPT' }), 'boards/3', '문제없음', '문제없음으로 처리했습니다.', true, false],
      ['문제없음 뒤에 쓴 사람이 지운 글', closed(spam, { result: 'KEPT', deletedByAdmin: false }), 'boards/3', '문제없음', '문제없음으로 처리했습니다. 그 뒤에 쓴 사람이 글을 지웠습니다.', false, false],
      ['문제없음 뒤에 관리자가 지운 글', closed(spam, { result: 'KEPT' }), 'boards/3', '지움', '글을 지웠습니다.', false, true],
      ['쓴 사람이 지운 글', closed(spam, { deletedByAdmin: false }), 'boards/3', '지움', '쓴 사람이 글을 지웠습니다.', false, false],
      ['지운 댓글', closed(rude, { boardDeleted: false }), 'comments/12', '지움', '댓글을 지웠습니다.', true, true],
      ['글도 지워진 댓글', closed(rude), 'comments/12', '지움', '댓글을 지웠습니다. 글도 지워져 있어, 글이 다시 보여야 되살릴 수 있습니다.', false, false],
      ['글이 지워진 댓글', closed(rude, { deleted: false, deletedByAdmin: false }), 'comments/12', '지움', '글이 지워져 댓글도 함께 보이지 않습니다.', false, false],
      ['전에 되살린 댓글', closed(rude, shownNow), 'comments/12', '되살림', '지웠다가 되살린 댓글입니다. 지금 커뮤니티에 보입니다.', true, false],
    ])('%s의 결과와 원래 글 링크, 되살리기', async (_, report, path, status, message, original, restorable) => {
      openDone([report], `/admin/reports/${path}?tab=done`)
      const shown = await detail()
      expect(shown.getByText(message)).toBeInTheDocument()
      expect(await doneRow(/^글/)).toHaveTextContent(status)
      expect(shown.queryAllByRole('link', { name: /원래 글 보기/ })).toHaveLength(original ? 1 : 0)
      expect(shown.queryAllByRole('button', { name: '되살리기' })).toHaveLength(restorable ? 1 : 0)
    })

    describe('되살리기 (#353)', () => {
      const RESTORE = 'POST /api/v1/admin/boards/3/restore'
      const direct = closed({ ...spam, reportCount: 0, reasons: [], details: [], lastReportedAt: '2026-12-29T21:05:00', editedAfterReport: false }, { result: null })
      const restore = async () => {
        await userEvent.click((await detail()).getByRole('button', { name: '되살리기' }))
        const dialog = within(await screen.findByRole('dialog', { name: '다시 보이게 할까요?' }))
        await userEvent.click(dialog.getByRole('button', { name: '되살리기' }))
      }

      it('신고 없이 지운 글은 그렇게 표시하고, 되살려도 화면을 떠날 때까지 제자리에 남는다', async () => {
        let restored = false
        const later = closed(post(5), { handledAt: '2026-12-30T10:00:00' })
        const earlier = closed(rude, { boardDeleted: false, handledAt: '2026-12-28T10:00:00' })
        const fetchMock = renderApp('/admin/reports?tab=done', {
          ...asAdmin,
          [LIST]: ok(page([])),
          [`${DONE}0`]: () => ok(page(restored ? [later, earlier] : [later, direct, earlier])),
          [RESTORE]: () => ((restored = true), ok(null)),
        })
        const line = await doneRow(/^글 3/)
        expect(line).toHaveTextContent('글 3지움글신고 없이 지움2026-12-29 21:05')
        await userEvent.click(line)
        const shown = await detail()
        expect(shown.getByText('관리자가 지운 글')).toBeInTheDocument()
        expect(shown.getByRole('heading', { name: '신고 없이 지움' })).toBeInTheDocument()

        await restore()

        expect(await shown.findByRole('status')).toHaveTextContent('글을 되살렸습니다. 다시 커뮤니티에 보입니다.')
        expect(calls(fetchMock, RESTORE)).toHaveLength(1)
        await waitFor(() => expect(calls(fetchMock, `${DONE}0`)).toHaveLength(2))
        const rows = within(screen.getByRole('list', { name: '처리한 신고' })).getAllByRole('link')
        expect(rows.map((row) => row.textContent!.slice(0, 6))).toEqual(['글 5지움글', '글 3되살림', '글 2지움댓'])
        expect(shown.getByRole('link', { name: /원래 글 보기/ })).toHaveAttribute('href', '/boards/3')
        expect(shown.queryByRole('button', { name: '되살리기' })).not.toBeInTheDocument()
        expect(screen.getByRole('region', { name: '신고 내용' })).toHaveFocus()
      })

      it('취소하면 되살리지 않는다. 신고가 있던 것은 기록이 남는다고 알린다', async () => {
        const fetchMock = openDone([closed(spam)], '/admin/reports/boards/3?tab=done')
        await userEvent.click((await detail()).getByRole('button', { name: '되살리기' }))
        const dialog = await screen.findByRole('dialog', { name: '다시 보이게 할까요?' })
        expect(dialog).toHaveTextContent('지운 글이 커뮤니티에 다시 보입니다. 신고 기록은 남습니다.')
        await userEvent.click(within(dialog).getByRole('button', { name: '취소' }))
        expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
        expect(calls(fetchMock, RESTORE)).toHaveLength(0)
      })

      it('되살린 뒤 다시 지운 것은 지움으로 보인다', async () => {
        let again = false
        renderApp('/admin/reports/boards/3?tab=done', {
          ...asAdmin,
          [LIST]: ok(page([])),
          [`${DONE}0`]: () => ok(page([again ? closed(spam, { handledAt: '2026-12-31T09:00:00' }) : closed(spam)])),
          [RESTORE]: () => ((again = true), ok(null)),
        })
        await restore()
        expect(await doneRow(/^글 3/)).toHaveTextContent('지움')
        expect(await (await detail()).findByText('2026-12-31 09:00에 처리')).toBeInTheDocument()
      })

      it('다른 창에서 먼저 되살렸으면 이유를 알리고 지금 상태를 보여 준다', async () => {
        let tried = false
        renderApp('/admin/reports/boards/3?tab=done', {
          ...asAdmin,
          [LIST]: ok(page([])),
          [`${DONE}0`]: () => ok(page([closed(spam, tried ? shownNow : {})])),
          [RESTORE]: () => ((tried = true), fail(409, 'ERR-054', '이미 되살렸거나 쓴 사람이 지운 것입니다.')),
        })
        await restore()
        const shown = await detail()
        expect(await shown.findByText('이미 되살렸거나 쓴 사람이 지운 것입니다.')).toBeInTheDocument()
        expect(await shown.findByText('지웠다가 되살린 글입니다. 지금 커뮤니티에 보입니다.')).toBeInTheDocument()
      })
    })

    it('처리한 신고는 처리 완료 탭에 바로 나온다', async () => {
      let resolved = false
      renderApp('/admin/reports?tab=done', {
        ...asAdmin,
        [LIST]: () => ok(page(resolved ? [] : [spam])),
        [`${DONE}0`]: () => ok(page(resolved ? [closed(spam)] : [])),
        [RESOLVE]: () => ((resolved = true), ok(null)),
      })
      expect(await screen.findByText('처리한 신고가 없습니다.')).toBeInTheDocument()
      await userEvent.click(await screen.findByRole('link', { name: '미처리 1' }))
      await userEvent.click(await screen.findByRole('link', { name: /^글 3/ }))
      await remove()
      await screen.findByText(/^글을 지웠습니다/)
      await userEvent.click(screen.getByRole('link', { name: '처리 완료' }))
      expect(await doneRow(/^글 3/)).toHaveTextContent('지움')
    })

    it('쪽을 옮기고, 보던 쪽이 없어졌으면 남은 마지막 쪽으로 간다', async () => {
      const fetchMock = renderApp('/admin/reports?tab=done&page=5', {
        ...asAdmin,
        [LIST]: ok(page([])),
        [`${DONE}5`]: ok(page([], 5, 2, 12)),
        [`${DONE}1`]: ok(page([closed(rude)], 1, 2, 12)),
        [`${DONE}0`]: ok(page([closed(spam)], 0, 2, 12)),
      })
      expect(await doneRow(/^글 2/)).toHaveAttribute('href', '/admin/reports/comments/12?tab=done&page=1')
      expect(calls(fetchMock, 'GET /api/v1/admin/reports?page=5')).toHaveLength(0)
      await userEvent.click(screen.getByRole('button', { name: '1' }))
      expect(await doneRow(/^글 3/)).toHaveAttribute('href', '/admin/reports/boards/3?tab=done')
    })

    it('이 쪽에 없는 것의 주소로 열면 알려 준다', async () => {
      openDone([closed(spam)], '/admin/reports/boards/99?tab=done')
      expect(await screen.findByText('이 쪽에 없거나 이미 되살린 것입니다.')).toBeInTheDocument()
    })
  })
})
