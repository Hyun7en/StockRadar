import { useId, useRef } from 'react'
import { flushSync } from 'react-dom'
import { labelClass, Notice } from './form'
import { useNotify } from './notify'
import { PhotoImage } from './PostPhotos'
import { MAX_PHOTOS, type Photos } from './usePhotos'

const tileClass = 'h-25 w-33 rounded-lg'

/** 글쓰기와 글 수정의 사진 칸 (#277). 회원에게만 있다 */
export default function PhotoField({ value: { photos, notes, add, retry, remove } }: { value: Photos }) {
  const titleId = useId()
  const title = useRef<HTMLParagraphElement>(null)
  const addButton = useRef<HTMLButtonElement>(null)
  const input = useRef<HTMLInputElement>(null)
  const notify = useNotify()

  /** 누른 버튼이 사라져도 키보드 위치를 잃지 않게, "사진 넣기"나 없으면 이 칸의 제목으로 옮긴다 */
  const keepFocus = (change: () => void) => {
    flushSync(change)
    if (document.activeElement === document.body) (addButton.current ?? title.current)?.focus()
  }

  return (
    <div role="group" aria-labelledby={titleId} className="space-y-2">
      <p id={titleId} ref={title} tabIndex={-1} className={`w-fit tabular-nums outline-none ${labelClass}`}>
        사진 {photos.length}/{MAX_PHOTOS}
      </p>
      <ul className="flex flex-wrap gap-2.5">
        {photos.map((photo, i) => (
          <li key={photo.key} className={`relative overflow-hidden bg-panel ${tileClass}`}>
            {photo.src && <PhotoImage src={photo.src} alt={`사진 ${i + 1}`} className="size-full object-contain" />}
            {photo.state === 'uploading' && (
              <span className="absolute inset-x-0 bottom-0 bg-panel/90 py-1 text-center text-xs">올리는 중…</span>
            )}
            {photo.state === 'failed' && (
              <button
                type="button"
                aria-label={`사진 ${i + 1} 다시 올리기`}
                onClick={() => keepFocus(() => retry(photo))}
                className="absolute inset-x-0 bottom-0 min-h-9 bg-panel/90 text-sm font-semibold text-danger hover:underline"
              >
                다시 올리기
              </button>
            )}
            <button
              type="button"
              aria-label={`사진 ${i + 1} 빼기`}
              onClick={() => {
                keepFocus(() => remove(photo.key))
                notify(`${i + 1}번 사진을 뺐습니다.`, { quiet: true })
              }}
              className="absolute top-0 right-0 flex size-9 items-center justify-center hover:text-danger"
            >
              {/* 누르는 크기는 36px이고, 사진 위에서도 보이게 작은 동그라미를 깐다 */}
              <span className="flex size-6 items-center justify-center rounded-full bg-page/90 text-lg leading-none">×</span>
            </button>
          </li>
        ))}
        {photos.length < MAX_PHOTOS && (
          <li>
            <button
              type="button"
              ref={addButton}
              onClick={() => input.current?.click()}
              className={`border border-dashed border-mute text-[15px] font-semibold text-dim hover:border-ink hover:text-ink ${tileClass}`}
            >
              사진 넣기
            </button>
          </li>
        )}
      </ul>
      <input
        ref={input}
        type="file"
        accept="image/*"
        multiple
        aria-label="사진 파일"
        className="hidden"
        onChange={(e) => {
          const files = [...(e.target.files ?? [])]
          e.target.value = '' // 뺀 사진을 다시 골라도 바뀐 것으로 알게
          if (files.length > 0) keepFocus(() => add(files))
        }}
      />
      {notes.map((note, i) => (
        <Notice key={i} kind="error">
          <span className="wrap-anywhere">{note}</span>
        </Notice>
      ))}
      {photos.map(
        ({ key, error }, i) =>
          error && (
            <Notice key={key} kind="error">
              {i + 1}번 사진을 올리지 못했습니다. {error}
            </Notice>
          ),
      )}
    </div>
  )
}
