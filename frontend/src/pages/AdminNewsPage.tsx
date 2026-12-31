import { useEffect, useRef, useState } from 'react'
import { Navigate, useNavigate } from 'react-router'
import { NEWS_CATEGORIES, NEWS_CATEGORY_NAMES, useAddNews, useAdminNews, useDeleteNews, type News, type NewsCategory, type NewsInput } from '../api/news'
import { PostTime } from '../components/board'
import { buttonClass, Field, inputClass, labelClass, Notice, outlineButtonClass } from '../components/form'
import { LoadError } from '../components/Guide'
import { NewsLink } from '../components/news'
import { usePageParam } from '../components/pageParam'
import Pagination from '../components/Pagination'
import { PlainDeleteButton } from '../components/WriteConfirm'

const EMPTY: NewsInput = { url: '', title: '', source: '', category: 'NEWS', summary: '', featured: false }

/** 관리자: 뉴스 올리기와 지우기 (/admin/news, #271). 고치기는 없다. 틀리면 지우고 다시 올린다 (ADR 0028) */
export default function AdminNewsPage() {
  const navigate = useNavigate()
  return (
    <section className="space-y-7">
      <div className="space-y-1.5">
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">뉴스 관리</h1>
        <p className="break-keep text-dim">기사 본문은 옮기지 않고, 링크와 직접 쓴 소개만 올립니다.</p>
      </div>
      <div className="grid items-start gap-x-12 gap-y-10 lg:grid-cols-[minmax(0,6fr)_minmax(0,7fr)]">
        {/* 새 뉴스는 첫 쪽 맨 위에 나온다 */}
        <AddForm onAdded={() => navigate('/admin/news', { replace: true })} />
        <PostedNews />
      </div>
    </section>
  )
}

function AddForm({ onAdded }: { onAdded: () => void }) {
  const add = useAddNews()
  const [input, setInput] = useState(EMPTY)
  const form = useRef<HTMLFormElement>(null)
  const { status, submittedAt } = add

  // 보내는 동안 칸을 모두 잠가 키보드 위치가 사라진다. 올렸으면 첫 칸으로, 실패했으면 버튼으로 돌려놓는다
  useEffect(() => {
    const { activeElement, body } = document
    if (activeElement !== body && !form.current!.contains(activeElement)) return
    if (status === 'success') form.current!.querySelector('input')!.focus({ preventScroll: true })
    if (status === 'error') form.current!.querySelector('button')!.focus({ preventScroll: true })
  }, [status, submittedAt])

  return (
    <form
      ref={form}
      aria-label="뉴스 올리기"
      onSubmit={(e) => {
        e.preventDefault()
        add.mutate(input, {
          onSuccess: () => {
            setInput(EMPTY)
            onAdded()
          },
        })
      }}
      className="rounded-xl bg-panel p-6 sm:p-7"
    >
      <fieldset disabled={add.isPending} className="min-w-0 space-y-3.5 [&_input]:bg-page [&_select]:bg-page [&_textarea]:bg-page">
        <Field
          label="기사 주소"
          type="url"
          required
          maxLength={500}
          placeholder="https://"
          pattern="[hH][tT][tT][pP][sS]?://.+"
          title="http://나 https://로 시작하는 주소"
          value={input.url}
          onChange={(e) => setInput({ ...input, url: e.target.value })}
        />
        <Field label="제목" required maxLength={100} value={input.title} onChange={(e) => setInput({ ...input, title: e.target.value })} />
        <div className="grid gap-3.5 sm:grid-cols-2">
          <label className="block space-y-1">
            <span className={labelClass}>분류</span>
            <select value={input.category} onChange={(e) => setInput({ ...input, category: e.target.value as NewsCategory })} className={`${inputClass} w-full`}>
              {NEWS_CATEGORIES.map((category) => (
                <option key={category} value={category}>
                  {NEWS_CATEGORY_NAMES[category]}
                </option>
              ))}
            </select>
          </label>
          <Field label="매체 이름" required maxLength={50} value={input.source} onChange={(e) => setInput({ ...input, source: e.target.value })} />
        </div>
        <label className="block space-y-1">
          <span className={labelClass}>한 줄 소개</span>
          <textarea required maxLength={200} rows={3} value={input.summary} onChange={(e) => setInput({ ...input, summary: e.target.value })} className={`${inputClass} block w-full`} />
        </label>
        <label className="flex min-h-11 cursor-pointer items-center gap-2.5 text-[15px]">
          <input type="checkbox" checked={input.featured} onChange={(e) => setInput({ ...input, featured: e.target.checked })} className="size-5 shrink-0" />
          뉴스 맨 위에 크게 보이기
        </label>
        {add.error && <Notice kind="error">{add.error.message}</Notice>}
        {add.isSuccess && <Notice kind="success">올렸습니다.</Notice>}
        <button type="submit" className={`${buttonClass} w-full`}>
          올리기
        </button>
      </fieldset>
    </form>
  )
}

function PostedNews() {
  const page = usePageParam()
  const navigate = useNavigate()
  const { data, error, isPlaceholderData } = useAdminNews(page)
  const { mutateAsync: remove } = useDeleteNews()
  const [notice, setNotice] = useState<string>()
  const heading = useRef<HTMLHeadingElement>(null)

  /** 지운 줄은 곧 사라지므로 키보드 위치를 목록 제목으로 옮긴다 */
  const done = (message: string) => {
    setNotice(message)
    heading.current!.focus({ preventScroll: true })
  }

  return (
    <section className="min-w-0 space-y-3">
      <h2 ref={heading} tabIndex={-1} className="text-lg font-semibold">
        올린 뉴스{data && ` ${data.totalElements}개`}
      </h2>
      {notice && <Notice kind="success">{notice}</Notice>}
      {error && <LoadError error={error} small />}
      {!data && !error && <p className="min-h-screen text-dim">불러오는 중…</p>}
      {/* 지워서 쪽이 줄었으면 남은 마지막 쪽으로 */}
      {data && !isPlaceholderData && data.content.length === 0 && data.number > 0 && (
        <Navigate to={{ search: data.totalPages > 1 ? `?page=${data.totalPages - 1}` : '' }} replace />
      )}
      {data?.totalElements === 0 && <p className="text-dim">아직 올린 뉴스가 없습니다.</p>}
      {data && data.content.length > 0 && (
        <ul aria-label="올린 뉴스" className="divide-y border-y">
          {data.content.map((news) => (
            <PostedRow key={news.newsId} news={news} remove={() => remove(news.newsId)} onDone={done} />
          ))}
        </ul>
      )}
      {data && (
        <Pagination
          page={data}
          onChange={(next) => {
            navigate(`/admin/news${next ? `?page=${next}` : ''}`)
            window.scrollTo(0, 0)
          }}
        />
      )}
    </section>
  )
}

function PostedRow({ news, remove, onDone }: { news: News; remove: () => Promise<unknown>; onDone: (message: string) => void }) {
  return (
    <li className="flex items-center gap-4 py-3.5">
      <div className="min-w-0 flex-1 space-y-0.5 break-keep wrap-anywhere">
        <NewsLink news={news} className="font-semibold underline-offset-4 hover:underline">
          {news.title}
        </NewsLink>
        <p className="flex flex-wrap gap-x-3 text-sm text-dim">
          <span>{NEWS_CATEGORY_NAMES[news.category]}</span>
          <span>{news.source}</span>
          <PostTime value={news.createdAt} />
          {news.featured && <span className="font-semibold text-ink">크게 보이는 중</span>}
        </p>
      </div>
      <PlainDeleteButton
        what="뉴스"
        label={
          <>
            <span className="sr-only">{news.title}</span> 지우기
          </>
        }
        className={outlineButtonClass}
        remove={remove}
        onRemoved={() => onDone('지웠습니다.')}
        onGone={() => onDone('이미 지운 뉴스입니다.')}
      />
    </li>
  )
}
