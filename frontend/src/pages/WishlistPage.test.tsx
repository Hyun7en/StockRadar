import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

afterEach(() => {
  vi.unstubAllGlobals()
  vi.unstubAllEnvs()
})

const member = { memberId: 'user1@test.com', role: 'MEMBER' }
const item = (id: number, availability = 1, category = 'GraphicsCard') => ({
  productStoreId: id,
  productName: `지포스 RTX 5060 ${id}`,
  category,
  productUrl: `https://shop/${id}`,
  availability,
  stale: false,
  currentPrice: 500000 as number | null,
  targetPrice: null as number | null,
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

describe('관심상품 화면', () => {
  it('서버가 응답하지 않으면 안내를 보여 주고, 다시 시도하면 이어서 연다', async () => {
    let down = true
    renderApp('/wishlist', routes({ 'GET /api/v1/auth/me': () => (down ? { status: 503 } : ok(member)) }))

    expect(await screen.findByRole('alert')).toHaveTextContent('서버에 연결하지 못했습니다')
    expect(screen.queryByText('불러오는 중…')).not.toBeInTheDocument()

    down = false
    await userEvent.click(screen.getByRole('button', { name: '다시 시도' }))
    expect(await screen.findByRole('heading', { name: '관심상품' })).toBeInTheDocument()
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

    expect(await screen.findByRole('heading', { name: '관심상품' })).toBeInTheDocument()
  })

  it('목록과 재고 상태를 보여 준다', async () => {
    renderApp('/wishlist', routes())

    const rows = within(await screen.findByRole('table')).getAllByRole('row')
    expect(rows).toHaveLength(3)
    expect(within(rows[1]).getByRole('link', { name: '지포스 RTX 5060 1' })).toHaveAttribute('href', '/product-stores/1')
    expect(within(rows[1]).getByText('재고 있음')).toBeInTheDocument()
    expect(within(rows[2]).getByText('품절')).toBeInTheDocument()
    expect(screen.getByText('내 관심상품 2개')).toBeInTheDocument()
  })

  it('분류는 한글 이름으로, 모르는 분류는 받은 값 그대로 보여 준다 (#123)', async () => {
    renderApp('/wishlist', routes({
      'GET /api/v1/members/me/interests?page=0': ok(page([item(1), item(2, 1, 'Cpu')])),
    }))

    const rows = within(await screen.findByRole('table')).getAllByRole('row')
    expect(within(rows[1]).getByText('그래픽카드')).toBeInTheDocument()
    expect(within(rows[2]).getByText('Cpu')).toBeInTheDocument()
  })

  it('삭제하면 그 상품을 지우고 목록을 다시 받는다', async () => {
    let deleted = false
    const fetchMock = renderApp('/wishlist', routes({
      'GET /api/v1/members/me/interests?page=0': () => ok(page(deleted ? [item(2, 0)] : [item(1), item(2, 0)])),
      'DELETE /api/v1/members/me/interests/1': () => {
        deleted = true
        return ok(null)
      },
    }))

    const rows = within(await screen.findByRole('table')).getAllByRole('row')
    await userEvent.click(within(rows[1]).getByRole('button', { name: '삭제' }))

    expect(await screen.findByText('내 관심상품 1개')).toBeInTheDocument()
    expect(screen.queryByText('지포스 RTX 5060 1')).not.toBeInTheDocument()
    expect(calls(fetchMock, 'DELETE /api/v1/members/me/interests/1')).toHaveLength(1)
  })

  it('목표가를 정하면 저장하고 목록에 보여 주고, 끌 수 있다 (#162)', async () => {
    let target: number | null = null
    const fetchMock = renderApp('/wishlist', routes({
      'GET /api/v1/members/me/interests?page=0': () => ok(page([{ ...item(1), targetPrice: target }])),
      'PUT /api/v1/members/me/interests/1/target-price': (init?: RequestInit) => {
        target = JSON.parse(String(init?.body)).targetPrice
        return ok(null)
      },
    }))

    await userEvent.click(await screen.findByRole('button', { name: '목표가 설정' }))
    const input = screen.getByLabelText(/목표가/)
    await userEvent.type(input, '450000')
    expect(input).toHaveValue('450,000')
    await userEvent.click(screen.getByRole('button', { name: '저장' }))

    await userEvent.click(await screen.findByRole('button', { name: '목표가 ₩450,000' }))
    await userEvent.click(screen.getByRole('button', { name: '목표가 끄기' }))
    expect(await screen.findByRole('button', { name: '목표가 설정' })).toBeInTheDocument()
    expect(calls(fetchMock, 'PUT /api/v1/members/me/interests/1/target-price').map(([, init]) => JSON.parse(String(init?.body))))
      .toEqual([{ targetPrice: 450000 }, { targetPrice: null }])
  })

  it('지금 가격보다 낮지 않으면 서버 안내를 보여 주고 입력칸을 닫지 않는다 (#162)', async () => {
    renderApp('/wishlist', routes({
      'GET /api/v1/members/me/interests?page=0': ok(page([item(1)])),
      'PUT /api/v1/members/me/interests/1/target-price': fail(400, 'ERR-001', '지금 가격(500,000원)보다 낮은 금액을 입력해 주세요.'),
    }))

    await userEvent.click(await screen.findByRole('button', { name: '목표가 설정' }))
    await userEvent.type(screen.getByLabelText(/목표가/), '600000')
    await userEvent.click(screen.getByRole('button', { name: '저장' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('지금 가격(500,000원)보다 낮은')
    expect(screen.getByLabelText(/목표가/)).toHaveValue('600,000')
  })

  it('없으면 상품 화면으로 안내한다', async () => {
    renderApp('/wishlist', routes({ 'GET /api/v1/members/me/interests?page=0': ok(page([], 0, 0)) }))

    expect(await screen.findByText(/관심상품이 없습니다/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: '상품 화면' })).toHaveAttribute('href', '/products')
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

    await userEvent.click(screen.getByRole('button', { name: '삭제' }))
    expect(await screen.findByText('지포스 RTX 5060 1')).toBeInTheDocument()
  })
})

describe('알림 채널 설정', () => {
  it('저장된 설정을 보여 주고, 바꿔서 저장하면 전체를 PUT한다', async () => {
    const fetchMock = renderApp('/wishlist', routes({ 'PUT /api/v1/members/me/notification-settings': ok(null) }))

    const email = await screen.findByRole('checkbox', { name: '이메일' })
    const sms = screen.getByRole('checkbox', { name: 'SMS' })
    expect(email).toBeChecked()
    expect(sms).not.toBeChecked()

    await userEvent.click(sms)
    await userEvent.click(screen.getByRole('button', { name: '설정 저장' }))

    expect(await screen.findByText('저장했습니다.')).toBeInTheDocument()
    const [, init] = calls(fetchMock, 'PUT /api/v1/members/me/notification-settings')[0]
    expect(JSON.parse(String(init?.body))).toEqual({ emailNotification: true, smsNotification: true, discordNotification: false })
  })
})

describe('알림 채널 안내 (#213)', () => {
  const channelForm = async () => within((await screen.findByRole('heading', { name: '알림 받을 채널' })).parentElement!)

  it('배포된 사이트는 문자를 보내지 않아 SMS를 고를 수 없다', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/wishlist', routes())
    const form = await channelForm()
    expect(await form.findByRole('checkbox', { name: '이메일' })).toBeInTheDocument()
    expect(form.getByRole('checkbox', { name: 'Discord' })).toBeInTheDocument()
    expect(form.queryByRole('checkbox', { name: 'SMS' })).not.toBeInTheDocument()
  })

  it('개발 화면에는 SMS가 있다', async () => {
    renderApp('/wishlist', routes())
    const form = await channelForm()
    expect(await form.findByRole('checkbox', { name: 'SMS' })).toBeInTheDocument()
  })

  it('디스코드 DM을 받는 조건과 계정 연결 화면을 알려 준다', async () => {
    renderApp('/wishlist', routes())
    const form = await channelForm()
    expect(await form.findByText(/StockRadar 봇과 같은 디스코드 서버/)).toBeInTheDocument()
    expect(form.getByRole('link', { name: '내 정보' })).toHaveAttribute('href', '/profile')
  })
})

describe('체험 서버 안내 (#195)', () => {
  const notice = /한 번 알린 뒤 자동으로 해제됩니다/

  it('배포된 사이트에서는 체험 상품이 자동으로 해제된다고 알려 준다', async () => {
    vi.stubEnv('PROD', true)
    renderApp('/wishlist', routes())
    expect(await screen.findByText(notice)).toBeInTheDocument()
  })

  it('개발 화면에는 안내가 없다', async () => {
    renderApp('/wishlist', routes())
    expect(await screen.findByRole('heading', { name: '관심상품' })).toBeInTheDocument()
    expect(screen.queryByText(notice)).not.toBeInTheDocument()
  })
})
