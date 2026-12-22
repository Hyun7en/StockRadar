import { useState } from 'react'
import { Link } from 'react-router'
import {
  useDeleteInterest,
  useInterests,
  useNotificationSettings,
  useSaveNotificationSettings,
  useSetTargetPrice,
  type Interest,
  type NotificationSettings,
} from '../api/interests'
import { formatWon, productCategoryLabel, stockLabel } from '../api/products'
import { buttonClass, Notice } from '../components/form'
import Pagination from '../components/Pagination'
import { isDemo } from '../demo'

export default function WishlistPage() {
  return (
    <section className="space-y-10">
      <div className="space-y-2">
        <h1 className="text-2xl font-bold">관심상품</h1>
        {isDemo() && <p className="text-sm text-gray-600">"5분마다 재고 변경" 상품은 재고가 들어왔다고 한 번 알린 뒤 자동으로 해제됩니다.</p>}
      </div>
      <SettingsForm />
      <InterestTable />
    </section>
  )
}

const channels: { key: keyof NotificationSettings; label: string }[] = [
  { key: 'emailNotification', label: '이메일' },
  { key: 'smsNotification', label: 'SMS' },
  { key: 'discordNotification', label: 'Discord' },
]

/** 재고가 바뀌거나 목표가가 되면 어느 채널로 알릴지 */
function SettingsForm() {
  const { data: saved, error } = useNotificationSettings()
  const save = useSaveNotificationSettings()
  // 고치기 전에는 서버 값을 그대로 보여 준다
  const [edited, setEdited] = useState<NotificationSettings | null>(null)
  const draft = edited ?? saved

  return (
    <div className="space-y-3 rounded border bg-white p-4">
      <h2 className="font-semibold">알림 받을 채널</h2>
      {error && <Notice kind="error">{error.message}</Notice>}
      {draft && (
        <form
          onSubmit={(e) => {
            e.preventDefault()
            save.mutate(draft)
          }}
          className="space-y-3"
        >
          <div className="flex gap-6">
            {/* 공개 사이트는 문자를 보내지 않는다 (ADR 0021) */}
            {channels.filter(({ key }) => !(isDemo() && key === 'smsNotification')).map(({ key, label }) => (
              <label key={key} className="flex items-center gap-2">
                <input
                  type="checkbox"
                  checked={draft[key]}
                  onChange={(e) => {
                    save.reset()
                    setEdited({ ...draft, [key]: e.target.checked })
                  }}
                />
                {label}
              </label>
            ))}
          </div>
          <p className="text-xs text-gray-500">
            Discord DM은{' '}
            <Link to="/profile" className="text-blue-600 hover:underline">
              내 정보
            </Link>
            에서 디스코드 계정을 연결하고, StockRadar 봇과 같은 디스코드 서버에 있어야 받을 수 있습니다.
          </p>
          <div className="flex items-center gap-3">
            <button type="submit" disabled={save.isPending} className={buttonClass}>
              설정 저장
            </button>
            {save.isSuccess && <Notice kind="success">저장했습니다.</Notice>}
            {save.error && <Notice kind="error">{save.error.message}</Notice>}
          </div>
        </form>
      )}
    </div>
  )
}

function InterestTable() {
  const [page, setPage] = useState(0)
  const { data, isPending, error } = useInterests(page)
  const remove = useDeleteInterest()

  const onDelete = (productStoreId: number) =>
    remove.mutate(productStoreId, {
      // 페이지의 마지막 항목을 지우면 빈 페이지가 되므로 앞 페이지로
      onSuccess: () => {
        if (data?.content.length === 1 && page > 0) setPage(page - 1)
      },
    })

  if (isPending) return <p className="text-gray-500">불러오는 중…</p>
  if (error) return <Notice kind="error">{error.message}</Notice>
  if (data.totalElements === 0) {
    return (
      <p className="text-gray-600">
        관심상품이 없습니다.{' '}
        <Link to="/products" className="text-blue-600 hover:underline">
          상품 화면
        </Link>
        에서 알림 받기를 눌러 등록하세요.
      </p>
    )
  }

  return (
    <div className="space-y-4">
      <h2 className="font-semibold">내 관심상품 {data.totalElements}개</h2>
      {remove.error && <Notice kind="error">{remove.error.message}</Notice>}
      <table className="w-full border-collapse bg-white text-sm">
        <thead className="border-b bg-gray-100 text-left">
          <tr>
            <th className="hidden whitespace-nowrap p-2 sm:table-cell">분류</th>
            <th className="p-2">제품명</th>
            <th className="whitespace-nowrap p-2">재고</th>
            <th className="whitespace-nowrap p-2">가격</th>
            <th className="p-2" />
          </tr>
        </thead>
        <tbody>
          {data.content.map((item) => (
            <InterestRow key={item.productStoreId} item={item} deleting={remove.isPending} onDelete={() => onDelete(item.productStoreId)} />
          ))}
        </tbody>
      </table>
      <Pagination page={data} onChange={setPage} />
    </div>
  )
}

function InterestRow({ item, deleting, onDelete }: { item: Interest; deleting: boolean; onDelete: () => void }) {
  const [editing, setEditing] = useState(false)
  const stock = stockLabel(item)
  const formId = `target-price-${item.productStoreId}`
  return (
    <>
      <tr className="border-b last:border-0">
        <td className="hidden whitespace-nowrap p-2 sm:table-cell">{item.category ? productCategoryLabel(item.category) : '-'}</td>
        <td className="break-keep p-2">
          <a href={item.productUrl} target="_blank" rel="noopener" className="hover:text-blue-600 hover:underline">
            {item.productName}
          </a>
        </td>
        <td className={`whitespace-nowrap p-2 font-semibold ${stock.className}`}>{stock.text}</td>
        <td className="p-2">
          <span className="block">{item.currentPrice ? formatWon(item.currentPrice) : '-'}</span>
          <button
            type="button"
            aria-expanded={editing}
            aria-controls={formId}
            onClick={() => setEditing(!editing)}
            className="whitespace-nowrap py-1 text-xs text-blue-600 hover:underline"
          >
            {item.targetPrice ? `목표가 ${formatWon(item.targetPrice)}` : '목표가 설정'}
          </button>
        </td>
        <td className="p-2 text-right">
          <button
            type="button"
            disabled={deleting}
            onClick={onDelete}
            className="whitespace-nowrap rounded border border-red-300 px-3 py-1 text-red-600 hover:bg-red-50 disabled:opacity-50"
          >
            삭제
          </button>
        </td>
      </tr>
      {editing && (
        <tr id={formId} className="border-b bg-gray-50 last:border-0">
          <td colSpan={5} className="p-4">
            <TargetPriceForm item={item} onClose={() => setEditing(false)} />
          </td>
        </tr>
      )}
    </>
  )
}

const withCommas = (digits: string) => (digits ? Number(digits).toLocaleString('ko-KR') : '')

function TargetPriceForm({ item, onClose }: { item: Interest; onClose: () => void }) {
  const save = useSetTargetPrice(item.productStoreId)
  const [digits, setDigits] = useState(item.targetPrice ? String(item.targetPrice) : '')

  return (
    <form
      onSubmit={(e) => {
        e.preventDefault()
        save.mutate(Number(digits), { onSuccess: onClose })
      }}
      className="space-y-2"
    >
      <div className="flex flex-wrap items-center gap-2">
        <label className="flex items-center gap-2">
          목표가
          <input
            inputMode="numeric"
            autoFocus
            required
            placeholder={item.currentPrice ? withCommas(String(item.currentPrice)) : undefined}
            value={withCommas(digits)}
            // 숫자만 남기고 쉼표는 화면에서 붙인다. 서버 한도(1억원)가 9자리다
            onChange={(e) => {
              save.reset()
              setDigits(e.target.value.replace(/\D/g, '').replace(/^0+/, '').slice(0, 9))
            }}
            className="w-32 rounded border px-3 py-1.5 text-right"
          />
          원
        </label>
        <button type="submit" disabled={save.isPending} className="rounded bg-blue-600 px-3 py-1.5 text-white hover:bg-blue-700 disabled:opacity-50">
          저장
        </button>
        {item.targetPrice && (
          <button
            type="button"
            disabled={save.isPending}
            onClick={() => save.mutate(null, { onSuccess: onClose })}
            className="rounded border px-3 py-1.5 hover:bg-gray-100 disabled:opacity-50"
          >
            목표가 끄기
          </button>
        )}
        <button type="button" onClick={onClose} className="rounded border px-3 py-1.5 hover:bg-gray-100">
          취소
        </button>
      </div>
      <p className="text-xs text-gray-500">재고가 있고 이 가격 이하가 되면 위에서 고른 채널로 한 번 알려 드립니다.</p>
      {save.error && <Notice kind="error">{save.error.message}</Notice>}
    </form>
  )
}
