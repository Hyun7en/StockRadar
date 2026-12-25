import { useState } from 'react'
import { imageUrl, type BoardImage } from '../api/boards'

/** 사진 하나. 불러오지 못하면 깨진 그림 대신 같은 자리에 글로 알린다 */
export function PhotoImage({ src, alt, lazy, className }: { src: string; alt: string; lazy?: boolean; className: string }) {
  const [failed, setFailed] = useState(false)
  if (failed) {
    return <span className="flex size-full items-center justify-center p-2 text-center text-xs break-keep text-dim">사진을 불러오지 못했습니다</span>
  }
  return <img src={src} alt={alt} loading={lazy ? 'lazy' : undefined} onError={() => setFailed(true)} className={className} />
}

/**
 * 글에 붙은 사진 (#277). 넣은 순서대로 쌓고, 누르면 새 탭에서 크게 본다.
 * 서버가 준 가로세로로 자리를 먼저 잡아 아래 내용이 밀리지 않는다. 작은 사진은 늘리지 않고, 세로로 긴 사진은 화면 높이의 80%까지다
 */
export function PostPhotos({ images }: { images: BoardImage[] }) {
  return (
    <div className="space-y-3">
      {images.map(({ imageId, width, height }, i) => {
        const name = `사진 ${i + 1}/${images.length}`
        return (
          <a
            key={imageId}
            href={imageUrl(imageId)}
            target="_blank"
            rel="noreferrer"
            aria-label={`${name} 새 탭에서 크게 보기`}
            className="block rounded-lg bg-panel"
            style={{ width: `min(100%, ${width}px, ${((80 * width) / height).toFixed(2)}svh)`, aspectRatio: `${width} / ${height}` }}
          >
            <PhotoImage src={imageUrl(imageId)} alt={name} lazy={i > 0} className="size-full rounded-lg" />
          </a>
        )
      })}
    </div>
  )
}
