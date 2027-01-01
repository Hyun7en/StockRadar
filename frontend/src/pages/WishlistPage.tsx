import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import { isLoginNeeded } from '../api/client'
import {
  useDeleteInterest,
  useInterests,
  useNotificationSettings,
  useSaveNotificationSettings,
  useSetTargetPrice,
  type Interest,
  type NotificationSettings,
} from '../api/interests'
import { cardKind, formatWon, stockLabel } from '../api/products'
import { CardTile } from '../components/CardArt'
import ConfirmDialog from '../components/ConfirmDialog'
import { buttonClass, inputClass, linkClass, Notice, outlineButtonClass, PriceInput } from '../components/form'
import { LoadError } from '../components/Guide'
import MyList from '../components/MyList'
import { useNotify } from '../components/notify'
import { usePageParam } from '../components/pageParam'
import StockStrip from '../components/StockStrip'
import { isDemo } from '../demo'
import { targetDrafts } from '../targetDrafts'

/** 내 상품: 알림 받을 곳과 알림 받는 상품 (#263) */
export default function WishlistPage() {
  const interests = useInterests(usePageParam())

  // 화면을 옮겨도 고친 목표가는 남지만, 새로고침하거나 탭을 닫으면 사라지므로 브라우저가 묻게 한다
  useEffect(() => {
    const warn = (e: BeforeUnloadEvent) => targetDrafts.size > 0 && e.preventDefault()
    window.addEventListener('beforeunload', warn)
    return () => window.removeEventListener('beforeunload', warn)
  }, [])

  return (
    <div className="space-y-7">
      <ChannelForm />
      <MyList
        title="알림 받는 제품"
        query={interests}
        empty={{ text: '알림 받는 제품이 없습니다. 제품에서 알림 받기를 누르면 여기에 모입니다.', to: '/products', action: '제품 보기' }}
        itemKey={(item) => item.productStoreId}
        Row={InterestRow}
      />
      <div className="space-y-1 text-sm break-keep text-dim">
        <p>목표가를 정하면 재고가 있고 그 가격 이하가 되었을 때 한 번 알려 드립니다. 비우고 저장하면 꺼집니다.</p>
        {isDemo() && <p>"5분마다 재고 변경" 제품은 재고가 들어왔다고 한 번 알린 뒤 자동으로 해제됩니다.</p>}
      </div>
    </div>
  )
}

const CHANNELS: { key: keyof NotificationSettings; label: string; hint: string }[] = [
  { key: 'emailNotification', label: '이메일', hint: '가입한 이메일로 보냅니다' },
  { key: 'discordNotification', label: '디스코드', hint: 'DM으로 보냅니다' },
  { key: 'smsNotification', label: '문자', hint: '내 휴대폰 번호로 보냅니다' },
]

/** 재고가 바뀌거나 목표가가 되면 어디로 알릴지 */
function ChannelForm() {
  const { data: saved, error } = useNotificationSettings()
  const save = useSaveNotificationSettings()
  const notify = useNotify()
  // 고치기 전에는 서버 값을 그대로 보여 준다
  const [edited, setEdited] = useState<NotificationSettings | null>(null)
  const draft = edited ?? saved

  return (
    <section className="space-y-3.5 rounded-xl bg-panel px-6 py-5.5">
      <h2 className="text-lg font-semibold">어디로 알려 드릴까요?</h2>
      {error && <LoadError error={error} small />}
      {!error && (
        <form
          onSubmit={(e) => {
            e.preventDefault()
            if (draft) save.mutate(draft, { onSuccess: () => notify('알림 받을 곳을 저장했습니다.') })
          }}
          // 받기 전에도 자리를 둬서 아래 목록이 밀리지 않는다
          className={`space-y-3.5 ${draft ? '' : 'invisible'}`}
        >
          <div className="flex flex-col gap-x-8 gap-y-3 md:flex-row md:items-center">
            {/* 공개 사이트는 문자를 보내지 않는다 (ADR 0021) */}
            {CHANNELS.filter(({ key }) => !(isDemo() && key === 'smsNotification')).map(({ key, label, hint }) => (
              <label key={key} className="flex min-h-11 flex-1 cursor-pointer items-center gap-3">
                <input
                  type="checkbox"
                  className="size-5 shrink-0"
                  checked={draft?.[key] ?? false}
                  onChange={(e) => {
                    save.reset()
                    if (draft) setEdited({ ...draft, [key]: e.target.checked })
                  }}
                />
                <span>
                  <span className="block font-semibold">{label}</span> <span className="block text-sm text-dim">{hint}</span>
                </span>
              </label>
            ))}
            <button type="submit" disabled={save.isPending} className={`${buttonClass} min-w-28 self-start md:self-auto`}>
              저장
            </button>
          </div>
          <p className="text-sm break-keep text-dim">
            디스코드로 받으려면{' '}
            <Link to="/profile" className={`text-ink ${linkClass}`}>
              회원 정보
            </Link>
            에서 디스코드 계정을 연결하고, StockRadar 봇과 같은 디스코드 서버에 있어야 합니다.
          </p>
          {save.error && <Notice kind="error">{save.error.message}</Notice>}
        </form>
      )}
    </section>
  )
}

/** 768px부터 윗줄에 이름, 재고, 가격이 있고 아랫줄에 목표가와 알림 끄기가 있다 (#340) */
function InterestRow({ item, removed }: { item: Interest; removed: () => void }) {
  const stock = stockLabel(item)
  return (
    <li className="grid grid-cols-[116px_minmax(0,1fr)] items-center gap-x-4 gap-y-3 py-4.5 md:grid-cols-[116px_minmax(0,1fr)_124px_110px] md:gap-x-6">
      <div className="rounded-lg bg-panel px-1.5 py-2 md:row-span-2">
        <CardTile kind={cardKind(item.productName)} />
      </div>
      <div>
        <Link to={`/product-stores/${item.productStoreId}`} className="text-[17px] font-semibold break-keep wrap-anywhere underline-offset-4 hover:underline">
          {item.productName}
        </Link>
        <p className="text-sm text-dim">{item.storeName}</p>
      </div>
      <div className="space-y-1.5">
        <StockStrip days={item.dailyStock} now={stock.text} />
        <p className={`text-sm font-semibold ${stock.className}`}>{stock.text}</p>
      </div>
      {item.currentPrice ? (
        <p className="text-lg font-semibold tabular-nums md:text-right">{formatWon(item.currentPrice)}</p>
      ) : (
        <p className="text-sm text-dim md:text-right">가격 정보 없음</p>
      )}
      <TargetPrice item={item} removed={removed} />
    </li>
  )
}

/** 목표가와 알림 끄기. 저장 버튼은 값을 바꿨을 때만 입력칸 안의 정해 둔 자리에 나와서 줄이 움직이지 않는다 */
function TargetPrice({ item, removed }: { item: Interest; removed: () => void }) {
  const { productStoreId, productName, targetPrice } = item
  const save = useSetTargetPrice(productStoreId)
  const remove = useDeleteInterest()
  const notify = useNotify()
  const saved = targetPrice ? String(targetPrice) : ''
  // 고치기 전에는 저장된 목표가를 그대로 보여 준다
  const [draft, setDraft] = useState(() => targetDrafts.get(productStoreId))
  const digits = draft ?? saved
  const changed = digits !== saved
  const [confirming, setConfirming] = useState(false)
  const form = useRef<HTMLFormElement>(null)
  const saveButton = useRef<HTMLButtonElement>(null)
  /** 두 번 눌러도 요청은 한 번만 보낸다. isPending은 다시 그린 뒤에야 바뀐다 */
  const busy = useRef(false)
  const errorId = `target-error-${productStoreId}`

  const edit = (next: string | undefined) => {
    setDraft(next)
    if (next === undefined) targetDrafts.delete(productStoreId)
    else targetDrafts.set(productStoreId, next)
  }

  const onSave = async () => {
    if (!changed || busy.current) return
    busy.current = true
    try {
      await save.mutateAsync(digits ? Number(digits) : null)
    } catch {
      return // save.error로 보여 준다
    } finally {
      busy.current = false
    }
    notify(digits ? '목표가를 저장했습니다.' : '목표가를 지웠습니다. 재고 알림은 계속 받습니다.')
    if (targetDrafts.get(productStoreId) !== digits) return // 저장하는 동안 또 고쳤다
    // 저장 버튼이 사라지기 전에 키보드 위치를 옮긴다. 입력칸으로 옮기면 휴대폰 자판이 다시 올라온다
    if (document.activeElement === saveButton.current) form.current?.focus()
    edit(undefined)
  }

  const onRemove = async () => {
    if (busy.current) return
    busy.current = true
    try {
      await remove.mutateAsync(productStoreId)
    } catch (e) {
      if (!isLoginNeeded(e)) notify((e as Error).message) // 로그인이 끝났으면 화면 위에 안내가 나온다 (#226)
      return
    } finally {
      busy.current = false
    }
    targetDrafts.delete(productStoreId)
    notify('알림을 껐어요. 다시 잘게요', { expression: 'sleep' })
    removed()
  }

  return (
    <div className="col-span-full md:col-start-2">
      <div className="flex items-end justify-between gap-4 md:gap-6">
        <form
          ref={form}
          tabIndex={-1}
          aria-label={`${productName} 목표가`}
          onSubmit={(e) => {
            e.preventDefault()
            onSave()
          }}
          className="relative min-w-0 flex-1 outline-none md:flex-none"
        >
          <label className="flex flex-col gap-x-3 gap-y-0.5 md:flex-row md:items-center">
            <span className="text-sm text-dim">목표가</span>
            <PriceInput
              digits={digits}
              placeholder="정하지 않음"
              aria-invalid={!!save.error}
              aria-describedby={save.error ? errorId : undefined}
              onChange={(next) => {
                save.reset()
                edit(next === saved ? undefined : next)
              }}
              className={`${inputClass} w-full pr-16 text-[15px] tabular-nums md:w-45`}
            />
          </label>
          <button
            ref={saveButton}
            type="submit"
            aria-label={`${productName} 목표가 저장`}
            className={`absolute right-0 bottom-0 h-11 w-14 rounded-r-lg border border-mute text-sm font-semibold hover:border-ink ${changed ? '' : 'invisible'}`}
          >
            저장
          </button>
        </form>
        <button
          type="button"
          aria-label={`${productName} 알림 끄기`}
          onClick={() => (targetPrice || digits ? setConfirming(true) : onRemove())}
          className={outlineButtonClass}
        >
          알림 끄기
        </button>
      </div>
      {save.error && !isLoginNeeded(save.error) && (
        <div id={errorId} className="mt-1.5">
          <Notice kind="error">{save.error.message}</Notice>
        </div>
      )}
      {confirming && (
        <ConfirmDialog
          title="알림을 끌까요?"
          message={targetPrice ? `정해 둔 목표가 ${formatWon(targetPrice)}도 함께 지워집니다.` : '저장하지 않은 목표가도 함께 지워집니다.'}
          confirmLabel="알림 끄기"
          onConfirm={onRemove}
          onClose={() => setConfirming(false)}
        />
      )}
    </div>
  )
}
