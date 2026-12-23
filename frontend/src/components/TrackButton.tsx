import { useQueryClient } from '@tanstack/react-query'
import { useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router'
import { isLoggedIn, type Me } from '../api/auth'
import { ApiError } from '../api/client'
import { useTrackProduct, type Product } from '../api/products'
import { isTrialProduct } from '../demo'
import { linkClass, smallOutlineButtonClass } from './form'

/** 알림 받기 (관심상품 등록). 목록의 행마다 있어 금색이 아니라 테두리 버튼이다 (ADR 0024) */
export default function TrackButton({ product }: { product: Product }) {
  // 로그인 여부는 누를 때만 필요해서 캐시에서 읽는다. 행마다 useMe()로 구독하면, 목록이 그려진 뒤 붙는
  // 구독 때문에 auth/me를 한 번 더 요청한다 (#106). me는 Layout이 화면을 열 때 받아 둔다
  const client = useQueryClient()
  const track = useTrackProduct()
  const [notice, setNotice] = useState<string | null>(null)
  const navigate = useNavigate()
  const { pathname } = useLocation()
  // 로그인 뒤 이 화면으로 돌아온다
  const goLogin = () => navigate('/login', { state: { from: pathname } })

  const onClick = () => {
    if (!isLoggedIn(client.getQueryData<Me>(['me']))) {
      goLogin()
      return
    }
    track.mutate(product.productStoreId, {
      onSuccess: () =>
        setNotice(`관심상품에 등록했습니다.${isTrialProduct(product.productUrl) ? ' 재고가 들어오면 한 번 알리고 자동으로 해제합니다.' : ''}`),
      onError: (e) => (e instanceof ApiError && e.status === 401 ? goLogin() : setNotice(e.message)),
    })
  }

  return (
    <div className="flex items-center gap-2">
      <button
        type="button"
        onClick={onClick}
        disabled={track.isPending}
        className={smallOutlineButtonClass}
      >
        알림 받기
      </button>
      {notice && (
        <span role="status" className="text-xs text-silk-dim">
          {notice}
          {track.isSuccess && (
            <>
              {' '}
              <Link to="/wishlist" className={`whitespace-nowrap text-silk ${linkClass}`}>
                목표가 설정
              </Link>
            </>
          )}
        </span>
      )}
    </div>
  )
}
