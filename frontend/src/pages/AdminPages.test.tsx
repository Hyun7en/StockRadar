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
    expect(await screen.findByRole('alert')).toHaveTextContent('관리자만 볼 수 있는 화면입니다.')
    expect(fetchMock.mock.calls.filter(([url]) => url.includes('/admin/'))).toHaveLength(0)
    expect(screen.queryByRole('link', { name: '관리자' })).not.toBeInTheDocument()
  })

  it('비로그인이면 로그인 화면으로 간다', async () => {
    renderApp('/admin/reports', { 'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }) })
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
  })

  it('어느 탭에서나 헤더의 관리자가 지금 화면이고, 고른 뒤에도 탭이 표시된다', async () => {
    renderApp('/admin/inquiries/5', {
      ...asAdmin,
      'GET /api/v1/admin/inquiries': ok([]),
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
    expect(screen.getByRole('link', { name: '관리자' })).toHaveAttribute('aria-current', 'page')
    expect(screen.getByRole('button', { name: '지기' })).not.toHaveAttribute('aria-current')
  })

  it.each(['/admin/inquiries/abc', '/admin/reports/boards', '/admin/reports/other/1'])('잘못된 주소 %s', async (path) => {
    renderApp(path, { ...asAdmin, 'GET /api/v1/admin/inquiries': ok([]), 'GET /api/v1/admin/reports?page=0': ok(page([])) })
    expect(await screen.findByRole('heading', { name: '페이지를 찾을 수 없습니다' })).toBeInTheDocument()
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
    memberEmail: `user${inquiryId}@test.com`,
    ...extra,
  })
  const ANSWER = 'POST /api/v1/admin/inquiries/5/answer'
  /** 답변한 문의는 서버처럼 목록에서 빠진다 */
  const open = (path: string, answer: Routes[string] = ok({ mailSent: true })) => {
    let waiting = [4, 5, 6]
    return renderApp(path, {
      ...asAdmin,
      'GET /api/v1/admin/inquiries': () => ok(waiting.map((id) => inquiry(id, { inquiryContent: null }))),
      ...Object.fromEntries([4, 5, 6].map((id) => [`GET /api/v1/admin/inquiries/${id}`, ok(inquiry(id))])),
      [ANSWER]: (init) => {
        const reply = typeof answer === 'function' ? answer(init) : answer
        if (!reply.status) waiting = [4, 6]
        return reply
      },
      'GET /api/v1/admin/reports?page=0': ok(page([])),
    })
  }
  const row = (id: number) => screen.findByRole('link', { name: new RegExp(`^문의 ${id}`) })
  const write = async (title: string, content: string) => {
    const form = within(await screen.findByRole('form', { name: '답변' }))
    await userEvent.type(form.getByLabelText('답변 제목'), title)
    await userEvent.type(form.getByLabelText('답변 내용'), content)
    return form
  }

  it('줄 전체가 링크이고, 최근 문의부터 보인다. 키보드로도 고르고, 고른 줄은 표시된다', async () => {
    open('/admin/inquiries')
    const link = await row(5)
    expect(within(screen.getByRole('list', { name: '문의' })).getAllByRole('link').map((a) => a.getAttribute('href'))).toEqual(
      [6, 5, 4].map((id) => `/admin/inquiries/${id}`),
    )
    expect(link).toHaveTextContent('문의 5미처리기술 지원user5@test.com2026-12-03 09:30')
    expect(screen.getByText('답변할 문의 3개')).toBeInTheDocument()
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
    renderApp('/admin/inquiries', { ...asAdmin, 'GET /api/v1/admin/inquiries': ok([]) })
    expect(await screen.findByText('답변할 문의가 없습니다.')).toBeInTheDocument()
    expect(screen.getByText('답변할 문의 0개')).toBeInTheDocument()
  })

  it('다른 문의나 다른 탭에 다녀와도 쓰던 답변이 남고, 쓴 글자 수가 보인다', async () => {
    open('/admin/inquiries/5')
    const form = await write('답변', '쓰던 내용')
    expect(form.getByText('5/255자')).toBeInTheDocument()
    expect(form.getByLabelText('답변 내용')).toHaveAttribute('maxlength', '255')

    await userEvent.click(await row(6))
    expect(await screen.findByRole('heading', { name: '문의 6' })).toBeInTheDocument()
    expect(await screen.findByLabelText('답변 내용')).toHaveValue('')
    await userEvent.click(screen.getByRole('link', { name: '신고' }))
    await screen.findByText('확인할 신고가 없습니다.')
    await userEvent.click(screen.getByRole('link', { name: '문의' }))
    await userEvent.click(await row(5))

    expect(await screen.findByLabelText('답변 제목')).toHaveValue('답변')
    expect(screen.getByLabelText('답변 내용')).toHaveValue('쓰던 내용')
  })

  it('답변을 보내면 줄이 답변 완료로 남고 답변할 문의 수가 줄어든다', async () => {
    const fetchMock = open('/admin/inquiries/5')
    const form = await write('답변드립니다', '내일 도착합니다')
    await userEvent.click(form.getByRole('button', { name: '답변 보내기' }))

    expect(await screen.findByText('답변을 이메일로 보냈습니다.')).toBeInTheDocument()
    expect(screen.queryByRole('form', { name: '답변' })).not.toBeInTheDocument()
    expect(screen.getByRole('region', { name: '문의 내용' })).toHaveFocus()
    expect(bodies(fetchMock, ANSWER)).toEqual([{ processingTitle: '답변드립니다', processingContent: '내일 도착합니다' }])
    await waitFor(() => expect(calls(fetchMock, 'GET /api/v1/admin/inquiries')).toHaveLength(2))
    expect(await row(5)).toHaveTextContent('답변 완료')
    expect(screen.getByText('답변할 문의 2개')).toBeInTheDocument()
    expect(answerDrafts.size).toBe(0)

    await userEvent.click(await row(6))
    await userEvent.click(await row(5))
    expect(await screen.findByText('답변을 이메일로 보냈습니다.')).toBeInTheDocument()
  })

  it('보내는 동안 다른 문의에 다녀와도 다시 보낼 수 없고, 끝나면 완료로 바뀐다', async () => {
    const fetchMock = open('/admin/inquiries/5')
    const form = await write('답변', '내용')
    const release = hold(fetchMock, '/answer')
    await userEvent.dblClick(form.getByRole('button', { name: '답변 보내기' }))
    await userEvent.click(await row(6))
    await screen.findByRole('heading', { name: '문의 6' })
    await userEvent.click(await row(5))
    expect(await screen.findByRole('button', { name: '답변 보내기' })).toBeDisabled()

    await act(async () => release())
    expect(await screen.findByText('답변을 이메일로 보냈습니다.')).toBeInTheDocument()
    expect(calls(fetchMock, ANSWER)).toHaveLength(1)
  })

  it('답변을 보내는 동안 다른 문의의 답변을 쓰고 있으면 커서를 빼앗지 않는다', async () => {
    const fetchMock = open('/admin/inquiries/5')
    const form = await write('답변', '내용')
    const release = hold(fetchMock, '/answer')
    await userEvent.click(form.getByRole('button', { name: '답변 보내기' }))
    await userEvent.click(await row(6))
    await screen.findByRole('heading', { name: '문의 6' })
    await userEvent.type(await screen.findByLabelText('답변 내용'), '여섯')

    await act(async () => release())
    await waitFor(() => expect(screen.getByText('답변할 문의 2개')).toBeInTheDocument())
    await userEvent.keyboard(' 번째')
    expect(screen.getByLabelText('답변 내용')).toHaveValue('여섯 번째')
  })

  it('메일이 실패해도 답변은 등록되고, 메일이 가지 않았다고 알린다 (#110)', async () => {
    open('/admin/inquiries/5', ok({ mailSent: false }))
    const form = await write('답변', '내용')
    await userEvent.click(form.getByRole('button', { name: '답변 보내기' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('답변은 등록했지만 문의자에게 메일을 보내지 못했습니다.')
    expect(screen.queryByRole('form', { name: '답변' })).not.toBeInTheDocument()
    expect(await row(5)).toHaveTextContent('답변 완료')
  })

  it('실패하면 이유를 보여 주고 쓰던 답변을 남긴다', async () => {
    open('/admin/inquiries/5', fail(503, 'ERR-033', '잠시 후 다시 시도해 주세요.'))
    const form = await write('답변', '내용')
    await userEvent.click(form.getByRole('button', { name: '답변 보내기' }))
    expect(await form.findByRole('alert')).toHaveTextContent('잠시 후 다시 시도해 주세요.')
    expect(form.getByLabelText('답변 내용')).toHaveValue('내용')
    expect(answerDrafts.size).toBe(1)
  })

  it('이미 답변한 문의는 서버 오류 메시지를 보여 주고 목록을 다시 받는다', async () => {
    const fetchMock = open('/admin/inquiries/5', fail(409, 'ERR-029', '이미 답변한 문의입니다.'))
    const form = await write('답변', '내용')
    await userEvent.click(form.getByRole('button', { name: '답변 보내기' }))
    expect(await form.findByRole('alert')).toHaveTextContent('이미 답변한 문의입니다.')
    await waitFor(() => expect(calls(fetchMock, 'GET /api/v1/admin/inquiries')).toHaveLength(2))
  })

  it('답변한 문의를 주소로 열면 답변 칸이 없고, 메일이 갔다고 하지 않는다', async () => {
    renderApp('/admin/inquiries/9', {
      ...asAdmin,
      'GET /api/v1/admin/inquiries': ok([]),
      'GET /api/v1/admin/inquiries/9': ok(inquiry(9, { inquiryStatus: 1 })),
    })
    expect(await screen.findByText('이미 답변한 문의입니다.')).toBeInTheDocument()
    expect(screen.queryByRole('form')).not.toBeInTheDocument()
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

  it('목록에서 고르면 내용과 이유별 개수를 보여 준다. 내용은 텍스트로만 그린다', async () => {
    open('/admin/reports')
    expect(await screen.findByText('확인할 글과 댓글 3개')).toBeInTheDocument()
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
    expect(await screen.findByText('확인할 글과 댓글 2개')).toBeInTheDocument()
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
    expect(await screen.findByText('확인할 글과 댓글 2개')).toBeInTheDocument()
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
    expect(await screen.findByText('확인할 글과 댓글 2개')).toBeInTheDocument()
  })

  it('처리하지 못하면 이유를 보여 주고 다시 누를 수 있다', async () => {
    open('/admin/reports/boards/3', fail(503, 'ERR-033', '잠시 후 다시 시도해 주세요.'))
    await userEvent.click((await detail()).getByRole('button', { name: '문제없음' }))
    expect(await screen.findByRole('alert')).toHaveTextContent('잠시 후 다시 시도해 주세요.')
    expect(screen.getByRole('button', { name: '문제없음' })).toBeEnabled()
    expect(screen.getByText('확인할 글과 댓글 3개')).toBeInTheDocument()
  })

  it('문제없음으로 끝낸 글이 다시 신고되면 다시 처리할 수 있다', async () => {
    open('/admin/reports/boards/3', ok(null), [{ ...spam, reportCount: 1, lastReportedAt: '2026-12-24T09:00:00' }, rude, post(1)])
    await userEvent.click((await detail()).getByRole('button', { name: '문제없음' }))
    expect(await screen.findByText('신고 1건', { selector: 'h3' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: '문제없음' })).toBeInTheDocument()
    expect(screen.getByText('확인할 글과 댓글 3개')).toBeInTheDocument()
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
    expect(await screen.findByText('확인할 글과 댓글 10개')).toBeInTheDocument()
    expect(row(/^글 3/)).toHaveTextContent('문제없음')

    await userEvent.click(screen.getByRole('button', { name: '1' }))
    await waitFor(() => expect(row(/^글 2/)).toBeInTheDocument())
    expect(screen.queryByRole('region', { name: '신고 내용' })).not.toBeInTheDocument()
  })
})
