import { useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { isLoginNeeded } from '../api/client'
import { useDeleteInterest, useTrackProduct, type Tracking } from '../api/interests'
import { formatWon, type Product } from '../api/products'
import { isTrialProduct } from '../demo'
import ConfirmDialog from './ConfirmDialog'
import { smallOutlineButtonClass } from './form'
import { useNotify } from './notify'

const OFF = '알림 받기'
const ON = '알림 받는 중'

/**
 * 알림 받기와 해제 (#247). 누르면 글자만 바뀌고 버튼 크기는 그대로여서 표의 줄이 움직이지 않는다.
 * 목록의 줄마다 있어 파란 바탕이 아니라 테두리 버튼이다 (ADR 0025).
 */
export default function TrackButton({ product, tracking, seller, className = smallOutlineButtonClass }: {
  product: Product
  tracking: Tracking
  /** 한 카드에 판매처가 여럿이면 어느 판매처의 버튼인지 이름으로 구분한다 (#354) */
  seller?: string | null
  className?: string
}) {
  const { productStoreId, productUrl } = product
  const track = useTrackProduct()
  const untrack = useDeleteInterest()
  const notify = useNotify()
  const navigate = useNavigate()
  const { pathname, search } = useLocation()
  const [confirming, setConfirming] = useState(false)

  const tracked = tracking.targets.has(productStoreId)
  const targetPrice = tracking.targets.get(productStoreId)

  // 로그인 뒤 이 화면으로, 목록의 조건과 쪽까지 그대로 돌아온다
  const goLogin = () => navigate('/login', { state: { from: pathname + search } })
  const onError = (e: Error) => (isLoginNeeded(e) ? goLogin() : notify(e.message))

  const start = () =>
    track.mutate({ productStoreId }, {
      onSuccess: () =>
        isTrialProduct(productUrl)
          ? notify('알림을 받습니다. 재고가 들어오면 한 번 알리고 자동으로 해제합니다.')
          : notify('내 상품에 넣었습니다. 재고가 바뀌면 알려 드립니다.', { quiet: true }),
      onError,
    })
  const stop = () =>
    untrack.mutate(productStoreId, { onSuccess: () => notify('알림을 해제했습니다.', { quiet: true }), onError })

  const onClick = () => {
    if (!tracking.loggedIn) goLogin()
    else if (!tracked) start()
    else if (targetPrice) setConfirming(true)
    else stop()
  }

  return (
    <>
      <button type="button" onClick={onClick} disabled={!tracking.ready || track.isPending || untrack.isPending} aria-label={seller ? `${seller} ${tracked ? ON : OFF}` : undefined} className={className}>
        {/* 두 글자를 겹쳐 두고 하나만 보이게 해서, 폭이 늘 긴 쪽에 맞는다 */}
        <span className="grid justify-items-center *:col-start-1 *:row-start-1">
          <span>{tracked ? ON : OFF}</span>
          <span aria-hidden="true" className="invisible">
            {tracked ? OFF : ON}
          </span>
        </span>
      </button>
      {confirming && (
        <ConfirmDialog
          title="알림을 그만 받을까요?"
          message={`정해 둔 목표가 ${formatWon(targetPrice ?? 0)}도 함께 지워집니다.`}
          confirmLabel="그만 받기"
          onConfirm={stop}
          onClose={() => setConfirming(false)}
        />
      )}
    </>
  )
}
