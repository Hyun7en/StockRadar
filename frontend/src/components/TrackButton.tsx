import { useState } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { isLoginNeeded } from '../api/client'
import { useDeleteInterest, useTrackProduct, type Tracking } from '../api/interests'
import { formatWon, type Product } from '../api/products'
import { isTrialProduct } from '../demo'
import Bell from './Bell'
import ConfirmDialog from './ConfirmDialog'
import { outlineButtonClass, trackedButtonClass } from './form'
import { useNotify } from './notify'

const OFF = '알림 받기'
const ON = '알림 받는 중'

/**
 * 알림 받기와 해제 (#247). 켜면 종이 눈을 뜬다 (#355). 버튼 크기는 그대로여서 표의 줄이 움직이지 않는다.
 * 목록의 줄마다 있어 파란 바탕이 아니라 테두리 버튼이다 (ADR 0025).
 */
export default function TrackButton({ product, tracking, seller, iconOnly = false, className = '' }: {
  product: Product
  tracking: Tracking
  /** 한 카드에 판매처가 여럿이면 어느 판매처의 버튼인지 이름으로 구분한다 (#354) */
  seller?: string | null
  /** 자리가 좁으면 종만 보인다. 이름은 화면 읽기 프로그램이 읽는다 */
  iconOnly?: boolean
  /** 폭과 여백만 정한다. 색과 테두리는 켜졌는지에 따라 여기서 정한다 */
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
        notify('재고가 바뀌면 알려 드릴게요', {
          expression: 'awake',
          detail: isTrialProduct(productUrl) ? '재고가 들어오면 한 번 알려 드리고 자동으로 해제돼요' : undefined,
        }),
      onError,
    })
  const stop = () =>
    untrack.mutate(productStoreId, { onSuccess: () => notify('알림을 껐어요. 다시 잘게요', { expression: 'sleep' }), onError })

  const onClick = () => {
    if (!tracking.loggedIn) goLogin()
    else if (!tracked) start()
    else if (targetPrice) setConfirming(true)
    else stop()
  }

  return (
    <>
      <button type="button" onClick={onClick} disabled={!tracking.ready || track.isPending || untrack.isPending} aria-label={seller || iconOnly ? `${seller ? `${seller} ` : ''}${tracked ? ON : OFF}` : undefined} className={`${tracked ? trackedButtonClass : outlineButtonClass} gap-2 ${className}`}>
        <Bell awake={tracked} />
        {/* 두 글자를 겹쳐 두고 하나만 보이게 해서, 폭이 늘 긴 쪽에 맞는다 */}
        <span className={iconOnly ? 'hidden' : 'grid justify-items-center *:col-start-1 *:row-start-1'}>
          <span>{tracked ? ON : OFF}</span>
          <span aria-hidden="true" className="invisible">
            {tracked ? OFF : ON}
          </span>
        </span>
      </button>
      {confirming && (
        <ConfirmDialog
          title="알림을 끌까요?"
          message={`정해 둔 목표가 ${formatWon(targetPrice ?? 0)}도 함께 지워집니다.`}
          confirmLabel="알림 끄기"
          onConfirm={stop}
          onClose={() => setConfirming(false)}
        />
      )}
    </>
  )
}
