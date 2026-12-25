import { useEffect, useRef, useState } from 'react'
import { imageUrl, useUploadImage, type BoardImage } from '../api/boards'
import { ApiError } from '../api/client'
import { shrinkPhoto } from '../photo'
import { useNotify } from './notify'

export const MAX_PHOTOS = 4

/** 글쓰기 화면의 사진 한 장. done이면 올라간 것이고 imageId가 있다 */
export type Photo = {
  key: number
  state: 'uploading' | 'done' | 'failed'
  /** 보여 줄 주소. 줄이는 동안에는 없다 */
  src?: string
  imageId?: string
  /** 줄인 사진. 다시 올릴 때 쓴다 */
  blob?: Blob
  error?: string
}

export type Photos = ReturnType<typeof usePhotos>

/** 글쓰기 화면의 사진 (#277). 고르면 하나씩 차례로 줄여서 올린다. 실패해도 스스로 다시 올리지 않는다 (서버가 1시간에 20번까지만 받는다) */
export function usePhotos(initial: BoardImage[]) {
  const [photos, setPhotos] = useState<Photo[]>(() =>
    initial.map(({ imageId }, i) => ({ key: -1 - i, state: 'done', src: imageUrl(imageId), imageId })),
  )
  /** 넣지 못한 파일의 안내 */
  const [notes, setNotes] = useState<string[]>([])
  const { mutateAsync: upload } = useUploadImage()
  const notify = useNotify()
  const nextKey = useRef(0)
  const queue = useRef(Promise.resolve())
  /** 고른 사진 중 화면에 남아 있는 것 → 미리보기 주소 */
  const [live] = useState(() => new Map<number, string | undefined>())

  const drop = (key: number) => {
    const url = live.get(key)
    if (url) URL.revokeObjectURL(url)
    live.delete(key)
  }
  // 화면을 떠나면 남은 사진은 올리지 않는다
  useEffect(() => () => [...live.keys()].forEach(drop), []) // eslint-disable-line react-hooks/exhaustive-deps

  const patch = (key: number, change: Partial<Photo>) =>
    setPhotos((all) => all.map((photo) => (photo.key === key ? { ...photo, ...change } : photo)))

  const send = async (key: number, blob: Blob) => {
    if (!live.has(key)) return
    try {
      const { imageId } = await upload(blob)
      if (!live.has(key)) return // 올리는 동안 뺐다. 글에 붙지 않은 사진은 서버가 하루 뒤 지운다
      patch(key, { state: 'done', imageId, blob: undefined })
      notify('사진을 올렸습니다.', { quiet: true })
    } catch (e) {
      patch(key, { state: 'failed', error: e instanceof ApiError ? e.message : '서버에 연결하지 못했습니다.' })
    }
  }

  const shrinkAndSend = async (key: number, file: File) => {
    if (!live.has(key)) return
    let blob
    try {
      blob = await shrinkPhoto(file)
    } catch {
      if (!live.has(key)) return
      drop(key)
      setPhotos((all) => all.filter((photo) => photo.key !== key))
      setNotes((all) => [...all, `${file.name}: 이 브라우저에서 열 수 없는 사진입니다. JPEG나 PNG로 바꿔 주세요.`])
      return
    }
    if (!live.has(key)) return
    const src = URL.createObjectURL(blob)
    live.set(key, src)
    patch(key, { src, blob })
    await send(key, blob)
  }

  return {
    photos,
    notes,
    /** 저장할 수 없는 이유. 없으면 저장할 수 있다 */
    blocked: photos.some((photo) => photo.state === 'uploading')
      ? '사진을 다 올리면 저장할 수 있습니다.'
      : photos.some((photo) => photo.state === 'failed')
        ? '올리지 못한 사진을 다시 올리거나 빼 주세요.'
        : undefined,
    add(files: File[]) {
      const taken = files.slice(0, MAX_PHOTOS - photos.length).map((file) => ({ file, key: nextKey.current++ }))
      const left = files.length - taken.length
      setNotes(left > 0 ? [`사진은 ${MAX_PHOTOS}장까지 넣을 수 있어 ${left}장을 뺐습니다.`] : [])
      setPhotos((all) => [...all, ...taken.map(({ key }): Photo => ({ key, state: 'uploading' }))])
      for (const { key, file } of taken) {
        live.set(key, undefined)
        queue.current = queue.current.then(() => shrinkAndSend(key, file))
      }
    },
    retry({ key, blob }: Photo) {
      patch(key, { state: 'uploading', error: undefined })
      queue.current = queue.current.then(() => send(key, blob!))
    },
    remove(key: number) {
      drop(key)
      setPhotos((all) => all.filter((photo) => photo.key !== key))
    },
  }
}
