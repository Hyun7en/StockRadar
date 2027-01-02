import type { Page } from '@playwright/test'
import { admin, expect, login, member, product, test } from './fixtures.ts'

/** 모델별 목록에서 테스트 제품의 카드 */
const listRow = (page: Page) => page.getByRole('list', { name: '제품' }).getByRole('listitem').filter({ hasText: product })
/** 삭제 버튼을 누른 뒤의 확인 창: 비밀번호 → "정말 지울까요?" → 지우기 (#261) */
async function confirmDelete(page: Page, what: '글' | '댓글' | '답글', password: string) {
  const ask = page.getByRole('dialog', { name: `${what} 삭제`, exact: true })
  await ask.getByLabel('비밀번호', { exact: true }).fill(password)
  await ask.getByRole('button', { name: '다음' }).click()
  const sure = page.getByRole('dialog', { name: '정말 지울까요?' })
  await expect(sure.getByRole('button', { name: '취소' })).toBeFocused()
  await sure.getByRole('button', { name: '지우기' }).click()
  await expect(sure).toHaveCount(0)
}
/** 헤더의 제품을 눌러 펼친 목록에서 고른다 (#388) */
async function openProductMenu(page: Page, name: string) {
  const menu = page.getByRole('navigation', { name: '메뉴' })
  await menu.getByRole('button', { name: '제품' }).click()
  await menu.getByRole('link', { name, exact: true }).click()
}
const modelLink = (page: Page) => page.getByRole('navigation', { name: '모델' }).getByRole('link', { name: /^RTX 5070 (₩|품절)/ })

test('제품 목록에서 모델을 골라 재고와 가격 그래프를 본다', async ({ page }) => {
  await page.goto('/')
  await openProductMenu(page, '그래픽카드')
  // 첫 모델이 열리고, 모델을 골라 바꾼다 (#249)
  await expect(page).toHaveURL(/\/products\/.+/)
  await modelLink(page).click()
  await expect(page).toHaveURL(/\/products\/rtx5070$/)
  await expect(page.getByRole('region', { name: '모델 요약' })).toContainText('890,000')

  const row = listRow(page)
  await expect(row).toContainText('재고 있음')
  await expect(row).toContainText('890,000')

  await row.getByRole('link', { name: product }).click()
  await expect(page.locator('.recharts-line path').first()).toBeVisible()
})

test('비로그인으로 내 제품을 열면 로그인한 뒤 그 화면으로 돌아오고, 로그아웃하면 홈으로 간다', async ({ page }) => {
  await page.goto('/wishlist')
  await expect(page).toHaveURL(/\/login$/)
  await login(page)
  await expect(page).toHaveURL(/\/wishlist$/)
  await expect(page.getByRole('heading', { name: '내 정보', exact: true })).toBeVisible()

  // 메뉴를 옮겨도 제자리에 있다 (#263). 휴대폰 폭에서도 한 줄에 다 보인다
  const tabs = page.getByRole('navigation', { name: '내 정보 메뉴' })
  for (const width of [1280, 360]) {
    await page.setViewportSize({ width, height: 800 })
    await page.goto('/wishlist')
    const before = await tabs.boundingBox()
    for (const [name, url] of [['내 글', '/profile/posts'], ['내 댓글', '/profile/comments'], ['회원 정보', '/profile'], ['내 제품', '/wishlist']]) {
      await tabs.getByRole('link', { name }).click()
      await expect(page).toHaveURL(new RegExp(`${url}$`))
      await expect(tabs.locator('[aria-current=page]')).toHaveText(name)
      expect(await tabs.boundingBox()).toEqual(before)
    }
    expect(await tabs.evaluate((nav) => nav.scrollWidth - nav.clientWidth)).toBe(0)
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(width)
  }

  // 로그아웃은 헤더에만 있다 (#340)
  await page.getByRole('button', { name: '전체 메뉴' }).click()
  await page.getByRole('link', { name: '로그아웃' }).click()
  await expect(page.getByRole('link', { name: '로그인' })).toBeVisible()
  await expect(page).toHaveURL(/:\d+\/$/)
})

test('알림 받기를 누르면 내 제품에 나오고, 목표가를 정하고 알림을 끈다', async ({ page }) => {
  await page.goto('/login')
  await login(page)

  // 누르면 글자만 바뀌고 줄과 버튼은 움직이지 않는다 (#247). 휴대폰 폭에서도 같다
  for (const width of [1280, 360]) {
    await page.setViewportSize({ width, height: 800 })
    await page.goto('/products/rtx5070')
    const row = listRow(page)
    const button = row.getByRole('button', { name: /알림 받/ })
    await expect(button).toHaveText(/^알림 받기/)
    await button.scrollIntoViewIfNeeded()
    const before = [await row.boundingBox(), await button.boundingBox()]
    await button.click()
    await expect(row.getByRole('button', { name: /알림 받는 중$/ })).toBeEnabled()
    expect([await row.boundingBox(), await button.boundingBox()]).toEqual(before)
    if (width === 1280) {
      await button.click()
      await expect(row.getByRole('button', { name: /알림 받기$/ })).toBeEnabled()
    }
  }

  await page.getByRole('button', { name: '전체 메뉴' }).click()
  await page.getByRole('link', { name: /알림 받는 제품$/ }).click()
  const row = page.getByRole('listitem').filter({ hasText: product })
  await expect(row).toContainText('890,000')
  await expect(row.getByRole('img', { name: /재고 있음, 지금 재고 있음$/ })).toBeVisible()
  // 저장 버튼이 나오고 사라져도 줄이 움직이지 않는다 (#263)
  const target = row.getByRole('textbox', { name: '목표가' })
  const save = row.getByRole('button', { name: /목표가 저장$/ })
  for (const width of [1280, 360]) {
    await page.setViewportSize({ width, height: 800 })
    const price = width === 1280 ? '800,000' : '700,000'
    const place = async () => [await row.boundingBox(), await target.boundingBox(), await row.getByRole('button', { name: /알림 끄기$/ }).boundingBox()]
    await expect(save).toBeHidden()
    await target.scrollIntoViewIfNeeded()
    const before = await place()
    await target.fill(price)
    await expect(save).toBeVisible()
    expect(await place()).toEqual(before)
    if (width === 1280) await save.click()
    else await target.press('Enter')
    await expect(save).toBeHidden()
    expect(await place()).toEqual(before)
    await page.reload()
    await expect(target).toHaveValue(price)
  }

  await row.getByRole('button', { name: /알림 끄기$/ }).click()
  await page.getByRole('dialog', { name: '알림을 끌까요?' }).getByRole('button', { name: '알림 끄기' }).click()
  await expect(row).toHaveCount(0)
  await expect(page.getByRole('heading', { name: /^알림 받는 제품 \d+개$/ })).toBeFocused()
})

test('홈에서 지금 살 수 있는 제품과 모델별 시세를 보고 알림을 받는다 (#247)', async ({ page }) => {
  await page.goto('/login')
  await login(page)
  await page.goto('/')

  const banner = page.locator('section').filter({ has: page.getByRole('heading', { name: /기다리던 그래픽카드/ }) })
  await expect(banner).toContainText(product)
  await expect(banner).toContainText('890,000')
  await expect(banner.getByRole('img', { name: /재고 있음, 지금 재고 있음$/ })).toBeVisible()
  const card = page.getByRole('link', { name: /^RTX 5070 재고/ })
  await expect(card).toContainText('890,000')
  await expect(card).toContainText('30일 최저')

  // 모델 12개를 4개씩 넘긴다 (#251)
  await page.getByRole('button', { name: '다음 모델' }).click()
  await expect(page.getByText('2 / 3')).toBeVisible()
  await expect(page.getByRole('link', { name: /^RTX 5060 Ti 제품 없음/ })).toBeVisible()
  await expect(card).toHaveCount(0)
  await page.getByRole('button', { name: '이전 모델' }).click()

  // 배너와 제품 칸의 버튼이 함께 바뀐다
  const on = page.getByRole('button', { name: '알림 받는 중' })
  await banner.getByRole('button', { name: '알림 받기' }).click()
  await expect(on).toHaveCount(2)
  await expect(on.first()).toBeEnabled()
  await on.first().click()
  await expect(on).toHaveCount(0)

  await card.click()
  await expect(modelLink(page)).toHaveAttribute('aria-current', 'page')
  await expect(listRow(page)).toBeVisible()
})

test('목록에서 제품 상세로 가서 목표가를 저장하고, 돌아오면 고른 조건이 그대로다 (#249)', async ({ page }) => {
  await page.goto('/login')
  await login(page)
  await page.setViewportSize({ width: 360, height: 800 })
  await page.goto('/products/rtx5070')
  await expect(listRow(page)).toBeVisible()
  // 조금 내려서 조건을 바꿔도 보던 자리에 있다
  await page.evaluate(() => window.scrollTo(0, 150))
  await page.getByLabel('재고 있는 것만').check()
  await page.getByLabel('순서').selectOption({ label: '가격 많이 내린 순' })
  await expect(page).toHaveURL(/stock=1&sort=drop$/)
  expect(await page.evaluate(() => window.scrollY)).toBe(150)
  await listRow(page).getByRole('link', { name: product }).click()

  await expect(page.getByRole('heading', { name: product, level: 1 })).toBeVisible()
  await expect(page.getByRole('main')).toContainText('890,000')
  await expect(page.locator('.recharts-line path').first()).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360)

  // 알림을 받지 않던 제품이면 등록까지 함께 하고, 비우고 저장하면 목표가만 지운다
  const box = page.getByRole('group', { name: '목표가' })
  const target = box.getByRole('textbox', { name: /목표가/ })
  await target.fill('800000')
  await box.getByRole('button', { name: '저장' }).click()
  await expect(box.getByRole('status')).toContainText('목표가를 저장하고 알림을 받습니다.')
  await page.reload()
  await expect(box).toContainText('₩800,000')
  await box.getByRole('button', { name: '바꾸기' }).click()
  await expect(target).toHaveValue('800,000')
  await expect(target).toBeFocused()
  await box.getByRole('button', { name: '취소' }).click()
  await expect(box.getByRole('button', { name: '바꾸기' })).toBeFocused()
  await box.getByRole('button', { name: '지우기' }).click()
  await expect(box.getByRole('status')).toContainText('목표가를 지웠습니다.')

  // 상자가 지나가면 화면 아래에 한 줄이 붙고, 맨 위로 버튼과 푸터를 가리지 않는다 (#356)
  const bar = page.getByRole('region', { name: '보고 있는 제품' })
  await expect(bar).toHaveCount(0)
  await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight))
  await expect(bar).toBeVisible()
  await page.evaluate(() => window.scrollTo(0, document.documentElement.scrollHeight))
  const line = (await bar.boundingBox())!.y
  const bottomOf = async (l: ReturnType<typeof page.getByRole>) => l.boundingBox().then((b) => b!.y + b!.height)
  await expect.poll(() => bottomOf(page.getByRole('button', { name: '맨 위로' }))).toBeLessThanOrEqual(line)
  await expect.poll(() => bottomOf(page.getByRole('contentinfo'))).toBeLessThanOrEqual(line + 1)
  await page.evaluate(() => window.scrollTo(0, 0))
  await expect(bar).toHaveCount(0)
  await page.getByRole('button', { name: '알림 받는 중' }).click()
  await expect(page.getByRole('button', { name: '알림 받기' })).toBeEnabled()

  await page.goBack()
  await expect(page.getByLabel('재고 있는 것만')).toBeChecked()
  await expect(page.getByLabel('순서')).toHaveValue('drop')
  await expect(listRow(page)).toBeVisible()
})

test('요약이 지나가면 헤더 아래에 한 줄이 따라오고, 거기서 모델을 바꾸면 새 목록의 처음으로 간다 (#354)', async ({ page }) => {
  // 제품을 40개로 늘려 긴 목록을 만든다. 그림과 순서는 보지 않는다
  await page.route(/\/api\/v1\/products\?model=/, async (route) => {
    const response = await route.fetch({ url: route.request().url().replace(/model=.*/, 'model=rtx5070') })
    const body = await response.json()
    const [first] = body.data
    body.data = Array.from({ length: 40 }, (_, i) => ({ ...first, product: { ...first.product, productId: 1000 + i, productStoreId: 1000 + i, productName: `긴 목록 ${i + 1}` } }))
    await route.fulfill({ response, json: body })
  })
  for (const viewport of [{ width: 1280, height: 800 }, { width: 360, height: 740 }]) {
    await page.setViewportSize(viewport)
    await page.goto('/products/rtx5070')
    const list = page.getByRole('list', { name: '제품' })
    const bar = page.getByRole('region', { name: '보고 있는 모델' })
    await expect(list.getByRole('heading')).toHaveCount(12)
    await expect(bar).toHaveCount(0)

    // 나올 때 본문이 밀리지 않는다
    const height = () => page.evaluate(() => document.documentElement.scrollHeight)
    const before = await height()
    await page.evaluate(() => window.scrollTo(0, 1500))
    await expect(bar).toBeVisible()
    expect(await height()).toBe(before)
    expect((await bar.boundingBox())!.y).toBe(64)

    await bar.getByRole('button', { name: /모델 바꾸기$/ }).click()
    await bar.getByRole('link', { name: /^RTX 5090 / }).click()
    await expect(page).toHaveURL(/\/products\/rtx5090$/)
    await expect(list.getByRole('heading')).toHaveCount(12)
    // 첫 카드가 헤더(64)와 줄(57) 바로 아래에 온다
    await expect.poll(async () => Math.round((await list.boundingBox())!.y)).toBe(136)
    expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(viewport.width)

    // 더 보고, 상세에 갔다가 돌아와도 펼친 만큼 그대로다
    await page.getByRole('button', { name: '더 보기' }).click()
    await expect(page.getByRole('link', { name: '긴 목록 13' })).toBeFocused()
    await expect(page).toHaveURL(/show=24$/)

    // Tab으로 거꾸로 옮겨도 초점이 따라오는 줄 뒤에 숨지 않는다
    for (let i = 0; i < 9; i++) {
      await page.keyboard.press('Shift+Tab')
      const top = await page.evaluate(() => document.activeElement!.getBoundingClientRect().top)
      expect(top).toBeGreaterThanOrEqual(121)
    }
  }
})

test('제품 목록에서 비교로 가서 카드를 바꾸고, 휴대폰 폭에서도 세 칸이 나란하다 (#253)', async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 800 })
  await page.goto('/products/rtx5070')
  await page.getByRole('link', { name: '모델 비교하기' }).click()

  const table = page.getByRole('table', { name: '고른 카드의 가격과 사양' })
  await expect(page.getByLabel('1번째 카드')).toHaveValue('rtx5070-12')
  await expect(table).toContainText('890,000')
  await page.getByLabel('2번째 카드').selectOption({ label: 'RTX 5090 (제품 없음)' })
  await expect(page).toHaveURL(/card=rtx5070-12&card=rtx5090-32&card=/)
  await page.reload()
  await expect(page.getByLabel('2번째 카드')).toHaveValue('rtx5090-32')
  // 세 칸의 제목이 같은 줄에 있다
  const tops = await table.getByRole('columnheader').evaluateAll((all) => all.slice(0, 3).map((th) => th.getBoundingClientRect().top))
  expect(new Set(tops).size).toBe(1)
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360)

  await table.getByRole('link', { name: 'RTX 5070 제품 보기' }).click()
  await expect(listRow(page)).toBeVisible()
})

test('AI로 하고 싶은 것을 고르면 먼저 볼 카드를 보여 주고, 제품 목록에 갔다가 돌아와도 그대로다 (#253, #357)', async ({ page }) => {
  await page.goto('/')
  await openProductMenu(page, 'AI용 그래픽카드 고르기')
  // seed.sh의 제품 하나(RTX 5070 12GB)만 재고가 있다
  await expect(page.getByRole('heading', { name: '이 카드를 먼저 보세요' })).toBeVisible()
  await expect(page.getByText('지금 살 수 있는 카드 중에 가장 쌉니다. 메모리는 빠듯합니다')).toBeVisible()
  await expect(page.getByRole('heading', { name: 'RTX 5070', exact: true })).toBeVisible()

  await page.getByRole('button', { name: '그림 만들기' }).click()
  await page.getByRole('button', { name: /선명하게/ }).click()
  await expect(page.getByText('맞는 카드는 판매 중인 제품이 없습니다.')).toBeVisible()
  await page.getByRole('list', { name: '맞는 카드' }).getByRole('link', { name: 'RTX 5060 Ti 16GB 제품 보기' }).click()
  await expect(page).toHaveURL(/\/products\/rtx5060ti\?memory=16$/)
  await expect(page.getByLabel('메모리')).toHaveValue('16')

  await page.goBack()
  await expect(page.getByRole('button', { name: '그림 만들기' })).toHaveAttribute('aria-pressed', 'true')
  await expect(page.getByRole('button', { name: /선명하게/ })).toHaveAttribute('aria-pressed', 'true')
})

test('글을 쓰고 댓글을 달고 검색한 뒤 지운다', async ({ page }) => {
  const title = `E2E 글 ${Date.now()}`
  await page.goto('/login')
  await login(page)

  await page.goto('/boards')
  await page.getByRole('link', { name: '글쓰기' }).click()
  // 목록의 '제목 검색' 칸에 쓰지 않도록 글쓰기 화면이 열린 뒤에 쓴다
  await expect(page.getByRole('heading', { name: '글쓰기' })).toBeVisible()
  await page.getByRole('radio', { name: '질문' }).check()
  await page.getByLabel('모델 (선택)').selectOption('RTX 5070')
  await page.getByLabel('제목', { exact: true }).fill(title)
  await page.getByLabel('내용').fill('본문입니다')
  await page.getByRole('button', { name: '올리기' }).click()
  await expect(page.getByRole('heading', { name: title })).toBeVisible()

  // 넓은 화면에서는 옆 칸에, 좁은 화면에서는 글 아래에 있다 (#338)
  await expect(page.getByRole('link', { name: '제품 보기' })).toHaveAttribute('href', '/products/rtx5070')

  await page.getByRole('textbox', { name: /댓글 쓰기$/ }).fill('댓글입니다')
  await page.getByRole('button', { name: '댓글 쓰기' }).click()
  await expect(page.getByRole('heading', { name: '댓글 1' })).toBeVisible()
  await expect(page.getByRole('listitem').filter({ hasText: '댓글입니다' })).toBeVisible()

  await page.goto('/boards')
  await page.getByLabel('제목 검색').fill(title)
  // 치는 대로 검색한다. 새 글은 검색 전 목록에도 보이므로 주소에 검색어가 들어간 뒤에 본다 (#298)
  await expect(page).toHaveURL(/keyword=/)
  const link = page.getByRole('link', { name: title })
  await expect(link).toBeVisible()
  // 말머리를 골라 거르고, 글을 보고 돌아와도 그대로다 (#255)
  const categories = page.getByRole('group', { name: '말머리' })
  await categories.getByRole('button', { name: '후기' }).click()
  await expect(page.getByRole('heading', { name: '찾는 글이 없어요' })).toBeVisible()
  await categories.getByRole('button', { name: '질문' }).click()
  await expect(page).toHaveURL(/category=QUESTION&keyword=/)
  await link.click()
  await page.getByRole('link', { name: '커뮤니티로 돌아가기' }).click()
  await expect(categories.getByRole('button', { name: '질문' })).toHaveAttribute('aria-pressed', 'true')
  await expect(page.getByLabel('제목 검색')).toHaveValue(title)
  await link.click()

  await page.getByRole('article').getByRole('button', { name: '삭제' }).first().click()
  await confirmDelete(page, '글', member.password)
  // 보던 말머리와 검색어로 돌아간다
  await expect(page).toHaveURL(/category=QUESTION&keyword=/)
  await expect(link).toHaveCount(0)
})

test('사진을 붙여 글을 쓰면 바로 선 채로 보이고, 글을 지우면 사진도 볼 수 없다 (#277)', async ({ page }) => {
  await page.goto('/login')
  await login(page)
  await page.goto('/boards/new')

  /** 브라우저에서 그린 그림 파일. half면 왼쪽 반은 빨강, 오른쪽 반은 파랑이고, 아니면 가운데만 파랗고 나머지는 투명하다 */
  const draw = async (width: number, height: number, type: string, half: boolean) =>
    Buffer.from(
      await page.evaluate(
        async ([width, height, type, half]) => {
          const canvas = new OffscreenCanvas(width, height)
          const context = canvas.getContext('2d')!
          context.fillStyle = 'blue'
          context.fillRect(width / 4, height / 4, width / 2, height / 2)
          if (half) {
            context.fillRect(0, 0, width, height)
            context.fillStyle = 'red'
            context.fillRect(0, 0, width / 2, height)
          }
          return [...new Uint8Array(await (await canvas.convertToBlob({ type })).arrayBuffer())]
        },
        [width, height, type, half] as const,
      ),
    )
  // 휴대폰을 세워 찍은 사진: 옆으로 누운 채 저장하고 "시계 방향으로 90도 돌려 보기"(EXIF 방향 6)를 적는다
  const lying = await draw(2400, 1600, 'image/jpeg', true)
  const exif = Buffer.from('ffe10022457869660000' + '4d4d002a00000008' + '0001' + '011200030000000100060000' + '00000000', 'hex')
  const phone = Buffer.concat([lying.subarray(0, 2), exif, lying.subarray(2)])
  const png = await draw(300, 200, 'image/png', false)

  await page.getByLabel('제목', { exact: true }).fill(`E2E 사진 ${Date.now()}`)
  await page.getByLabel('내용').fill('본문입니다')
  await page.getByLabel('사진 파일').setInputFiles([
    { name: 'phone.jpg', mimeType: 'image/jpeg', buffer: phone },
    { name: 'logo.png', mimeType: 'image/png', buffer: png },
  ])
  await expect(page.getByRole('group', { name: '사진 2/4' })).toBeVisible()
  const saved = page.waitForResponse((r) => /\/api\/v1\/boards\/\d+$/.test(r.url()) && r.request().method() === 'GET')
  await page.getByRole('button', { name: '올리기', exact: true }).click()

  // 서버가 알려 준 크기, 실제 파일의 크기, 화면에서 차지한 모양이 같다
  const { images } = (await (await saved).json()).data as { images: { imageId: string; width: number; height: number }[] }
  expect(images.map(({ width, height }) => [width, height])).toEqual([[1067, 1600], [300, 200]])
  /** 사진을 점으로 읽는다. x, y는 가로세로를 1로 본 자리 */
  const colorAt = (alt: string, x: number, y: number) =>
    page.getByAltText(alt).evaluate(
      async (img: HTMLImageElement, [x, y]) => {
        img.loading = 'eager'
        await img.decode()
        const canvas = new OffscreenCanvas(img.naturalWidth, img.naturalHeight)
        const context = canvas.getContext('2d')!
        context.drawImage(img, 0, 0)
        const [r, g, b] = context.getImageData(img.naturalWidth * x, img.naturalHeight * y, 1, 1).data
        return { size: [img.naturalWidth, img.naturalHeight], color: [r, g, b].map((v) => (v > 200 ? 1 : 0)).join('') }
      },
      [x, y] as const,
    )
  expect(await colorAt('사진 1/2', 0.5, 0.1)).toEqual({ size: [1067, 1600], color: '100' }) // 누운 사진의 왼쪽이 위로
  expect(await colorAt('사진 1/2', 0.5, 0.9)).toEqual({ size: [1067, 1600], color: '001' })
  expect(await colorAt('사진 2/2', 0.02, 0.02)).toEqual({ size: [300, 200], color: '111' }) // 투명한 곳은 흰색
  expect(await colorAt('사진 2/2', 0.5, 0.5)).toEqual({ size: [300, 200], color: '001' })
  // 두 장은 같은 크기의 칸에 나란히 있다 (#338)
  const [left, right] = [(await page.getByAltText('사진 1/2').boundingBox())!, (await page.getByAltText('사진 2/2').boundingBox())!]
  expect([right.y, right.width, right.height]).toEqual([left.y, left.width, left.height])
  expect(right.x).toBeGreaterThan(left.x + left.width)

  const file = await page.request.get(`/api/v1/images/${images[0].imageId}`)
  expect(file.headers()['content-type']).toBe('image/jpeg')
  expect((await file.body()).includes('Exif')).toBe(false)

  // 목록에는 작은 사진이 나오고, 미리보기를 펼쳐도 글을 열지 않는다 (#338)
  await page.getByRole('link', { name: '커뮤니티로 돌아가기' }).click()
  const row = page.getByRole('list', { name: '글', exact: true }).getByRole('listitem').filter({ has: page.locator('img') }).first()
  await expect.poll(() => row.locator('img').evaluate((img: HTMLImageElement) => [img.naturalWidth, img.naturalHeight])).toEqual([160, 240])
  await row.getByRole('button', { name: '미리보기' }).click()
  await expect(row).toContainText('본문입니다 글 보기')
  await row.getByRole('link', { name: '글 보기' }).click()

  // 첫 사진을 빼고 저장한다
  await page.getByRole('article').getByRole('link', { name: '수정' }).click()
  await page.getByRole('button', { name: '사진 1 빼기' }).click()
  await page.getByRole('button', { name: '저장' }).click()
  await expect(page.getByAltText('사진 1/1')).toBeVisible()
  const only = (await page.getByAltText('사진 1/1').boundingBox())!
  expect([only.width, only.height]).toEqual([300, 200]) // 작은 사진은 늘리지 않는다
  expect((await page.request.get(`/api/v1/images/${images[0].imageId}`)).status()).toBe(404)
  expect((await page.request.get(`/api/v1/images/${images[1].imageId}`)).status()).toBe(200)

  await page.getByRole('article').getByRole('button', { name: '삭제' }).first().click()
  await confirmDelete(page, '글', member.password)
  await expect(page).toHaveURL(/\/boards$/)
  expect((await page.request.get(`/api/v1/images/${images[1].imageId}`)).status()).toBe(404)
})

test('내 글과 댓글을 모아 보고, 고치고, 지운다 (#263)', async ({ page }) => {
  await page.goto('/login')
  await login(page)
  const title = `E2E 내 글 ${Date.now()}`
  const { boardId } = (await (await page.request.post('/api/v1/boards', { data: { boardTitle: title, content: '본문', category: 'FREE' } })).json()).data
  await page.request.post(`/api/v1/boards/${boardId}/comments`, { data: { content: `댓글 ${title}` } })

  await page.goto('/profile/posts')
  const menu = page.getByRole('navigation', { name: '내 정보 메뉴' })
  const post = page.getByRole('listitem').filter({ hasText: title })
  await expect(post).toContainText('댓글 1')
  await post.getByRole('link', { name: '수정' }).click()
  await page.getByLabel('제목', { exact: true }).fill(`${title} 고침`)
  await page.getByRole('button', { name: '저장' }).click()
  await expect(page).toHaveURL(/\/profile\/posts$/)
  await expect(post).toContainText(`${title} 고침`)

  await menu.getByRole('link', { name: '내 댓글' }).click()
  const comment = page.getByRole('listitem').filter({ hasText: `댓글 ${title}` })
  await expect(comment).toContainText(`${title} 고침`)
  // 그 자리에서 고친다. 칸이 닫히면 수정 버튼으로 돌아온다 (#344)
  await comment.getByRole('button', { name: '수정' }).click()
  await expect(comment.getByRole('textbox', { name: '댓글 내용' })).toBeFocused()
  await page.keyboard.type(' 고침')
  await comment.getByRole('button', { name: '저장' }).click()
  await expect(comment.getByRole('link', { name: `댓글 ${title} 고침` })).toBeVisible()
  await expect(comment.getByRole('button', { name: '수정' })).toBeFocused()
  await comment.getByRole('link').click()
  await expect(page.getByRole('heading', { name: `${title} 고침` })).toBeVisible()
  await expect(page.getByRole('list', { name: '댓글' })).toContainText(/\(수정 \d\d:\d\d\).*고침/)
  await page.getByRole('link', { name: '내 정보로 돌아가기' }).click()
  await comment.getByRole('button', { name: '삭제' }).click()
  await confirmDelete(page, '댓글', member.password)
  await expect(comment).toHaveCount(0)
  await expect(page.getByRole('heading', { name: /^내 댓글 \d+개$/ })).toBeFocused()

  await menu.getByRole('link', { name: '내 글' }).click()
  await expect(post).toContainText('댓글 0')
  await post.getByRole('button', { name: '삭제' }).click()
  await confirmDelete(page, '글', member.password)
  await expect(post).toHaveCount(0)
  await expect(page).toHaveURL(/\/profile\/posts$/)
})

test('댓글에 답글을 쓰고, 댓글을 지워도 답글이 남는다 (#259)', async ({ page }) => {
  // 휴대폰 폭에서 들여쓴 답글과 쓰기 칸이 넘치지 않는지도 본다
  await page.setViewportSize({ width: 360, height: 800 })
  await page.goto('/login')
  await login(page)
  const created = await page.request.post('/api/v1/boards', { data: { boardTitle: `E2E 답글 ${Date.now()}`, content: '본문', category: 'FREE' } })
  const { boardId } = (await created.json()).data
  await page.goto(`/boards/${boardId}`)

  await page.getByRole('textbox', { name: /댓글 쓰기$/ }).fill('부모 댓글')
  await page.getByRole('button', { name: '댓글 쓰기' }).click()
  const parent = page.getByRole('list', { name: '댓글' }).locator('> li')
  await expect(parent).toContainText('부모 댓글')

  const open = parent.getByRole('button', { name: '답글 쓰기' }) // 댓글의 것이 앞이고, 답글의 것이 뒤따른다
  await open.first().click()
  await expect(page.getByRole('textbox', { name: /답글 쓰기$/ })).toBeFocused()
  await page.keyboard.type('남을 답글')
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360)
  await page.getByRole('button', { name: '답글 올리기' }).click()
  const reply = parent.getByRole('list', { name: '답글' }).getByRole('listitem')
  await expect(reply).toContainText('남을 답글')
  await expect(open.first()).toBeFocused()
  await expect(page.getByRole('heading', { name: '댓글 2' })).toBeVisible()

  // 답글에 다는 답글은 @닉네임 뒤에 이어 쓰고, 같은 댓글 아래에 달린다 (#334)
  await open.nth(1).click()
  await expect(page.getByRole('textbox', { name: /답글 쓰기$/ })).toHaveValue(/^@\S+ $/)
  await page.keyboard.type('답글의 답글')
  await page.getByRole('button', { name: '답글 올리기' }).click()
  await expect(reply).toHaveCount(2)
  await expect(reply.nth(1)).toContainText(/@\S+ 답글의 답글/)
  await expect(open.nth(1)).toBeFocused()
  await reply.nth(1).getByRole('button', { name: '삭제', exact: true }).click()
  await confirmDelete(page, '답글', member.password)
  await expect(reply).toHaveCount(1)

  // 답글을 고쳐도 자리와 수는 그대로다 (#344)
  await reply.getByRole('button', { name: '수정' }).click()
  await expect(reply.getByRole('textbox', { name: '답글 내용' })).toBeFocused()
  await page.keyboard.type(' 고침')
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360)
  await reply.getByRole('button', { name: '저장' }).click()
  await expect(reply).toContainText('남을 답글 고침')
  await expect(reply).toContainText(/\(수정 \d\d:\d\d\)/)
  await expect(reply.getByRole('button', { name: '수정' })).toBeFocused()
  await expect(page.getByRole('heading', { name: '댓글 2' })).toBeVisible()

  const remove = parent.getByRole('button', { name: '삭제', exact: true }).first() // 부모가 앞이고, 부모를 지우면 답글의 것
  await remove.click()
  await confirmDelete(page, '댓글', member.password)
  await expect(parent).toContainText('삭제된 댓글입니다')
  await expect(parent).not.toContainText('부모 댓글')
  await expect(open).toHaveCount(0)
  await expect(reply).toContainText('남을 답글')
  await expect(page.getByRole('heading', { name: '댓글 1' })).toBeFocused() // 누른 버튼은 사라졌다

  // 남은 답글까지 지우면 자리도 없어진다
  await remove.click()
  await confirmDelete(page, '답글', member.password)
  await expect(parent).toHaveCount(0)
  await expect(page.getByRole('heading', { name: '댓글 0' })).toBeVisible()

  // 정리
  await page.request.delete(`/api/v1/boards/${boardId}`, { data: { password: member.password } })
})

test('로그인하고 돌아와 남의 글을 추천하고 취소한다 (#257)', async ({ page }) => {
  const title = `E2E 추천 ${Date.now()}`
  const created = await page.request.post('/api/v1/boards', {
    data: { boardTitle: title, content: '본문', category: 'FREE', guestNickname: 'E2E손님', guestPassword: 'guest-pw1' },
  })
  const boardId = (await created.json()).data.boardId
  await page.goto(`/boards/${boardId}`)

  const like = page.getByRole('button', { name: /^추천 \d+$/ })
  await like.click()
  await expect(page).toHaveURL(/\/login$/)
  await login(page)
  await expect(page).toHaveURL(new RegExp(`/boards/${boardId}$`))
  await expect(like).toHaveText('추천 0') // 돌아왔다고 자동으로 추천하지 않는다
  const views = await page.getByRole('article').getByText(/^조회 \d+$/).textContent()

  await like.scrollIntoViewIfNeeded()
  const box = await like.boundingBox()
  await like.click()
  await expect(like).toHaveText('추천 1')
  await expect(like).toHaveAttribute('aria-pressed', 'true')
  expect(await like.boundingBox()).toEqual(box)
  expect(await page.getByRole('article').getByText(/^조회 \d+$/).textContent()).toBe(views)

  // 목록과 인기글에도 나온다
  await page.getByRole('link', { name: '커뮤니티로 돌아가기' }).click()
  await expect(page.getByRole('list', { name: '글', exact: true }).getByRole('listitem').filter({ hasText: title })).toContainText('추천 1')
  await expect(page.getByRole('heading', { name: '인기글' })).toBeVisible()

  // 새로 받아도 추천한 상태고, 빠르게 세 번 눌러도 마지막 상태(취소)가 서버에 남는다
  await page.goto(`/boards/${boardId}`)
  await expect(like).toHaveAttribute('aria-pressed', 'true')
  for (let i = 0; i < 3; i++) await like.click()
  await page.waitForLoadState('networkidle')
  await page.reload()
  await expect(like).toHaveText('추천 0')
  await expect(like).toHaveAttribute('aria-pressed', 'false')

  await page.request.delete(`/api/v1/boards/${boardId}`, { data: { password: 'guest-pw1' } })
})

test('비회원으로 글과 댓글을 쓰고, 고치고, 지운다 (#230)', async ({ page }) => {
  const title = `E2E 비회원 글 ${Date.now()}`
  const scrollWidth = () => page.evaluate(() => document.documentElement.scrollWidth)
  // 휴대폰 폭에서 닉네임·비밀번호 칸이 넘치지 않는지도 본다
  await page.setViewportSize({ width: 360, height: 800 })
  await page.goto('/boards')
  await page.getByRole('link', { name: '글쓰기' }).click()
  await expect(page.getByRole('heading', { name: '글쓰기' })).toBeVisible()

  const postFields = page.getByRole('group', { name: '비회원으로 쓰기' })
  await postFields.getByLabel('닉네임').fill('E2E손님')
  await postFields.getByLabel('글 비밀번호').fill('guest-pw1')
  await page.getByLabel('제목', { exact: true }).fill(title)
  await page.getByLabel('내용').fill('비회원 본문')
  expect(await scrollWidth()).toBeLessThanOrEqual(360)
  await page.getByRole('button', { name: '올리기' }).click()
  await expect(page.getByRole('heading', { name: title })).toBeVisible()
  await expect(page.getByRole('article').locator('header')).toContainText('E2E손님비회원')

  const commentFields = page.getByRole('group', { name: '비회원으로 쓰기' })
  await commentFields.getByLabel('닉네임').fill('E2E나그네')
  await commentFields.getByLabel('댓글 비밀번호').fill('guest-pw2')
  await page.getByRole('textbox', { name: '댓글', exact: true }).fill('비회원 댓글입니다')
  await page.getByRole('button', { name: '댓글 쓰기' }).click()
  const comment = page.getByRole('listitem').filter({ hasText: '비회원 댓글입니다' })
  await expect(comment).toContainText('E2E나그네비회원')
  expect(await scrollWidth()).toBeLessThanOrEqual(360)

  // 비회원도 신고한다. 확인을 누르면 신고 버튼으로 돌아온다 (#265)
  const report = page.getByRole('button', { name: '신고', exact: true })
  const askReport = page.getByRole('dialog', { name: '글 신고' })
  await report.click()
  await askReport.getByRole('button', { name: '신고하기' }).click()
  await expect(askReport.getByRole('alert')).toHaveText('신고 이유를 골라 주세요.')
  await expect(askReport.getByRole('radio', { name: '광고·도배' })).toBeFocused()
  await askReport.getByRole('radio', { name: '기타' }).check()
  await askReport.getByRole('button', { name: '신고하기' }).click()
  await expect(askReport).toContainText('신고를 접수했습니다.')
  await askReport.getByRole('button', { name: '확인' }).click()
  await expect(report).toBeFocused()

  // 비밀번호가 맞아야 수정 화면이 열린다. Esc로 닫으면 누른 버튼으로 돌아온다 (#261)
  const edit = page.getByRole('article').locator('header').getByRole('button', { name: '수정' })
  await edit.click()
  await expect(page.getByLabel('비밀번호', { exact: true })).toBeFocused()
  await page.keyboard.press('Escape')
  await expect(edit).toBeFocused()
  await edit.click()
  const askEdit = page.getByRole('dialog', { name: '글 수정' })
  await askEdit.getByLabel('비밀번호', { exact: true }).fill('guest-pw1')
  await askEdit.getByRole('button', { name: '수정하기' }).click()
  await expect(page.getByLabel('제목', { exact: true })).toHaveValue(title)
  // 새로고침하면 비밀번호부터 다시 묻는다
  await page.reload()
  await page.getByLabel('비밀번호', { exact: true }).fill('guest-pw1')
  await page.getByRole('button', { name: '수정하기' }).click()
  await page.getByLabel('제목', { exact: true }).fill(`${title} 고침`)
  await page.getByRole('button', { name: '저장' }).click()
  await expect(page.getByRole('heading', { name: `${title} 고침` })).toBeVisible()

  // 댓글도 비밀번호가 맞아야 그 자리에서 고친다 (#344)
  await comment.getByRole('button', { name: '수정' }).click()
  const askComment = page.getByRole('dialog', { name: '댓글 수정' })
  await askComment.getByLabel('비밀번호', { exact: true }).fill('guest-pw2')
  await askComment.getByRole('button', { name: '수정하기' }).click()
  const field = page.getByRole('textbox', { name: '댓글 내용' })
  await expect(field).toBeFocused()
  await field.fill('비회원 댓글입니다 고침')
  expect(await scrollWidth()).toBeLessThanOrEqual(360)
  await page.getByRole('form', { name: '댓글 수정' }).getByRole('button', { name: '저장' }).click()
  await expect(comment).toContainText('비회원 댓글입니다 고침')
  await expect(comment.getByRole('button', { name: '수정' })).toBeFocused()

  await comment.getByRole('button', { name: '삭제' }).click()
  await confirmDelete(page, '댓글', 'guest-pw2')
  await expect(page.getByRole('heading', { name: '댓글 0' })).toBeVisible()
  await expect(comment).toHaveCount(0)

  await page.getByRole('article').getByRole('button', { name: '삭제' }).click()
  await confirmDelete(page, '글', 'guest-pw1')
  await expect(page).toHaveURL(/\/boards$/)
  await expect(page.getByRole('link', { name: `${title} 고침` })).toHaveCount(0)
})

test('문의를 고치고, 답변이 오면 헤더에서 알고 내 문의에서 읽는다 (#342)', async ({ page, playwright, baseURL }) => {
  const title = `E2E 내 문의 ${Date.now()}`
  await page.setViewportSize({ width: 360, height: 800 })
  // 답변 메일의 링크처럼, 로그인하지 않고 열면 로그인한 뒤 돌아온다
  await page.goto('/profile/inquiries')
  await login(page, member)
  await expect(page).toHaveURL(/\/profile\/inquiries$/)
  await page.goto('/inquiry/new')
  await page.getByLabel('분류').selectOption('알림')
  await page.getByLabel('제목').fill(title)
  await page.getByLabel('내용').fill('메일이 안 와요')
  await page.getByRole('button', { name: '문의하기' }).click()
  await page.getByRole('link', { name: '내 문의 보기' }).click()

  const item = page.getByRole('main').getByRole('listitem').filter({ hasText: title })
  const row = item.getByRole('button', { name: title })
  await expect(row).toContainText('답변 대기')
  await row.click()
  await item.getByRole('button', { name: '고치기' }).click()
  await item.getByRole('form', { name: '문의 고치기' }).getByLabel('내용').fill('스팸함에도 없어요')
  await item.getByRole('button', { name: '저장' }).click()
  await expect(item.getByText('스팸함에도 없어요')).toBeVisible()
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360)

  const office = await playwright.request.newContext({ baseURL })
  await office.post('/api/v1/auth/login', { data: { memberId: admin.id, memberPw: admin.password } })
  const { data: waiting } = await (await office.get('/api/v1/admin/inquiries')).json()
  const { inquiryId, updatedAt } = waiting.find((i: { inquiryTitle: string }) => i.inquiryTitle === title)
  const answer = (inquiryUpdatedAt: string | null) =>
    office.post(`/api/v1/admin/inquiries/${inquiryId}/answer`, { data: { processingContent: '메일을 다시 켰습니다', inquiryUpdatedAt } })
  expect((await answer(null)).status()).toBe(409) // 고치기 전의 문의를 보고 쓴 답변
  expect((await answer(updatedAt)).status()).toBe(200)

  await page.goto('/')
  await page.getByRole('button', { name: '전체 메뉴, 새 답변 있음' }).click()
  await page.getByRole('link', { name: /내 문의 새 답변/ }).click()
  await expect(row).toContainText('새 답변')
  await row.click()
  await expect(item.getByText('메일을 다시 켰습니다')).toBeVisible()
  await expect(row).toContainText('답변 완료')
  await page.reload()
  await expect(row).toContainText('답변 완료')

  expect((await office.put(`/api/v1/admin/inquiries/${inquiryId}/answer`, { data: { content: '고친 답변입니다' } })).status()).toBe(200)
  await page.reload()
  await expect(row).toContainText('새 답변')
  await row.click()
  await expect(item.getByText('고친 답변입니다')).toBeVisible()
  await expect(item.getByText(/에 수정됨/)).toBeVisible()
  await office.dispose()
})

test('관리자가 문의에 답변하고, 신고된 글을 지웠다가 되살린다 (#267, #353)', async ({ page, request }) => {
  const at = Date.now()
  // 회원이 문의와 글을 남기고(request), 비회원이 그 글을 신고한다(page는 아직 로그인 전)
  await request.post('/api/v1/auth/login', { data: { memberId: member.id, memberPw: member.password } })
  await request.post('/api/v1/inquiries', { data: { title: `E2E 문의 ${at}`, category: 2, content: '메일이 오지 않습니다' } })
  const created = await request.post('/api/v1/boards', { data: { boardTitle: `E2E 신고될 글 ${at}`, content: '광고입니다', category: 'FREE' } })
  const { boardId } = (await created.json()).data
  expect((await page.request.post(`/api/v1/boards/${boardId}/reports`, { data: { reason: 'SPAM', detail: '도배입니다' } })).status()).toBe(201)

  // 휴대폰 폭: 목록과 내용을 하나씩 보여 준다
  await page.setViewportSize({ width: 360, height: 800 })
  await page.goto('/login')
  await login(page, admin)
  await page.getByRole('button', { name: '전체 메뉴' }).click()
  await page.getByRole('link', { name: '관리자 화면, 처리할 문의나 신고 있음' }).click()
  const inquiry = page.getByRole('link', { name: `E2E 문의 ${at}` })
  // 제목 글자가 아니라 줄의 빈 곳을 눌러도 열린다
  await inquiry.click({ position: { x: 5, y: 5 } })
  await expect(page.getByRole('heading', { name: `E2E 문의 ${at}` })).toBeVisible()
  await expect(page.getByRole('region', { name: '문의 내용' })).toBeFocused()
  await expect(inquiry).toBeHidden()
  await page.getByLabel('답변 내용').fill('확인했습니다')
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360)
  await page.getByRole('button', { name: '답변 보내기' }).click()
  // 답변은 메일을 기다리지 않고 바로 완료로 보이고, 메일 결과는 뒤에 나온다 (#336)
  await expect(page.getByText('답변을 등록했습니다.')).toBeVisible()
  await expect(page.getByText('답변이 왔다는 메일을 보냈습니다.')).toBeVisible({ timeout: 10_000 })
  await page.getByRole('link', { name: '목록으로' }).click()
  await expect(inquiry).toContainText('답변 완료')
  await expect(inquiry).toBeFocused()
  await page.getByRole('link', { name: '처리 완료' }).click()
  await page.getByRole('list', { name: '처리한 문의' }).getByRole('link', { name: `E2E 문의 ${at}` }).click()
  await page.reload()
  await expect(page.getByRole('region', { name: '보낸 답변' })).toContainText('확인했습니다')

  // 넓은 폭: 목록 옆에 내용이 나온다. 새로고침해도 고른 신고가 그대로다
  await page.setViewportSize({ width: 1280, height: 800 })
  await page.getByRole('navigation', { name: '관리자 메뉴' }).getByRole('link', { name: '신고' }).click()
  const report = page.getByRole('link', { name: `E2E 신고될 글 ${at}` })
  await report.click()
  await page.reload()
  const detail = page.getByRole('region', { name: '신고 내용' })
  await expect(detail).toContainText('도배입니다')
  await expect(report).toHaveAttribute('aria-current', 'true')
  await detail.getByRole('button', { name: '글 지우기' }).click()
  await page.getByRole('dialog', { name: '글 삭제' }).getByRole('button', { name: '지우기' }).click()
  await expect(detail).toContainText('글을 지웠습니다.')
  await expect(report).toContainText('지움')
  // 처리한 신고는 처리 완료 탭에서 다시 본다. 지운 글의 내용도 나온다 (#352)
  await page.getByRole('navigation', { name: '처리 상태' }).getByRole('link', { name: '처리 완료' }).click()
  await page.getByRole('list', { name: '처리한 신고' }).getByRole('link', { name: `E2E 신고될 글 ${at}` }).click()
  await page.reload()
  await expect(detail).toContainText('광고입니다')
  await expect(detail).toContainText('글을 지웠습니다.')
  await expect(detail.getByRole('link', { name: /원래 글 보기/ })).toHaveCount(0)
  expect((await request.get(`/api/v1/boards/${boardId}`)).status()).toBe(404)
  // 잘못 지웠으면 되살린다 (#353)
  await detail.getByRole('button', { name: '되살리기' }).click()
  await page.getByRole('dialog', { name: '다시 보이게 할까요?' }).getByRole('button', { name: '되살리기' }).click()
  await expect(detail).toContainText('글을 되살렸습니다.')
  await expect(detail.getByRole('link', { name: /원래 글 보기/ })).toBeVisible()
  expect((await request.get(`/api/v1/boards/${boardId}`)).status()).toBe(200)
})

test('관리자가 올린 뉴스가 뉴스 화면과 홈에 나오고, 지우면 사라진다 (#271)', async ({ page }) => {
  const title = `E2E 뉴스 ${Date.now()}`
  const url = `https://example.com/${Date.now()}`
  await page.goto('/login')
  await login(page, admin)
  await page.goto('/admin/news')
  await page.getByLabel('기사 주소').fill(url)
  await page.getByLabel('제목').fill(title)
  await page.getByLabel('분류').selectOption('가이드')
  await page.getByLabel('매체 이름').fill('예시 매체 A')
  await page.getByLabel('기사가 나온 날짜').fill('2026-12-01')
  await page.getByLabel('관련 모델').selectOption('RTX 5070')
  await page.getByLabel('한 줄 소개').fill('직접 쓴 소개입니다')
  await page.getByLabel('뉴스 맨 위에 크게 보이기').check()
  await page.getByRole('button', { name: '올리기' }).click()
  await expect(page.getByText('올렸습니다.')).toBeVisible()
  await expect(page.getByLabel('기사 주소')).toHaveValue('')
  await expect(page.getByLabel('기사 주소')).toBeFocused()
  const posted = page.getByRole('list', { name: '올린 뉴스' }).getByRole('listitem').filter({ hasText: title })
  await expect(posted).toContainText('크게 보이는 중')

  const menu = page.getByRole('navigation', { name: '메뉴', exact: true })
  await menu.getByRole('link', { name: '뉴스' }).click()
  const card = page.getByRole('article')
  await expect(card.getByRole('heading', { name: title })).toBeVisible()
  await expect(card.getByRole('link', { name: '원문 보기' })).toHaveAttribute('href', url)
  await page.getByRole('link', { name: 'StockRadar 홈' }).click()
  await expect(page.getByRole('link', { name: title })).toHaveAttribute('href', url)

  // 크게 보이기를 끄고 제목을 고친다 (#359)
  await page.goto('/admin/news')
  await page.getByRole('button', { name: `${title} 크게 보이기 끄기` }).click()
  await expect(page.getByText('크게 보이기를 껐습니다.')).toBeVisible()
  await expect(posted).not.toContainText('크게 보이는 중')
  await page.getByRole('button', { name: `${title} 고치기` }).click()
  const form = page.getByRole('form', { name: '뉴스 고치기' })
  await expect(form.getByLabel('기사가 나온 날짜')).toHaveValue('2026-12-01')
  await form.getByLabel('제목').fill(`${title} 고침`)
  await form.getByRole('button', { name: '저장' }).click()
  await expect(posted).toContainText(`${title} 고침`)
  await expect(page.getByRole('button', { name: `${title} 고침 고치기` })).toBeFocused()

  await page.getByRole('button', { name: `${title} 고침 지우기` }).click()
  await page.getByRole('dialog', { name: '뉴스 삭제' }).getByRole('button', { name: '지우기' }).click()
  await expect(page.getByText('지웠습니다.')).toBeVisible()
  await expect(page.getByRole('heading', { name: /^올린 뉴스/ })).toBeFocused()
  await expect(posted).toHaveCount(0)
  await page.getByRole('link', { name: 'StockRadar 홈' }).click()
  await expect(page.getByRole('heading', { name: /^커뮤니티/ })).toBeVisible()
  await expect(page.getByRole('link', { name: title })).toHaveCount(0)
})

test('헤더가 내려도 따라오고, 로그인 확인 뒤에도 높이가 그대로고, 좁은 휴대폰에서도 한 줄이다 (#322)', async ({ page }) => {
  for (const width of [320, 768, 1280]) {
    await page.setViewportSize({ width, height: 800 })
    let answer = () => {}
    const held = new Promise<void>((resolve) => (answer = resolve))
    await page.route('**/api/v1/auth/me', async (route) => {
      await held
      await route.fallback()
    })
    await page.goto('/about')
    const header = page.getByRole('banner')
    await expect(header.getByRole('link', { name: 'StockRadar 홈' })).toBeVisible()
    const before = (await header.boundingBox())!.height
    answer()
    await expect(header.getByRole('link', { name: '로그인' })).toBeVisible()
    expect((await header.boundingBox())!.height, `${width}px 헤더 높이`).toBe(before)
    expect(await page.evaluate(() => document.documentElement.scrollWidth), `${width}px 넘침`).toBeLessThanOrEqual(width)
    await page.evaluate(() => window.scrollTo(0, document.body.scrollHeight))
    expect(await page.evaluate(() => window.scrollY), `${width}px 스크롤`).toBeGreaterThan(0)
    expect((await header.boundingBox())!.y, `${width}px 따라오기`).toBe(0)
    await page.unroute('**/api/v1/auth/me')
  }
})

test('닉네임 메뉴와 휴대폰 메뉴로 옮겨 다닌다 (#322)', async ({ page }) => {
  await page.goto('/login')
  await login(page)
  const header = page.getByRole('banner')
  await header.getByRole('button', { name: '테스트회원' }).click()
  await expect(header.getByRole('link', { name: /^\d+ 내 글$/ })).toBeVisible()
  await header.getByRole('link', { name: '내 정보' }).click()
  await expect(page).toHaveURL(/\/profile$/)
  await expect(header.getByRole('link', { name: '로그아웃' })).toHaveCount(0) // 옮기면 닫힌다

  await page.setViewportSize({ width: 360, height: 640 })
  await header.getByRole('button', { name: '전체 메뉴' }).click()
  await header.getByRole('link', { name: '뉴스' }).click()
  await expect(page).toHaveURL(/\/news$/)
  await header.getByRole('button', { name: '전체 메뉴' }).click()
  await header.getByRole('link', { name: '로그아웃' }).click()
  await expect(header.getByRole('link', { name: '로그인' })).toBeVisible()
})

test('푸터에서 이용약관과 개인정보 처리방침을 연다 (#281)', async ({ page }) => {
  await page.goto('/')
  for (const name of ['이용약관', '개인정보 처리방침']) {
    await page.getByRole('contentinfo').getByRole('link', { name }).click()
    await expect(page.getByRole('heading', { name, level: 1 })).toBeVisible()
  }
})

test('휴대폰 폭에서 화면이 옆으로 넘치지 않는다', async ({ page }) => {
  await page.setViewportSize({ width: 390, height: 844 })
  for (const path of ['/', '/products', '/products/rtx5070', '/compare', '/ai', '/news', '/boards', '/boards/new', '/login', '/signup', '/terms', '/privacy']) {
    await page.goto(path)
    await page.waitForLoadState('networkidle')
    expect(await page.evaluate(() => document.documentElement.scrollWidth), path).toBeLessThanOrEqual(390)
  }
})

test('페이지가 많아도 휴대폰 폭에서 페이지 번호가 넘치지 않는다', async ({ page }) => {
  await page.setViewportSize({ width: 360, height: 800 })
  // 실제 목록 응답에서 페이지 정보만 30쪽(글 300개)으로 바꾼다 (#224)
  await page.route(/\/api\/v1\/boards\?/, async (route) => {
    const response = await route.fetch()
    const body = await response.json()
    const number = Number(new URL(route.request().url()).searchParams.get('page') ?? 0)
    body.data = { ...body.data, number, totalPages: 30, totalElements: 300, first: number === 0, last: number === 29 }
    await route.fulfill({ response, json: body })
  })

  await page.goto('/boards?page=9')
  const nav = page.getByRole('navigation', { name: '페이지' })
  // 한 줄인지: 버튼의 윗변이 모두 같다
  const rows = () => nav.getByRole('button').evaluateAll((buttons) => new Set(buttons.map((b) => b.getBoundingClientRect().top)).size)
  await expect(nav.getByRole('button')).toHaveText(['‹', '1', '9', '10', '11', '30', '›'])
  await expect(nav.getByRole('button', { name: '10', exact: true })).toHaveAttribute('aria-current', 'page')
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360)
  expect(await rows()).toBe(1)
  await test.info().attach('페이지 번호 (360px)', { body: await nav.screenshot(), contentType: 'image/png' })

  await nav.getByRole('button', { name: '30', exact: true }).click()
  await expect(page).toHaveURL(/page=29/)
  await expect(nav.getByRole('button')).toHaveText(['‹', '1', '26', '27', '28', '29', '30', '›'])
  expect(await rows()).toBe(1)
})

test.describe('글을 쓰다 로그인이 끝났을 때 (#226)', () => {
  // 로그아웃한 뒤 저장해서 나는 401 하나는 이 테스트가 일부러 만든다
  test.use({ allowedErrors: /^401 POST .*\/api\/v1\/boards$|^콘솔: Failed to load resource: .*401/ })

  test('쓰던 내용을 두고 새 탭에서 로그인한 뒤 다시 저장한다', async ({ page }) => {
    const title = `E2E 로그인 끊김 ${Date.now()}`
    await page.goto('/login')
    await login(page)
    await page.goto('/boards/new')
    await page.getByLabel('제목', { exact: true }).fill(title)
    await page.getByLabel('내용').fill('로그인이 끝나도 남아 있어야 하는 본문')

    // 다른 탭에서 로그아웃한 것과 같다 (쿠키는 탭끼리 같다)
    await page.request.post('/api/v1/auth/logout')
    await page.getByRole('button', { name: '올리기' }).click()

    const banner = page.getByRole('status', { name: '로그인 필요' })
    await expect(banner).toBeVisible()
    await expect(page.getByLabel('제목', { exact: true })).toHaveValue(title)
    await expect(page.getByLabel('내용')).toHaveValue('로그인이 끝나도 남아 있어야 하는 본문')

    const popupOpened = page.waitForEvent('popup')
    await banner.getByRole('link', { name: '새 탭에서 로그인' }).click()
    const popup = await popupOpened
    await login(popup)
    await popup.close()

    await page.getByRole('button', { name: '올리기' }).click()
    await expect(page.getByRole('heading', { name: title })).toBeVisible()
    await expect(banner).toHaveCount(0)

    // 정리
    await page.getByRole('article').getByRole('button', { name: '삭제' }).first().click()
    await confirmDelete(page, '글', member.password)
    await expect(page).toHaveURL(/\/boards$/)
  })
})

test('어두운 화면으로 바꾸면 새로고침해도 유지되고 주소창 색도 배경과 같다 (#245)', async ({ page }) => {
  /** 실제 배경색과 theme-color를 같은 형식(rgb)으로 읽는다 */
  const colors = () =>
    page.evaluate(() => {
      const probe = document.createElement('i')
      probe.style.color = document.querySelector<HTMLMetaElement>('meta[name="theme-color"]')!.content
      document.body.append(probe)
      const bar = getComputedStyle(probe).color
      probe.remove()
      return { page: getComputedStyle(document.body).backgroundColor, bar }
    })
  const light = { page: 'rgb(255, 255, 255)', bar: 'rgb(255, 255, 255)' }
  const dark = { page: 'rgb(14, 19, 32)', bar: 'rgb(14, 19, 32)' }

  await page.goto('/')
  await expect(page.getByRole('button', { name: '어두운 화면으로' })).toBeVisible()
  expect(await colors()).toEqual(light)

  await page.getByRole('button', { name: '어두운 화면으로' }).click()
  expect(await colors()).toEqual(dark)
  await page.reload()
  await expect(page.getByRole('button', { name: '밝은 화면으로' })).toBeVisible()
  expect(await colors()).toEqual(dark)

  await page.getByRole('button', { name: '밝은 화면으로' }).click()
  expect(await colors()).toEqual(light)
})
