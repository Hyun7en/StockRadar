import '@testing-library/jest-dom/vitest'
import { cleanup, configure } from '@testing-library/react'
import { afterEach } from 'vitest'

// 파일을 병렬로 돌리면 화면이 1초(기본값) 넘게 걸릴 때가 있어 findBy 대기 시간을 늘린다
configure({ asyncUtilTimeout: 3000 })

// jsdom에는 화면을 옮기는 기능이 없다
window.scrollTo = () => {}
Element.prototype.scrollIntoView = () => {}

// jsdom에는 dialog를 열고 닫는 기능이 없다
HTMLDialogElement.prototype.showModal ??= function (this: HTMLDialogElement) {
  this.open = true
}
HTMLDialogElement.prototype.close ??= function (this: HTMLDialogElement) {
  this.open = false
  this.dispatchEvent(new Event('close'))
}

// vitest globals를 켜지 않아서 testing-library가 자동 정리를 못 한다
afterEach(() => cleanup())
