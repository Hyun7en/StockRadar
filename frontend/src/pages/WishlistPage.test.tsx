import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { targetDrafts } from '../targetDrafts'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => {
  targetDrafts.clear()
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

const member = { memberId: 'user1@test.com', role: 'MEMBER' }
const item = (id: number, availability = 1) => ({
  productStoreId: id,
  productName: `지포스 RTX 5060 ${id}`,
  category: 'GraphicsCard',
  storeName: '예시몰 A',
  productUrl: `https://shop/${id}`,
  availability,
  stale: false,
  currentPrice: 500000 as number | null,
  targetPrice: null as number | null,
  dailyStock: [null, null, null, null, null, null, null, 0, 0, 0, 100, 40, 0, 100] as (number | null)[],
})
const page = (content: unknown[], number = 0, totalPages = 1, totalElements = content.length) => ({
  content,
  number,
  totalPages,
  totalElements,
  first: number === 0,
  last: number === totalPages - 1,
})
const settings = { emailNotification: true, smsNotification: false, discordNotification: false }

function routes(extra: Routes = {}): Routes {
  return {
    'GET /api/v1/auth/me': ok(member),
    'GET /api/v1/members/me/notification-settings': ok(settings),
    'GET /api/v1/members/me/interests?page=0': ok(page([item(1), item(2, 0)])),
    ...extra,
  }
}

const calls = (fetchMock: ReturnType<typeof renderApp>, key: string) =>
  fetchMock.mock.calls.filter(([url, init]) => `${init?.method ?? 'GET'} ${url}` === key)

const row = async (id: number) => within((await screen.findByRole('link', { name: `지포스 RTX 5060 ${id}` })).closest('li')!)
const off = (id: number) => ({ name: `지포스 RTX 5060 ${id} 알림 끄기` })

describe('내 제품 화면', () => {
  it('서버가 응답하지 않으면 안내를 보여 주고, 다시 시도하면 이어서 연다', async () => {
    let down = true
    renderApp('/wishlist', routes({ 'GET /api/v1/auth/me': () => (down ? { status: 503 } : ok(member)) }))

    expect(await screen.findByRole('alert')).toHaveTextContent('서버에 연결하지 못했어요')
    expect(screen.queryByText('불러오는 중…')).not.toBeInTheDocument()

    down = false
    await userEvent.click(screen.getByRole('button', { name: '다시 시도' }))
    expect(await screen.findByRole('heading', { name: '내 정보' })).toBeInTheDocument()
  })

  it('비로그인은 로그인 화면으로 가고, 로그인하면 돌아온다', async () => {
    let loggedIn = false
    renderApp('/wishlist', routes({
      'GET /api/v1/auth/me': () => ok(loggedIn ? member : { memberId: null, role: 'GUEST' }),
      'POST /api/v1/auth/login': () => {
        loggedIn = true
        return ok(member)
      },
    }))

    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('이메일'), 'user1@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'pw')
    await userEvent.click(screen.getByRole('button', { name: '로그인' }))

    expect(await screen.findByRole('heading', { name: '내 정보' })).toBeInTheDocument()
  })

  it('제품마다 판매처, 14일 재고 띠, 재고, 가격을 보여 준다', async () => {
    renderApp('/wishlist', routes())

    const first = await row(1)
    expect(first.getByRole('link', { name: '지포스 RTX 5060 1' })).toHaveAttribute('href', '/product-stores/1')
    expect(first.getByText('예시몰 A')).toBeInTheDocument()
    expect(first.getByRole('img', { name: '기록이 있는 7일 중 3일 재고 있음, 지금 재고 있음' })).toBeInTheDocument()
    expect(first.getByText('₩500,000')).toBeInTheDocument()
    expect((await row(2)).getByText('품절')).toBeInTheDocument()
    expect(screen.getByRole('list', { name: '알림 받는 제품 2개' })).toBeInTheDocument()
  })

  it('목표가가 없으면 바로 알림을 끄고 목록을 다시 받는다. 키보드 위치는 목록 앞으로 간다', async () => {
    let deleted = false
    const fetchMock = renderApp('/wishlist', routes({
      'GET /api/v1/members/me/interests?page=0': () => ok(page(deleted ? [item(2, 0)] : [item(1), item(2, 0)])),
      'DELETE /api/v1/members/me/interests/1': () => {
        deleted = true
        return ok(null)
      },
    }))

    await userEvent.click(await screen.findByRole('button', off(1)))

    const heading = await screen.findByRole('heading', { name: '알림 받는 제품 1개' })
    expect(screen.queryByText('지포스 RTX 5060 1')).not.toBeInTheDocument()
    expect(calls(fetchMock, 'DELETE /api/v1/members/me/interests/1')).toHaveLength(1)
    expect(await screen.findByText('알림을 껐어요. 다시 잘게요')).toBeInTheDocument()
    expect(heading).toHaveFocus()
  })

  it('목표가가 있으면 함께 지워진다고 묻고, 취소하면 그대로 둔다', async () => {
    const fetchMock = renderApp('/wishlist', routes({
      'GET /api/v1/members/me/interests?page=0': ok(page([{ ...item(1), targetPrice: 450000 }])),
      'DELETE /api/v1/members/me/interests/1': ok(null),
    }))

    const button = await screen.findByRole('button', off(1))
    await userEvent.click(button)
    const dialog = within(screen.getByRole('dialog', { name: '알림을 끌까요?' }))
    expect(dialog.getByText('정해 둔 목표가 ₩450,000도 함께 지워집니다.')).toBeInTheDocument()
    await userEvent.click(dialog.getByRole('button', { name: '취소' }))
    expect(calls(fetchMock, 'DELETE /api/v1/members/me/interests/1')).toHaveLength(0)

    await userEvent.click(button)
    await userEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: '알림 끄기' }))
    await vi.waitFor(() => expect(calls(fetchMock, 'DELETE /api/v1/members/me/interests/1')).toHaveLength(1))
  })

  it('다른 곳에서 이미 해제된 제품이면 알리고 줄을 없앤다', async () => {
    let gone = false
    renderApp('/wishlist', routes({
      'GET /api/v1/members/me/interests?page=0': () => ok(page(gone ? [item(2)] : [item(1), item(2)])),
      'DELETE /api/v1/members/me/interests/1': () => {
        gone = true
        return fail(404, 'ERR-021', '관심 제품을 찾을 수 없습니다.')
      },
    }))

    await userEvent.click(await screen.findByRole('button', off(1)))
    expect(await screen.findByText('관심 제품을 찾을 수 없습니다.')).toBeInTheDocument()
    expect(await screen.findByRole('heading', { name: '알림 받는 제품 1개' })).toBeInTheDocument()
  })

  it('없으면 제품 화면으로 안내한다', async () => {
    renderApp('/wishlist', routes({ 'GET /api/v1/members/me/interests?page=0': ok(page([], 0, 0)) }))

    expect(await screen.findByText(/알림 받는 제품이 없습니다/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '제품 보기' })).toHaveAttribute('href', '/products')
  })

  it('페이지를 넘기면 그 페이지를 요청하고, 마지막 항목을 지우면 앞 페이지로', async () => {
    let secondEmpty = false
    const fetchMock = renderApp('/wishlist', routes({
      'GET /api/v1/members/me/interests?page=0': ok(page([item(1)], 0, 2, 11)),
      'GET /api/v1/members/me/interests?page=1': () => ok(secondEmpty ? page([], 1, 1, 10) : page([item(11)], 1, 2, 11)),
      'DELETE /api/v1/members/me/interests/11': () => {
        secondEmpty = true
        return ok(null)
      },
    }))

    await userEvent.click(await screen.findByRole('button', { name: '2' }))
    expect(await screen.findByText('지포스 RTX 5060 11')).toBeInTheDocument()
    expect(calls(fetchMock, 'GET /api/v1/members/me/interests?page=1').length).toBeGreaterThan(0)

    await userEvent.click(screen.getByRole('button', off(11)))
    expect(await screen.findByText('지포스 RTX 5060 1')).toBeInTheDocument()
  })
})

describe('목표가 (#162, #263)', () => {
  const put = 'PUT /api/v1/members/me/interests/1/target-price'
  /** 저장한 목표가를 기억하는 서버. 상품 1은 첫 쪽, 11은 둘째 쪽에 있다 */
  function server(extra: Routes = {}) {
    let target: number | null = null
    return renderApp('/wishlist', routes({
      'GET /api/v1/members/me/interests?page=0': () => ok(page([{ ...item(1), targetPrice: target }], 0, 2, 11)),
      'GET /api/v1/members/me/interests?page=1': ok(page([item(11)], 1, 2, 11)),
      [put]: (init?: RequestInit) => {
        target = JSON.parse(String(init?.body)).targetPrice
        return ok(null)
      },
      ...extra,
    }))
  }
  const sent = (fetchMock: ReturnType<typeof renderApp>) => calls(fetchMock, put).map(([, init]) => JSON.parse(String(init?.body)).targetPrice)
  const input = () => screen.findByRole('textbox', { name: '목표가' })
  const saveButton = async () => within((await input()).closest('form')!).getByText('저장')

  it('값을 바꿔야 저장 버튼이 보이고, 저장하면 다시 숨는다. 비우고 저장하면 꺼진다', async () => {
    const fetchMock = server()

    expect(await saveButton()).toHaveClass('invisible')
    await userEvent.type(await input(), '450000')
    expect(await input()).toHaveValue('450,000')
    expect(await saveButton()).not.toHaveClass('invisible')
    await userEvent.dblClick(await saveButton()) // 두 번 눌러도 한 번만 보낸다
    expect(await screen.findByText('목표가를 저장했습니다.')).toBeInTheDocument()
    expect(await saveButton()).toHaveClass('invisible')
    expect(await input()).toHaveValue('450,000')

    await userEvent.clear(await input())
    await userEvent.click(await saveButton())
    expect(await screen.findByText(/목표가를 지웠습니다/)).toBeInTheDocument()
    expect(await saveButton()).toHaveClass('invisible')
    expect(sent(fetchMock)).toEqual([450000, null])
  })

  it('Enter로 저장하고, 바꾸지 않았으면 아무것도 보내지 않는다', async () => {
    const fetchMock = server()

    await userEvent.type(await input(), '{Enter}')
    expect(sent(fetchMock)).toEqual([])
    await userEvent.type(await input(), '450000{Enter}')
    expect(await screen.findByText('목표가를 저장했습니다.')).toBeInTheDocument()
    expect(await input()).toHaveFocus()
    expect(sent(fetchMock)).toEqual([450000])
  })

  it('저장하지 않은 값은 쪽을 넘기거나 탭을 옮겨도 남고, 저절로 저장되지 않는다', async () => {
    const fetchMock = server({ 'GET /api/v1/members/me/boards?page=0': ok(page([])) })

    await userEvent.type(await input(), '450000')
    await userEvent.click(screen.getByRole('button', { name: '2' }))
    await row(11)
    await userEvent.click(screen.getByRole('button', { name: '1' }))
    await row(1)
    expect(await input()).toHaveValue('450,000')

    await userEvent.click(screen.getByRole('link', { name: '내 글' }))
    await screen.findByText('아직 쓴 글이 없습니다.')
    await userEvent.click(screen.getByRole('link', { name: '내 제품' }))
    expect(await input()).toHaveValue('450,000')
    expect(await saveButton()).not.toHaveClass('invisible')
    expect(sent(fetchMock)).toEqual([])
  })

  it('저장하지 않은 값이 있으면 탭을 닫거나 새로고침할 때 브라우저가 묻는다', async () => {
    server()
    const asks = () => !window.dispatchEvent(new Event('beforeunload', { cancelable: true }))

    await input()
    expect(asks()).toBe(false)
    await userEvent.type(await input(), '4')
    expect(asks()).toBe(true)
    await userEvent.clear(await input()) // 처음 값으로 되돌렸다
    expect(asks()).toBe(false)
  })

  it('저장하지 않은 값이 있을 때 알림을 끄면 먼저 묻는다', async () => {
    server()
    await userEvent.type(await input(), '450000')
    await userEvent.click(screen.getByRole('button', off(1)))
    expect(screen.getByText('저장하지 않은 목표가도 함께 지워집니다.')).toBeInTheDocument()
  })

  it('지금 가격보다 낮지 않으면 서버 안내를 보여 주고 쓴 값을 둔다', async () => {
    server({ [put]: fail(400, 'ERR-001', '지금 가격(500,000원)보다 낮은 금액을 입력해 주세요.') })

    await userEvent.type(await input(), '600000')
    await userEvent.click(await saveButton())
    expect(await screen.findByRole('alert')).toHaveTextContent('지금 가격(500,000원)보다 낮은')
    expect(await input()).toHaveValue('600,000')
    expect(await input()).toBeInvalid()
  })
})

describe('알림 채널 설정', () => {
  it('저장된 설정을 보여 주고, 바꿔서 저장하면 전체를 PUT한다', async () => {
    const fetchMock = renderApp('/wishlist', routes({ 'PUT /api/v1/members/me/notification-settings': ok(null) }))

    const email = await screen.findByRole('checkbox', { name: /^이메일/ })
    const sms = screen.getByRole('checkbox', { name: /^문자/ })
    await vi.waitFor(() => expect(email).toBeChecked())
    expect(sms).not.toBeChecked()

    await userEvent.click(sms)
    await userEvent.click(screen.getByRole('button', { name: '저장' }))

    expect(await screen.findByText('알림 받을 곳을 저장했습니다.')).toBeInTheDocument()
    const [, init] = calls(fetchMock, 'PUT /api/v1/members/me/notification-settings')[0]
    expect(JSON.parse(String(init?.body))).toEqual({ emailNotification: true, smsNotification: true, discordNotification: false })
  })
})

describe('알림 채널 안내 (#213)', () => {
  const channelForm = async () => within((await screen.findByRole('heading', { name: '어디로 알려 드릴까요?' })).parentElement!)

  it('배포된 사이트는 문자를 보내지 않아 문자를 고를 수 없다', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/wishlist', routes())
    const form = await channelForm()
    expect(await form.findByRole('checkbox', { name: /^이메일/ })).toBeInTheDocument()
    expect(form.getByRole('checkbox', { name: /^디스코드/ })).toBeInTheDocument()
    expect(form.queryByRole('checkbox', { name: /^문자/ })).not.toBeInTheDocument()
  })

  it('개발 화면에는 문자가 있다', async () => {
    renderApp('/wishlist', routes())
    const form = await channelForm()
    expect(await form.findByRole('checkbox', { name: /^문자/ })).toBeInTheDocument()
  })

  it('디스코드 DM을 받는 조건과 계정 연결 화면을 알려 준다', async () => {
    renderApp('/wishlist', routes())
    const form = await channelForm()
    expect(await form.findByText(/StockRadar 봇과 같은 디스코드 서버/)).toBeInTheDocument()
    expect(form.getByRole('link', { name: '회원 정보' })).toHaveAttribute('href', '/profile')
  })
})

describe('체험 서버 안내 (#195)', () => {
  const notice = /한 번 알린 뒤 자동으로 해제됩니다/

  it('배포된 사이트에서는 체험 제품이 자동으로 해제된다고 알려 준다', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/wishlist', routes())
    expect(await screen.findByText(notice)).toBeInTheDocument()
  })

  it('개발 화면에는 안내가 없다', async () => {
    renderApp('/wishlist', routes())
    expect(await screen.findByRole('heading', { name: '내 정보' })).toBeInTheDocument()
    expect(screen.queryByText(notice)).not.toBeInTheDocument()
  })
})
