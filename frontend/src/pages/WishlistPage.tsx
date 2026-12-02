import { useState } from 'react'
import { Link } from 'react-router'
import {
  useDeleteInterest,
  useInterests,
  useNotificationSettings,
  useSaveNotificationSettings,
  type NotificationSettings,
} from '../api/interests'
import { buttonClass, Notice } from '../components/form'

export default function WishlistPage() {
  return (
    <section className="space-y-10">
      <h1 className="text-2xl font-bold">관심상품</h1>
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

/** 재고가 바뀌면 어느 채널로 알릴지 */
function SettingsForm() {
  const { data: saved, error } = useNotificationSettings()
  const save = useSaveNotificationSettings()
  // 고치기 전에는 서버 값을 그대로 보여 준다
  const [edited, setEdited] = useState<NotificationSettings | null>(null)
  const draft = edited ?? saved

  return (
    <div className="space-y-3 rounded border bg-white p-4">
      <h2 className="font-semibold">재고 알림 받을 채널</h2>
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
            {channels.map(({ key, label }) => (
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
            <th className="p-2">분류</th>
            <th className="p-2">제품명</th>
            <th className="p-2">재고</th>
            <th className="p-2" />
          </tr>
        </thead>
        <tbody>
          {data.content.map((item) => (
            <tr key={item.productStoreId} className="border-b last:border-0">
              <td className="p-2">{item.category ?? '-'}</td>
              <td className="p-2">
                <a href={item.productUrl} target="_blank" rel="noopener" className="hover:text-blue-600 hover:underline">
                  {item.productName}
                </a>
              </td>
              <td className={`p-2 font-semibold ${item.availability > 0 ? 'text-green-600' : 'text-red-600'}`}>
                {item.availability > 0 ? '재고 있음' : '품절'}
              </td>
              <td className="p-2 text-right">
                <button
                  type="button"
                  disabled={remove.isPending}
                  onClick={() => onDelete(item.productStoreId)}
                  className="rounded border border-red-300 px-3 py-1 text-red-600 hover:bg-red-50 disabled:opacity-50"
                >
                  삭제
                </button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {data.totalPages > 1 && (
        <nav aria-label="페이지" className="flex justify-center gap-1">
          <PageButton disabled={data.first} onClick={() => setPage(page - 1)}>
            이전
          </PageButton>
          {Array.from({ length: data.totalPages }, (_, i) => (
            <PageButton key={i} current={i === data.number} onClick={() => setPage(i)}>
              {i + 1}
            </PageButton>
          ))}
          <PageButton disabled={data.last} onClick={() => setPage(page + 1)}>
            다음
          </PageButton>
        </nav>
      )}
    </div>
  )
}

function PageButton({ current, ...props }: { current?: boolean } & React.ButtonHTMLAttributes<HTMLButtonElement>) {
  return (
    <button
      type="button"
      aria-current={current ? 'page' : undefined}
      className={`rounded border px-3 py-1 disabled:opacity-40 ${current ? 'border-blue-600 bg-blue-600 text-white' : 'bg-white'}`}
      {...props}
    />
  )
}
