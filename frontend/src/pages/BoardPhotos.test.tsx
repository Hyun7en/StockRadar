import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { shrinkPhoto } from '../photo'
import { fail, ok, renderApp, type Routes } from '../test/renderApp'

vi.mock('../photo', () => ({ shrinkPhoto: vi.fn() }))
const shrink = vi.mocked(shrinkPhoto)

const image = (id: string, width = 1600, height = 1200) => ({ imageId: id, width, height })
const board = (extra: object = {}) => ({
  boardId: 1,
  boardTitle: '글 1',
  content: '본문 1',
  category: 'FREE',
  model: null,
  viewCount: 3,
  commentCount: 0,
  likeCount: 0,
  liked: false,
  createdAt: '2026-12-02T10:15:30',
  updatedAt: null,
  nickname: '작성자',
  mine: true,
  guest: false,
  images: [],
  ...extra,
})
const asMember: Routes = {
  'GET /api/v1/auth/me': ok({ memberId: 'user1@test.com', role: 'MEMBER' }),
  'GET /api/v1/members/me': ok({ memberId: 'user1@test.com', nickname: '나', memberPhone: null, linkedProviders: [], hasPassword: true }),
  'GET /api/v1/product-models': ok([]),
}
const UPLOAD = 'POST /api/v1/images'
const CREATE = 'POST /api/v1/boards'
const UPDATE = 'PUT /api/v1/boards/1'

type FetchMock = ReturnType<typeof renderApp>
const calls = (fetchMock: FetchMock, key: string) => fetchMock.mock.calls.filter(([url, init]) => `${init?.method ?? 'GET'} ${url}` === key)
const sent = (fetchMock: FetchMock, key: string) => JSON.parse(calls(fetchMock, key).at(-1)![1]!.body as string)
/** 올릴 때마다 a1, a2, … 번호를 준다 */
const uploads = () => {
  let n = 0
  return { [UPLOAD]: () => ok(image(`a${++n}`)) }
}
const files = (...names: string[]) => names.map((name) => new File([name], name, { type: 'image/jpeg' }))
const pick = async (...names: string[]) => userEvent.upload(await screen.findByLabelText('사진 파일'), files(...names))
const group = (count: number) => screen.findByRole('group', { name: `사진 ${count}/4` })
const write = async () => {
  await userEvent.type(await screen.findByLabelText('제목'), '새 글')
  await userEvent.type(screen.getByLabelText('내용'), '내용')
}
const submit = (name = '올리기') => screen.getByRole('button', { name })

const revoke = vi.fn()
beforeEach(() => {
  let n = 0
  Object.assign(URL, { createObjectURL: () => `blob:${++n}`, revokeObjectURL: revoke })
  revoke.mockClear()
  shrink.mockReset()
  shrink.mockImplementation((file) => Promise.resolve(file))
})
afterEach(() => vi.unstubAllGlobals())

describe('글쓰기의 사진 (#277)', () => {
  it('고르면 하나씩 올리고, 글을 쓸 때 넣은 순서대로 번호를 보낸다. 파일 이름은 보내지 않는다', async () => {
    const fetchMock = renderApp('/boards/new', { ...asMember, ...uploads(), [CREATE]: ok({ boardId: 1 }), 'GET /api/v1/boards/1': ok(board()) })
    await write()
    expect(await group(0)).toBeInTheDocument()
    await pick('우리집.jpg', 'b.jpg')

    await waitFor(() => expect(submit()).toBeEnabled())
    expect((await group(2)).querySelectorAll('img')).toHaveLength(2)
    expect(calls(fetchMock, UPLOAD)).toHaveLength(2)
    const [, init] = calls(fetchMock, UPLOAD)[0]
    expect(((init!.body as FormData).get('file') as File).name).toBe('photo.jpg')
    expect(new Headers(init!.headers).has('Content-Type')).toBe(false)

    await userEvent.click(submit())
    await waitFor(() => expect(sent(fetchMock, CREATE).imageIds).toEqual(['a1', 'a2']))
  })

  it('사진 없이 쓰면 빈 목록을 보낸다', async () => {
    const fetchMock = renderApp('/boards/new', { ...asMember, [CREATE]: ok({ boardId: 1 }), 'GET /api/v1/boards/1': ok(board()) })
    await write()
    await userEvent.click(submit())
    await waitFor(() => expect(sent(fetchMock, CREATE).imageIds).toEqual([]))
  })

  it('네 장까지다. 많이 고르면 앞에서부터 넣고 몇 장을 뺐는지 알리고, 네 장이면 사진 넣기가 사라진다', async () => {
    const fetchMock = renderApp('/boards/new', { ...asMember, ...uploads() })
    await pick('a.jpg')
    await pick('b.jpg', 'c.jpg', 'd.jpg', 'e.jpg', 'f.jpg')

    expect(await screen.findByText('사진은 4장까지 넣을 수 있어 2장을 뺐습니다.')).toBeInTheDocument()
    await waitFor(() => expect(submit()).toBeEnabled())
    expect(await group(4)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: '사진 넣기' })).not.toBeInTheDocument()
    expect(shrink.mock.calls.map(([file]) => (file as File).name)).toEqual(['a.jpg', 'b.jpg', 'c.jpg', 'd.jpg'])
    expect(calls(fetchMock, UPLOAD)).toHaveLength(4)
  })

  it('못 여는 파일은 이름과 함께 알리고 나머지는 계속 올린다', async () => {
    shrink.mockImplementation((file) => ((file as File).name === 'IMG_1.HEIC' ? Promise.reject(new Error()) : Promise.resolve(file)))
    renderApp('/boards/new', { ...asMember, ...uploads() })
    await pick('IMG_1.HEIC', 'b.jpg')

    expect(await screen.findByRole('alert')).toHaveTextContent('IMG_1.HEIC: 이 브라우저에서 열 수 없는 사진입니다. JPEG나 PNG로 바꿔 주세요.')
    await waitFor(() => expect(submit()).toBeEnabled())
    expect(await group(1)).toBeInTheDocument()
  })

  it('실패하면 이유를 보이고 저장을 막는다. 스스로 다시 올리지 않고, 다시 올리기를 누르면 올린다', async () => {
    let broken = true
    const fetchMock = renderApp('/boards/new', {
      ...asMember,
      [UPLOAD]: () => (broken ? fail(507, 'ERR-050', '사진을 저장할 공간이 가득 찼습니다.') : ok(image('a1'))),
      [CREATE]: ok({ boardId: 1 }),
      'GET /api/v1/boards/1': ok(board()),
    })
    await write()
    await pick('a.jpg')

    expect(await screen.findByRole('alert')).toHaveTextContent('1번 사진을 올리지 못했습니다. 사진을 저장할 공간이 가득 찼습니다.')
    expect(submit()).toBeDisabled()
    expect(submit()).toHaveAccessibleDescription('올리지 못한 사진을 다시 올리거나 빼 주세요.')
    expect(calls(fetchMock, UPLOAD)).toHaveLength(1)

    broken = false
    await userEvent.click(screen.getByRole('button', { name: '사진 1 다시 올리기' }))
    await waitFor(() => expect(submit()).toBeEnabled())
    expect(document.body).not.toHaveFocus()
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    expect(shrink).toHaveBeenCalledTimes(1)
    await userEvent.click(submit())
    await waitFor(() => expect(sent(fetchMock, CREATE).imageIds).toEqual(['a1']))
  })

  it('올리는 동안에는 저장할 수 없고 이유가 보인다. 빼면 바로 저장할 수 있고 그 사진은 보내지 않는다', async () => {
    let finish = () => {}
    shrink.mockImplementation((file) => new Promise((resolve) => (finish = () => resolve(file))))
    const fetchMock = renderApp('/boards/new', { ...asMember, ...uploads(), [CREATE]: ok({ boardId: 1 }), 'GET /api/v1/boards/1': ok(board()) })
    await write()
    await pick('a.jpg')

    expect(await screen.findByText('올리는 중…')).toBeInTheDocument()
    expect(submit()).toBeDisabled()
    expect(submit()).toHaveAccessibleDescription('사진을 다 올리면 저장할 수 있습니다.')
    fireEvent.submit(submit().closest('form')!) // 제목 칸의 Enter
    expect(calls(fetchMock, CREATE)).toHaveLength(0)

    await userEvent.click(screen.getByRole('button', { name: '사진 1 빼기' }))
    expect(screen.getByRole('button', { name: '사진 넣기' })).toHaveFocus()
    finish()
    await userEvent.click(submit())
    await waitFor(() => expect(sent(fetchMock, CREATE).imageIds).toEqual([]))
    expect(calls(fetchMock, UPLOAD)).toHaveLength(0)
  })

  it('빼거나 화면을 떠나면 미리보기 주소를 정리한다', async () => {
    renderApp('/boards/new', { ...asMember, ...uploads(), 'GET /api/v1/boards?page=0': ok({ content: [], number: 0, totalPages: 0, totalElements: 0 }), 'GET /api/v1/boards/popular': ok([]) })
    await pick('a.jpg', 'b.jpg')
    await waitFor(() => expect(submit()).toBeEnabled())

    await userEvent.click(screen.getByRole('button', { name: '사진 1 빼기' }))
    expect(revoke.mock.calls).toEqual([['blob:1']])
    await userEvent.click(screen.getByRole('link', { name: '취소' }))
    await waitFor(() => expect(revoke.mock.calls).toEqual([['blob:1'], ['blob:2']]))
  })

  it('로그인이 풀렸으면 로그인 안내를 보이고 쓰던 글과 사진이 남는다', async () => {
    let loggedOut = true
    renderApp('/boards/new', { ...asMember, [UPLOAD]: () => (loggedOut ? { status: 401 } : ok(image('a1'))) })
    await write()
    await pick('a.jpg')

    expect(await screen.findByRole('status', { name: '로그인 필요' })).toBeInTheDocument()
    expect(screen.getByLabelText('제목')).toHaveValue('새 글')
    loggedOut = false
    await userEvent.click(screen.getByRole('button', { name: '사진 1 다시 올리기' }))
    await waitFor(() => expect(submit()).toBeEnabled())
    expect(screen.queryByRole('status', { name: '로그인 필요' })).not.toBeInTheDocument()
  })

  it('붙일 수 없는 사진이라 글이 거절되면 이유를 보고 사진을 빼서 다시 저장한다', async () => {
    const fetchMock = renderApp('/boards/new', {
      ...asMember,
      ...uploads(),
      [CREATE]: (init) =>
        JSON.parse(init!.body as string).imageIds.length ? fail(400, 'ERR-047', '붙일 수 없는 사진이 있습니다. 사진을 빼고 다시 올려 주세요.') : ok({ boardId: 1 }),
      'GET /api/v1/boards/1': ok(board()),
    })
    await write()
    await pick('a.jpg')
    await waitFor(() => expect(submit()).toBeEnabled())
    await userEvent.click(submit())

    expect(await screen.findByRole('alert')).toHaveTextContent('붙일 수 없는 사진이 있습니다.')
    expect(screen.getByLabelText('내용')).toHaveValue('내용')
    await userEvent.click(screen.getByRole('button', { name: '사진 1 빼기' }))
    await userEvent.click(submit())
    expect(await screen.findByRole('heading', { name: '글 1' })).toBeInTheDocument()
    expect(calls(fetchMock, CREATE)).toHaveLength(2)
  })

  it('비회원에게는 사진 칸이 없고 번호도 보내지 않는다', async () => {
    const fetchMock = renderApp('/boards/new', {
      'GET /api/v1/auth/me': ok({ memberId: null, role: 'GUEST' }),
      'GET /api/v1/product-models': ok([]),
      [CREATE]: ok({ boardId: 1 }),
      'GET /api/v1/boards/1': ok(board({ guest: true, mine: false })),
    })
    expect(await screen.findByText('링크와 사진은 넣을 수 없습니다.')).toBeInTheDocument()
    expect(screen.queryByRole('group', { name: /^사진/ })).not.toBeInTheDocument()
    await write()
    await userEvent.type(screen.getByLabelText('닉네임'), '손님')
    await userEvent.type(screen.getByLabelText('글 비밀번호'), 'pw12')
    await userEvent.click(submit())
    await waitFor(() => expect(sent(fetchMock, CREATE)).not.toHaveProperty('imageIds'))
  })
})

describe('글 수정의 사진 (#277)', () => {
  const routes = (images: unknown): Routes => ({ ...asMember, ...uploads(), 'GET /api/v1/boards/1': ok(board({ images })), [UPDATE]: ok(board({ images })) })

  it('붙은 사진을 불러와 보여 주고, 뺀 것은 빼고 새 사진은 뒤에 붙여 보낸다', async () => {
    const fetchMock = renderApp('/boards/1/edit', routes([image('x'), image('y'), image('z')]))
    const photos = await group(3)
    expect(within(photos).getAllByRole('img').map((img) => img.getAttribute('src'))).toEqual(['/api/v1/images/x', '/api/v1/images/y', '/api/v1/images/z'])

    await userEvent.click(screen.getByRole('button', { name: '사진 2 빼기' }))
    await pick('new.jpg')
    await waitFor(() => expect(submit('저장')).toBeEnabled())
    await userEvent.click(submit('저장'))
    await waitFor(() => expect(sent(fetchMock, UPDATE).imageIds).toEqual(['x', 'z', 'a1']))
  })

  it('사진을 건드리지 않고 저장하면 그대로 보낸다', async () => {
    const fetchMock = renderApp('/boards/1/edit', routes([image('x'), image('y')]))
    await group(2)
    await userEvent.click(submit('저장'))
    await waitFor(() => expect(sent(fetchMock, UPDATE).imageIds).toEqual(['x', 'y']))
  })

  it('사진 목록을 받지 못한 글이면 칸을 두지 않고 번호도 보내지 않아 붙은 사진이 떨어지지 않는다', async () => {
    const fetchMock = renderApp('/boards/1/edit', routes(null))
    await screen.findByLabelText('제목')
    expect(screen.queryByRole('group', { name: /^사진/ })).not.toBeInTheDocument()
    await userEvent.click(submit('저장'))
    await waitFor(() => expect(sent(fetchMock, UPDATE)).not.toHaveProperty('imageIds'))
  })
})

describe('글 상세의 사진 (#277)', () => {
  it('한 장이면 자리를 먼저 잡는다', async () => {
    renderApp('/boards/1', { ...asMember, 'GET /api/v1/boards/1': ok(board({ images: [image('x', 800, 600)] })) })
    expect(await screen.findByRole('link', { name: '사진 1/1 새 탭에서 크게 보기' })).toHaveStyle({ aspectRatio: '800 / 600' })
  })

  it('여러 장이면 순서대로 새 탭 링크로 보여 준다. 못 불러온 사진은 글로 알린다', async () => {
    renderApp('/boards/1', { ...asMember, 'GET /api/v1/boards/1': ok(board({ images: [image('x', 800, 600), image('y'), image('z')] })) })

    const links = await screen.findAllByRole('link', { name: /^사진 \d\/3 새 탭에서 크게 보기$/ })
    expect(links.map((link) => link.getAttribute('href'))).toEqual(['/api/v1/images/x', '/api/v1/images/y', '/api/v1/images/z'])
    expect(links[0]).toHaveAttribute('target', '_blank')
    expect(screen.getByAltText('사진 1/3')).not.toHaveAttribute('loading')
    expect(screen.getByAltText('사진 3/3')).toHaveAttribute('loading', 'lazy')

    fireEvent.error(screen.getByAltText('사진 2/3'))
    expect(within(links[1]).getByText('사진을 불러오지 못했습니다')).toBeInTheDocument()
    expect(screen.getAllByRole('img', { name: /^사진/ })).toHaveLength(2)
  })
})
