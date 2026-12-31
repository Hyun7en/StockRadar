import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { useNavigate } from 'react-router'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

/** 브라우저의 뒤로 가기 */
function Back() {
  const navigate = useNavigate()
  return (
    <button type="button" onClick={() => navigate(-1)}>
      뒤로 가기
    </button>
  )
}

afterEach(() => vi.unstubAllGlobals())

const asMember: Routes = { 'GET /api/v1/auth/me': ok({ memberId: 'user1@test.com', role: 'MEMBER' }) }

async function writeInquiry() {
  await userEvent.selectOptions(await screen.findByLabelText('분류'), '기타')
  await userEvent.type(screen.getByLabelText('제목'), '쓰던 제목')
  await userEvent.type(screen.getByLabelText('내용'), '쓰던 내용')
  await userEvent.click(screen.getByRole('button', { name: '문의하기' }))
}

describe('폼을 쓰다 로그인이 끝났을 때 (#226)', () => {
  it('화면을 옮기지 않고 새 탭에서 로그인하라고 알리며, 쓰던 내용은 그대로다', async () => {
    // Security는 401을 본문 없이 보낸다
    renderApp('/inquiry/new', { ...asMember, 'POST /api/v1/inquiries': { status: 401 } })

    await writeInquiry()

    const banner = await screen.findByRole('status', { name: '로그인 필요' })
    expect(within(banner).getByRole('link', { name: '새 탭에서 로그인' })).toHaveAttribute('href', '/login')
    expect(within(banner).getByRole('link', { name: '새 탭에서 로그인' })).toHaveAttribute('target', '_blank')
    expect(screen.getByRole('alert')).toHaveTextContent('로그인이 필요합니다.')
    expect(screen.queryByText(/요청 실패/)).not.toBeInTheDocument()
    expect(screen.getByLabelText('제목')).toHaveValue('쓰던 제목')
    expect(screen.getByLabelText('내용')).toHaveValue('쓰던 내용')
  })

  it('로그인한 뒤 다시 저장하면 안내가 사라진다', async () => {
    let loggedIn = false
    renderApp('/inquiry/new', {
      ...asMember,
      'POST /api/v1/inquiries': () => (loggedIn ? { status: 201, body: { success: true, data: { inquiryId: 3 } } } : { status: 401 }),
    })

    await writeInquiry()
    await screen.findByRole('status', { name: '로그인 필요' })

    loggedIn = true
    await userEvent.click(screen.getByRole('button', { name: '문의하기' }))

    expect(await screen.findByText('문의를 잘 받았어요')).toBeInTheDocument()
    expect(screen.queryByRole('status', { name: '로그인 필요' })).not.toBeInTheDocument()
  })

  it('닫을 수 있고, 같은 화면에서 다시 401이 나면 다시 보인다', async () => {
    renderApp('/inquiry/new', { ...asMember, 'POST /api/v1/inquiries': { status: 401 } })

    await writeInquiry()
    await userEvent.click(within(await screen.findByRole('status', { name: '로그인 필요' })).getByRole('button', { name: '닫기' }))
    expect(screen.queryByRole('status', { name: '로그인 필요' })).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: '문의하기' }))
    expect(await screen.findByRole('status', { name: '로그인 필요' })).toBeInTheDocument()
  })

  it('다른 화면으로 옮기면 사라지고, 되돌아와도 다시 나오지 않는다', async () => {
    const emptyPage = { content: [], number: 0, size: 10, totalElements: 0, totalPages: 0, first: true, last: true }
    renderApp('/boards/new', { ...asMember, 'POST /api/v1/boards': { status: 401 }, 'GET /api/v1/boards?page=0': ok(emptyPage) }, <Back />)

    await userEvent.type(await screen.findByLabelText('제목'), '쓰던 제목')
    await userEvent.type(screen.getByLabelText('내용'), '쓰던 내용')
    await userEvent.click(screen.getByRole('button', { name: '올리기' }))
    await screen.findByRole('status', { name: '로그인 필요' })

    // 쓰던 내용은 글쓰기 화면과 함께 사라졌으니 목록에서 "그대로 있다"고 하면 안 된다
    await userEvent.click(screen.getByRole('link', { name: '커뮤니티' }))
    expect(await screen.findByRole('heading', { name: '커뮤니티' })).toBeInTheDocument()
    expect(screen.queryByRole('status', { name: '로그인 필요' })).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: '뒤로 가기' }))
    expect(await screen.findByLabelText('제목')).toHaveValue('')
    expect(screen.queryByRole('status', { name: '로그인 필요' })).not.toBeInTheDocument()
  })

  it('상품 화면의 알림 받기가 401이라 로그인 화면으로 갔다가 돌아와도 나오지 않는다', async () => {
    renderApp(
      '/products/rtx5060',
      {
        ...asMember,
        'GET /api/v1/product-models': ok([{ slug: 'rtx5060', displayName: 'RTX 5060' }]),
        'GET /api/v1/products?model=rtx5060': ok([
          { product: { productStoreId: 11, productId: 1, productName: '지포스 RTX 5060 A', availability: 1, price: 450000, lastUpdated: '2026-12-19T12:15:00', stale: false, productUrl: 'https://shop/11', storeName: '컴퓨존' }, restockedAt: null, dailyStock: [], lowestIn90Days: false },
        ]),
        'POST /api/v1/members/me/interests': { status: 401 },
      },
      <Back />,
    )

    await userEvent.click(await screen.findByRole('button', { name: '컴퓨존 알림 받기' }))
    expect(await screen.findByRole('heading', { name: '로그인' })).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: '뒤로 가기' }))
    expect(await screen.findByRole('button', { name: '컴퓨존 알림 받기' })).toBeInTheDocument()
    expect(screen.queryByRole('status', { name: '로그인 필요' })).not.toBeInTheDocument()
  })

  it('로그인 실패(아이디·비밀번호 틀림)에는 나오지 않는다', async () => {
    renderApp('/login', {
      'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }),
      'POST /api/v1/auth/login': fail(401, 'ERR-027', '아이디 또는 비밀번호가 올바르지 않습니다.'),
    })

    await userEvent.type(await screen.findByLabelText('이메일'), 'user1@test.com')
    await userEvent.type(screen.getByLabelText('비밀번호'), 'bad')
    await userEvent.click(screen.getByRole('button', { name: '로그인' }))

    expect(await screen.findByRole('alert')).toHaveTextContent('아이디 또는 비밀번호가 올바르지 않습니다.')
    expect(screen.queryByRole('status', { name: '로그인 필요' })).not.toBeInTheDocument()
  })
})
