import { useState } from 'react'
import { useGuestIp } from '../api/boards'
import { textButtonClass } from './form'
import { LoadError } from './Guide'

/** 관리자용 비회원 작성 IP (#215). 눌렀을 때만 요청한다 */
export default function GuestIp({ kind, id }: { kind: 'boards' | 'comments'; id: number }) {
  const [open, setOpen] = useState(false)
  const { data, error } = useGuestIp(kind, id, open)

  if (!open) {
    return (
      <button type="button" className={textButtonClass} onClick={() => setOpen(true)}>
        작성 IP 보기
      </button>
    )
  }
  if (error) return <LoadError error={error} small />
  if (!data) return <span className="py-1 text-sm text-dim">불러오는 중…</span>
  return (
    <span role="status" className="py-1 text-sm">
      {data.ip ? `작성 IP ${data.ip}` : '작성 IP는 3개월이 지나 지웠습니다.'}
    </span>
  )
}
