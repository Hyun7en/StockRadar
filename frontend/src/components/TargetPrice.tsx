import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useLocation, useNavigate } from 'react-router'
import { isLoginNeeded } from '../api/client'
import { useSetTargetPrice, useTrackProduct, type Tracking } from '../api/interests'
import { formatWon, isInStock, type Product } from '../api/products'
import { isTrialProduct } from '../demo'
import { inputClass, outlineButtonClass, PriceInput } from './form'

/** 저장한 결과. 그 뒤에 목표가가 달라지면 맞지 않는 말이 되므로 그때의 목표가를 함께 둔다 */
type Result = { text: string; error?: boolean; target?: number | null }

/** 제품 상세의 목표가 (#249, #356). 알림을 받지 않는 제품이면 저장할 때 등록까지 함께 한다 */
export default function TargetPrice({ product, tracking }: { product: Product; tracking: Tracking }) {
  const { productStoreId, productUrl } = product
  const track = useTrackProduct()
  const change = useSetTargetPrice(productStoreId)
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const target = tracking.targets.get(productStoreId)
  /** 쓰는 중인 값. null이면 입력칸 대신 저장한 목표가를 보여 준다 */
  const [draft, setDraft] = useState<string | null>(null)
  const [result, setResult] = useState<Result | null>(null)
  const shown = result && (result.error || result.target === target) ? result : null
  const pending = !tracking.ready || track.isPending || change.isPending

  // 알림을 끄면 목표가도 지워지므로 쓰던 값까지 처음으로 돌린다
  const tracked = target !== undefined
  const [wasTracked, setWasTracked] = useState(tracked)
  if (tracked !== wasTracked) {
    setWasTracked(tracked)
    if (!tracked) setDraft(null)
  }

  // 누른 버튼이 사라지므로 초점을 이어 준다: 저장과 취소는 [바꾸기]로, 지우기는 칸 전체로(입력칸으로 옮기면 휴대폰 자판이 올라온다)
  const focusNext = useRef<'change' | 'box' | null>(null)
  const changeButton = useRef<HTMLButtonElement>(null)
  const box = useRef<HTMLDivElement>(null)
  useEffect(() => {
    const next = focusNext.current === 'change' ? changeButton.current : focusNext.current === 'box' && !target ? box.current : null
    if (!next) return
    next.focus()
    focusNext.current = null
  })

  const save = (targetPrice: number | null) => {
    const goLogin = () => navigate('/login', { state: { from: pathname } })
    if (!tracking.loggedIn) return goLogin()
    const options = {
      onSuccess: () => {
        setDraft(null)
        setResult({ text: savedText(!tracked, targetPrice, productUrl), target: targetPrice })
        focusNext.current = targetPrice ? 'change' : 'box'
      },
      onError: (error: Error) => (isLoginNeeded(error) ? goLogin() : setResult({ text: error.message, error: true })),
    }
    if (!tracked) track.mutate({ productStoreId, targetPrice: targetPrice! }, options)
    else change.mutate(targetPrice, options)
  }
  const onSubmit = (e: FormEvent) => {
    e.preventDefault()
    if (tracking.loggedIn && !draft) return setResult({ text: '목표가를 입력해 주세요.', error: true })
    save(Number(draft))
  }

  return (
    <div ref={box} tabIndex={-1} role="group" aria-label="목표가" className="outline-none">
      {target && draft === null ? (
        <div className="flex flex-wrap items-center justify-between gap-x-2.5 gap-y-1">
          <p>
            <span className="block text-sm text-dim">목표가</span> <span className="text-lg font-semibold tabular-nums">{formatWon(target)}</span>
          </p>
          <div className="flex gap-2">
            <button
              ref={changeButton}
              type="button"
              onClick={() => {
                setDraft(String(target))
                setResult(null)
              }}
              className={`${outlineButtonClass} px-3.5!`}
            >
              바꾸기
            </button>
            <button type="button" disabled={pending} onClick={() => save(null)} className="min-h-11 px-1 text-[15px] font-semibold text-dim hover:text-ink">
              지우기
            </button>
          </div>
        </div>
      ) : (
        <form onSubmit={onSubmit} noValidate className="flex flex-wrap items-end gap-2.5">
          <label className="min-w-32 flex-1 space-y-1">
            <span className="block text-sm text-dim">목표가 (선택)</span>
            <PriceInput
              digits={draft ?? ''}
              autoFocus={draft !== null}
              placeholder="예: 900,000"
              aria-describedby="target-price-note"
              aria-invalid={shown?.error}
              onChange={(next) => {
                setDraft(next)
                setResult(null)
              }}
              className={`${inputClass} w-full tabular-nums`}
            />
          </label>
          <button type="submit" disabled={pending} className={`${outlineButtonClass} px-3.5!`}>
            저장
          </button>
          {target && (
            <button
              type="button"
              onClick={() => {
                setDraft(null)
                setResult(null)
                focusNext.current = 'change'
              }}
              className="min-h-11 px-1 text-[15px] font-semibold text-dim hover:text-ink"
            >
              취소
            </button>
          )}
        </form>
      )}
      {/* 안내가 있던 자리에 결과를 보여 준다. 화면 읽기 프로그램이 읽도록 늘 같은 자리에 둔다 */}
      <p id="target-price-note" role="status" className={`mt-1.5 min-h-10 text-sm break-keep ${shown?.error ? 'text-danger' : shown ? 'text-accent' : 'text-dim'}`}>
        {shown?.text ??
          (isInStock(product)
            ? '이 가격 이하가 되면 한 번 알려 드립니다.'
            : '다시 들어왔을 때 이 가격 이하면 한 번 알려 드립니다. 품절인 동안에는 어떤 금액이든 적을 수 있습니다.')}
      </p>
    </div>
  )
}

function savedText(registered: boolean, targetPrice: number | null, productUrl: string) {
  if (targetPrice === null) return '목표가를 지웠습니다. 재고 알림은 계속 받습니다.'
  if (!registered) return '목표가를 저장했습니다.'
  return isTrialProduct(productUrl)
    ? '목표가를 저장했습니다. 재고가 들어오면 한 번 알리고 자동으로 해제합니다.'
    : '목표가를 저장하고 알림을 받습니다.'
}
