import { useEffect, useId, useRef, useState, type RefObject } from 'react'
import { Navigate, useNavigate } from 'react-router'
import { ApiError } from '../api/client'
import {
  NEWS_CATEGORIES,
  NEWS_CATEGORY_NAMES,
  useAddNews,
  useAdminNews,
  useDeleteNews,
  useEditNews,
  useFeatureNews,
  type News,
  type NewsCategory,
  type NewsInput,
} from '../api/news'
import { useProductModels } from '../api/products'
import { buttonClass, Field, hintClass, inputClass, labelClass, Notice, outlineButtonClass, smallOutlineButtonClass } from '../components/form'
import { LoadError } from '../components/Guide'
import { NewsDate, NewsLink } from '../components/news'
import { usePageParam } from '../components/pageParam'
import Pagination from '../components/Pagination'
import { PlainDeleteButton } from '../components/WriteConfirm'

/** 화면에서 쓰는 값. 볼 수 있는 것은 한 칸에 줄로 쓰고, 보낼 때 나눈다 */
type Draft = Omit<NewsInput, 'points'> & { points: string }

const EMPTY: Draft = { url: '', title: '', source: '', category: 'NEWS', summary: '', model: '', publishedOn: '', points: '', featured: false }

const toLines = (points: string) => points.split('\n').map((line) => line.trim()).filter(Boolean)
const toInput = (draft: Draft): NewsInput => ({ ...draft, points: toLines(draft.points) })

/** 관리자: 뉴스 올리기, 고치기, 지우기 (/admin/news, #271, #359) */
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

/** 보내는 동안 칸을 모두 잠가 키보드 위치가 사라진다. 실패하면 보내는 버튼으로, 성공하면 onSuccess가 정한 곳으로 돌려놓는다 */
function useFormFocus(form: RefObject<HTMLFormElement | null>, { status, submittedAt }: { status: string; submittedAt: number }, onSuccess?: () => void) {
  const success = useRef(onSuccess)
  useEffect(() => {
    const { activeElement, body } = document
    if (activeElement !== body && !form.current!.contains(activeElement)) return
    if (status === 'success') success.current?.()
    if (status === 'error') form.current!.querySelector<HTMLElement>('button[type=submit]')!.focus({ preventScroll: true })
  }, [form, status, submittedAt])
}

const formClass = 'rounded-xl bg-panel p-6 sm:p-7'
const fieldsetClass = 'min-w-0 space-y-3.5 [&_input]:bg-page [&_select]:bg-page [&_textarea]:bg-page'
const focusFirst = (form: HTMLFormElement) => form.querySelector('input')!.focus({ preventScroll: true })

function AddForm({ onAdded }: { onAdded: () => void }) {
  const add = useAddNews()
  const [draft, setDraft] = useState(EMPTY)
  const form = useRef<HTMLFormElement>(null)
  useFormFocus(form, add, () => focusFirst(form.current!))

  return (
    <form
      ref={form}
      aria-label="뉴스 올리기"
      onSubmit={(e) => {
        e.preventDefault()
        add.mutate(toInput(draft), {
          onSuccess: () => {
            setDraft(EMPTY)
            onAdded()
          },
        })
      }}
      className={formClass}
    >
      <fieldset disabled={add.isPending} className={fieldsetClass}>
        <NewsFields draft={draft} onChange={setDraft} />
        <label className="flex min-h-11 cursor-pointer items-center gap-2.5 text-[15px]">
          <input type="checkbox" checked={draft.featured} onChange={(e) => setDraft({ ...draft, featured: e.target.checked })} className="size-5 shrink-0" />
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

/** 줄 아래에 펼치는 고치기 칸. 크게 보이기는 줄의 버튼으로 바꾸므로 지금 값을 그대로 보낸다 (#359) */
function EditForm({ news, onSaved, onCancel, onGone }: { news: News; onSaved: () => void; onCancel: () => void; onGone: () => void }) {
  const edit = useEditNews(news.newsId)
  // 추적 모델에서 빠진 모델은 다시 저장할 수 없어 없음으로 시작한다
  const [draft, setDraft] = useState<Draft>({ ...news, model: (news.modelName && news.model) || '', points: news.points.join('\n') })
  const form = useRef<HTMLFormElement>(null)
  useFormFocus(form, edit)
  useEffect(() => focusFirst(form.current!), [])

  return (
    <form
      ref={form}
      aria-label="뉴스 고치기"
      onSubmit={(e) => {
        e.preventDefault()
        const { url, title, source, category, summary, model, publishedOn, points } = draft
        edit.mutate(toInput({ url, title, source, category, summary, model, publishedOn, points, featured: news.featured }), {
          onSuccess: onSaved,
          onError: (error) => error instanceof ApiError && error.status === 404 && onGone(),
        })
      }}
      className={formClass}
    >
      <fieldset disabled={edit.isPending} className={fieldsetClass}>
        <NewsFields draft={draft} onChange={setDraft} />
        {edit.error && <Notice kind="error">{edit.error.message}</Notice>}
        <div className="flex gap-2">
          <button type="submit" className={buttonClass}>
            저장
          </button>
          <button type="button" className={outlineButtonClass} onClick={onCancel}>
            취소
          </button>
        </div>
      </fieldset>
    </form>
  )
}

/** 이 컴퓨터의 오늘. 예: 2026-12-31 */
const today = () => new Date().toLocaleDateString('sv')

/** 서버의 규칙과 같다. 어느 줄이 문제인지 보내기 전에 알린다 */
function pointsProblem(points: string) {
  const lines = toLines(points)
  if (lines.length > 3) return '세 줄까지 쓸 수 있습니다.'
  const long = lines.findIndex((line) => line.length > 60)
  return long < 0 ? '' : `${long + 1}번째 줄이 60자를 넘습니다.`
}

function NewsFields({ draft, onChange }: { draft: Draft; onChange: (draft: Draft) => void }) {
  const { data: models } = useProductModels()
  const hintId = useId()
  return (
    <>
      <Field
        label="기사 주소"
        type="url"
        required
        maxLength={500}
        placeholder="https://"
        pattern="[hH][tT][tT][pP][sS]?://.+"
        title="http://나 https://로 시작하는 주소"
        value={draft.url}
        onChange={(e) => onChange({ ...draft, url: e.target.value })}
      />
      <Field label="제목" required maxLength={100} value={draft.title} onChange={(e) => onChange({ ...draft, title: e.target.value })} />
      <div className="grid gap-3.5 sm:grid-cols-2">
        <label className="block space-y-1">
          <span className={labelClass}>분류</span>
          <select value={draft.category} onChange={(e) => onChange({ ...draft, category: e.target.value as NewsCategory })} className={`${inputClass} w-full`}>
            {NEWS_CATEGORIES.map((category) => (
              <option key={category} value={category}>
                {NEWS_CATEGORY_NAMES[category]}
              </option>
            ))}
          </select>
        </label>
        <Field label="매체 이름" required maxLength={50} value={draft.source} onChange={(e) => onChange({ ...draft, source: e.target.value })} />
        <Field label="기사가 나온 날짜" type="date" required max={today()} value={draft.publishedOn} onChange={(e) => onChange({ ...draft, publishedOn: e.target.value })} />
        <label className="block space-y-1">
          <span className={labelClass}>관련 모델</span>
          <select value={draft.model} onChange={(e) => onChange({ ...draft, model: e.target.value })} className={`${inputClass} w-full`}>
            <option value="">없음</option>
            {models?.map((model) => (
              <option key={model.slug} value={model.slug}>
                {model.displayName}
              </option>
            ))}
          </select>
        </label>
      </div>
      <label className="block space-y-1">
        <span className={labelClass}>한 줄 소개</span>
        <textarea required maxLength={200} rows={3} value={draft.summary} onChange={(e) => onChange({ ...draft, summary: e.target.value })} className={`${inputClass} block w-full`} />
      </label>
      <div className="space-y-1">
        <label className="block space-y-1">
          <span className={labelClass}>이 기사에서 볼 수 있는 것</span>
          <textarea
            rows={3}
            aria-describedby={hintId}
            value={draft.points}
            onChange={(e) => {
              e.target.setCustomValidity(pointsProblem(e.target.value))
              onChange({ ...draft, points: e.target.value })
            }}
            className={`${inputClass} block w-full`}
          />
        </label>
        <p id={hintId} className={`break-keep ${hintClass}`}>
          한 줄에 하나씩, 직접 쓴 말로 세 줄까지. 크게 보일 때 나옵니다.
        </p>
      </div>
    </>
  )
}

function PostedNews() {
  const page = usePageParam()
  const navigate = useNavigate()
  const { data, error, isPlaceholderData } = useAdminNews(page)
  const { mutateAsync: remove } = useDeleteNews()
  const [notice, setNotice] = useState<string>()
  /** 고치는 중인 뉴스. 한 번에 하나만 펼친다 */
  const [editing, setEditing] = useState<number>()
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
            <PostedRow
              key={news.newsId}
              news={news}
              editing={editing === news.newsId}
              setEditing={(open) => {
                setNotice(undefined)
                setEditing(open ? news.newsId : undefined)
              }}
              remove={() => remove(news.newsId)}
              onSaved={setNotice}
              onDone={done}
            />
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

type RowProps = {
  news: News
  editing: boolean
  setEditing: (open: boolean) => void
  remove: () => Promise<unknown>
  /** 줄이 그대로 남는 변화 */
  onSaved: (message: string) => void
  /** 줄이 사라지는 변화 */
  onDone: (message: string) => void
}

const GONE = '이미 지운 뉴스입니다.'

function PostedRow({ news, editing, setEditing, remove, onSaved, onDone }: RowProps) {
  const feature = useFeatureNews(news.newsId)
  const editButton = useRef<HTMLButtonElement>(null)
  const close = () => {
    setEditing(false)
    editButton.current!.focus({ preventScroll: true })
  }
  const toggle = () => {
    if (feature.isPending) return
    feature.mutate(!news.featured, {
      onSuccess: () => onSaved(news.featured ? '크게 보이기를 껐습니다.' : '뉴스 맨 위에 크게 보입니다.'),
      onError: (error) => error instanceof ApiError && error.status === 404 && onDone(GONE),
    })
  }

  return (
    <li className="space-y-2 py-3.5">
      <div className="space-y-0.5 break-keep wrap-anywhere">
        <NewsLink news={news} className="font-semibold underline-offset-4 hover:underline">
          {news.title}
        </NewsLink>
        <p className="flex flex-wrap gap-x-3 text-sm text-dim">
          <span>{NEWS_CATEGORY_NAMES[news.category]}</span>
          <span>{news.source}</span>
          <NewsDate value={news.publishedOn} />
          {news.modelName && <span>{news.modelName}</span>}
          {news.featured && <span className="font-semibold text-accent">크게 보이는 중</span>}
        </p>
      </div>
      <div className="flex flex-wrap gap-2">
        {/* 잠그면(disabled) 초점이 사라지므로, 보내는 동안에는 눌러도 아무 일이 없게만 한다 */}
        <button type="button" aria-disabled={feature.isPending} className={`${smallOutlineButtonClass} aria-disabled:opacity-50`} onClick={toggle}>
          <span className="sr-only">{news.title}</span> {news.featured ? '크게 보이기 끄기' : '크게 보이기'}
        </button>
        <button ref={editButton} type="button" aria-expanded={editing} className={smallOutlineButtonClass} onClick={() => setEditing(!editing)}>
          <span className="sr-only">{news.title}</span> 고치기
        </button>
        <PlainDeleteButton
          what="뉴스"
          label={
            <>
              <span className="sr-only">{news.title}</span> 지우기
            </>
          }
          className={smallOutlineButtonClass}
          remove={remove}
          onRemoved={() => onDone('지웠습니다.')}
          onGone={() => onDone(GONE)}
        />
      </div>
      {feature.error && <Notice kind="error">{feature.error.message}</Notice>}
      {editing && (
        <EditForm
          news={news}
          onSaved={() => {
            close()
            onSaved('고쳤습니다.')
          }}
          onCancel={close}
          onGone={() => onDone(GONE)}
        />
      )}
    </li>
  )
}
