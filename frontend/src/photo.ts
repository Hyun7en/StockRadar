/** 글에 붙이는 사진을 올리기 전에 브라우저에서 줄인다 (#277). 서버는 2000×2000, 3MB까지의 JPEG만 받는다 (ADR 0029) */
export const MAX_SIDE = 1600
export const MAX_BYTES = 3 * 1024 * 1024
const QUALITIES = [0.85, 0.7, 0.5]

/**
 * 긴 변이 1600px을 넘지 않는 JPEG로 바꾼다. 투명한 부분은 흰색이 된다. 브라우저가 열 수 없는 파일이면 던진다.
 * 휴대폰 사진은 createImageBitmap이 방향 정보대로 바로 세워 준다. 이것이 기본값이고,
 * 옵션(imageOrientation)은 옛 브라우저에서 값의 이름이 달라 오류가 나므로 넣지 않는다
 */
export async function shrinkPhoto(file: Blob): Promise<Blob> {
  const bitmap = await createImageBitmap(file)
  const canvas = document.createElement('canvas')
  try {
    const scale = Math.min(1, MAX_SIDE / Math.max(bitmap.width, bitmap.height))
    canvas.width = Math.max(1, Math.round(bitmap.width * scale))
    canvas.height = Math.max(1, Math.round(bitmap.height * scale))
    const context = canvas.getContext('2d')!
    context.fillStyle = '#ffffff'
    context.fillRect(0, 0, canvas.width, canvas.height)
    context.imageSmoothingQuality = 'high'
    context.drawImage(bitmap, 0, 0, canvas.width, canvas.height)
  } finally {
    bitmap.close() // 큰 사진은 수십 MB를 쓴다. 치워질 때까지 기다리지 않는다
  }
  try {
    let photo: Blob | null = null
    for (const quality of QUALITIES) {
      photo = await new Promise<Blob | null>((resolve) => canvas.toBlob(resolve, 'image/jpeg', quality))
      if (photo && photo.size <= MAX_BYTES) break
    }
    if (!photo) throw new Error('JPEG로 바꾸지 못했습니다')
    return photo
  } finally {
    canvas.width = canvas.height = 0
  }
}
