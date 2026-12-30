import { expect, test as base, type Page } from '@playwright/test'

export const member = { id: 'e2e@example.com', password: 'E2e-pass1!' }
export const admin = { id: 'e2e-admin@example.com', password: 'E2e-pass1!' }
export const product = 'E2E 지포스 RTX 5070 테스트 12GB'

/** 테스트가 통과해도 JS 오류나 실패한 요청이 있으면 실패로 본다 */
export const test = base.extend<{ allowedErrors: RegExp | undefined; noErrors: void }>({
  /** 그 테스트가 일부러 일으키는 실패 응답·콘솔 오류 (test.use로 정한다). 배열은 test.use가 [값, 옵션]으로 읽어 RegExp 하나로 받는다 */
  allowedErrors: [undefined, { option: true }],
  noErrors: [
    async ({ page, allowedErrors }, use) => {
      const problems: string[] = []
      const report = (problem: string) => {
        if (!allowedErrors?.test(problem)) problems.push(problem)
      }
      page.on('pageerror', (e) => report(`JS 오류: ${e}`))
      page.on('console', (m) => m.type() === 'error' && report(`콘솔: ${m.text()}`))
      page.on('response', (r) => r.status() >= 400 && report(`${r.status()} ${r.request().method()} ${r.url()}`))
      await use()
      expect(problems).toEqual([])
    },
    { auto: true },
  ],
})

export { expect }

/** 로그인 화면에서 로그인한다 */
export async function login(page: Page, who = member) {
  const guestLink = page.getByRole('banner').getByRole('link', { name: '로그인' })
  await expect(guestLink).toBeVisible()
  await page.getByLabel('이메일').fill(who.id)
  await page.getByLabel('비밀번호', { exact: true }).fill(who.password)
  await page.getByRole('button', { name: '로그인', exact: true }).click()
  await expect(guestLink).toHaveCount(0)
}
