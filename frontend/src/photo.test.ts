import { afterEach, describe, expect, it, vi } from 'vitest'
import { MAX_BYTES, shrinkPhoto } from './photo'

/** 그리기는 e2e가 실제 브라우저로 본다. 여기서는 크기와 화질을 어떻게 고르는지만 본다 (jsdom에는 캔버스가 없다) */
function fakeBrowser(width: number, height: number, sizes: (number | null)[]) {
  const close = vi.fn()
  vi.stubGlobal('createImageBitmap', vi.fn(() => Promise.resolve({ width, height, close })))
  vi.spyOn(HTMLCanvasElement.prototype, 'getContext').mockReturnValue({ fillRect: vi.fn(), drawImage: vi.fn() } as never)
  const made: { width: number; height: number; quality?: number }[] = []
  vi.spyOn(HTMLCanvasElement.prototype, 'toBlob').mockImplementation(function (this: HTMLCanvasElement, done, _type, quality) {
    made.push({ width: this.width, height: this.height, quality })
    const size = sizes[made.length - 1]
    done(size === null ? null : ({ size } as Blob))
  })
  return { close, made }
}

describe('사진 줄이기 (#277)', () => {
  afterEach(() => {
    vi.restoreAllMocks()
    vi.unstubAllGlobals()
  })

  it('긴 변을 1600에 맞추고, 작은 사진은 늘리지 않고, 다 쓴 그림은 닫는다', async () => {
    const tall = fakeBrowser(3000, 4000, [10])
    await shrinkPhoto(new Blob())
    expect(tall.made).toEqual([{ width: 1200, height: 1600, quality: 0.85 }])
    expect(tall.close).toHaveBeenCalledOnce()

    vi.restoreAllMocks()
    const small = fakeBrowser(40, 30, [10])
    await shrinkPhoto(new Blob())
    expect(small.made).toEqual([{ width: 40, height: 30, quality: 0.85 }])

    vi.restoreAllMocks()
    const line = fakeBrowser(9000, 1, [10])
    await shrinkPhoto(new Blob())
    expect(line.made).toEqual([{ width: 1600, height: 1, quality: 0.85 }])
  })

  it('3MB를 넘으면 화질을 낮춰 다시 만든다', async () => {
    const { made } = fakeBrowser(1600, 1600, [MAX_BYTES + 1, MAX_BYTES])
    expect((await shrinkPhoto(new Blob())).size).toBe(MAX_BYTES)
    expect(made.map((m) => m.quality)).toEqual([0.85, 0.7])
  })

  it('만들지 못하면 던진다', async () => {
    fakeBrowser(10, 10, [null, null, null])
    await expect(shrinkPhoto(new Blob())).rejects.toThrow()
  })
})
