import { useQueryClient } from '@tanstack/react-query'
import { useEffect, useId, useState } from 'react'
import { Link, Navigate, useLocation, useNavigate, useParams, useSearchParams } from 'react-router'
import { isLoggedIn, useMe } from '../api/auth'
import { CATEGORIES, CATEGORY_NAMES, useBoard, useCreateBoard, usePasswordCheck, useUpdateBoard, type Board, type BoardImage, type BoardInput } from '../api/boards'
import { writeErrorMessage } from '../api/client'
import { useProfile } from '../api/members'
import { useProductModels } from '../api/products'
import { buttonClass, chipClass, Field, hintClass, inputClass, labelClass, linkClass, Notice, outlineButtonClass, selectedChipClass } from '../components/form'
import Guide, { LoadError } from '../components/Guide'
import { GuestFields, type GuestInfo } from '../components/guest'
import { useNotify } from '../components/notify'
import PhotoField from '../components/PhotoField'
import { usePhotos } from '../components/usePhotos'
import { PasswordForm } from '../components/WriteConfirm'
import { ASK, type PasswordKind } from '../components/writePassword'
import { dropPassword, heldPassword } from '../heldPassword'
import NotFoundPage from './NotFoundPage'

/**
 * 글쓰기 (/boards/new, 말머리와 모델을 골라 두려면 ?category=RESTOCK&model=rtx5070). 로그인하지 않았으면 닉네임·비밀번호로 쓴다 (#230).
 * 회원인지는 화면을 열 때(WaitForMe가 me를 받은 뒤) 한 번 정한다. 쓰는 동안 로그인이 풀려도 비회원 칸으로 바꾸지 않는다:
 * 저장이 401이면 로그인 안내(#226)를 보고 새 탭에서 로그인한 뒤 회원으로 저장한다.
 */
export function BoardWritePage() {
  const { data: me } = useMe()
  const [asGuest] = useState(() => !isLoggedIn(me))
  const create = useCreateBoard()
  const { data: profile } = useProfile({ enabled: !asGuest })
  const navigate = useNavigate()
  const [params] = useSearchParams()
  return (
    <BoardForm
      heading="글쓰기"
      submit="올리기"
      nickname={asGuest ? undefined : (profile?.nickname ?? '')}
      guest={asGuest ? 'write' : undefined}
      initial={{ category: CATEGORIES.find((c) => c === params.get('category')) ?? 'FREE', model: params.get('model'), boardTitle: '', content: '' }}
      images={asGuest ? undefined : []}
      pending={create.isPending}
      error={create.error && writeErrorMessage(create.error)}
      cancelTo="/boards"
      onSubmit={(input) =>
        create.mutate(input, { onSuccess: ({ boardId }) => navigate(`/boards/${boardId}`, { replace: true }) })
      }
    />
  )
}

/** 글 수정 (/boards/:boardId/edit). 회원 글은 작성자만, 비회원 글은 누구나 글 비밀번호로. 비밀번호를 물어야 하는데 없이 들어왔으면(새로고침) 먼저 묻는다 (#261) */
export function BoardEditPage() {
  const { boardId } = useParams()
  if (!boardId || !/^\d+$/.test(boardId)) return <NotFoundPage />
  return <BoardEdit key={boardId} boardId={Number(boardId)} />
}

function BoardEdit({ boardId }: { boardId: number }) {
  const { data: me } = useMe()
  const { pathname, state } = useLocation()
  const { data: board, isPending, error } = useBoard(boardId, { keepFresh: true })
  const { data: profile, isPending: profilePending } = useProfile({ enabled: !!board?.mine })

  if (isPending) return <p className="text-dim">불러오는 중…</p>
  if (error) return <LoadError error={error} />
  if (!board.guest) {
    // 회원 글은 로그인해야 고친다. 로그인 뒤 이 화면으로 돌아온다
    if (!isLoggedIn(me)) return <Navigate to="/login" state={{ from: pathname }} replace />
    if (!board.mine) {
      return (
        <Guide
          role="alert"
          expression="block"
          title="이 글은 쓴 사람만 고칠 수 있어요"
          action={
            <Link to={`/boards/${boardId}`} state={state} className={buttonClass}>
              글로 돌아가기
            </Link>
          }
        />
      )
    }
    if (profilePending) return <p className="text-dim">불러오는 중…</p>
  }
  return <BoardEditing board={board} confirmWrites={!!profile?.confirmWrites} />
}

function BoardEditing({ board, confirmWrites }: { board: Board; confirmWrites: boolean }) {
  const { boardId } = board
  const { state } = useLocation()
  // 화면을 열 때 한 번 정한다. 고치는 동안 다른 탭에서 설정을 켜도 쓰던 글을 비밀번호 칸으로 바꾸지 않는다 (서버가 거절하며 안내한다)
  const [ask] = useState<PasswordKind | null>(() => (board.guest ? 'guest' : confirmWrites ? 'account' : null))
  const update = useUpdateBoard(boardId)
  const check = usePasswordCheck('boards', boardId)
  const client = useQueryClient()
  const navigate = useNavigate()
  const notify = useNotify()
  // 내가 쓴 글에서 왔으면 저장하든 취소하든 그 목록으로, 아니면 글로 돌아간다 (#263)
  const returnTo = (state as { returnTo?: string } | null)?.returnTo
  const [backTo, backState] = returnTo ? [returnTo, undefined] : [`/boards/${boardId}`, state]
  // 이 화면을 떠나면 함께 사라진다
  const [password, setPassword] = useState(() => heldPassword(boardId))
  useEffect(dropPassword, [])

  if (ask && password === null) {
    return (
      <section className="mx-auto max-w-100 space-y-2">
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">글 수정</h1>
        <p className="break-keep text-dim">{ASK[ask]}를 넣으면 고칠 수 있습니다.</p>
        <PasswordForm
          check={check}
          ask={ask}
          submitLabel="수정하기"
          onChecked={setPassword}
          onCancel={() => navigate(backTo, { replace: true, state: backState })}
          onGone={() => {
            client.invalidateQueries({ queryKey: ['boards'] })
            notify('이미 지워진 글입니다.')
          }}
        />
      </section>
    )
  }

  return (
    <BoardForm
      heading="글 수정"
      submit="저장"
      guest={board.guest ? 'edit' : undefined}
      initial={{ category: board.category, model: board.model, boardTitle: board.boardTitle, content: board.content }}
      // 사진 목록을 받지 못했으면 칸을 두지 않고 보내지도 않는다. 모르고 떼는 일이 없다
      images={board.guest ? undefined : (board.images ?? undefined)}
      pending={update.isPending}
      error={update.error && writeErrorMessage(update.error)}
      cancelTo={backTo}
      cancelState={backState}
      onSubmit={(input) =>
        update.mutate({ ...input, ...(password !== null && { [ask === 'guest' ? 'guestPassword' : 'accountPassword']: password }) }, {
          onSuccess: () => {
            if (returnTo) notify('글을 저장했습니다.')
            navigate(backTo, { replace: true, state: backState })
          },
        })
      }
    />
  )
}

function BoardForm({
  heading,
  submit,
  nickname,
  guest,
  initial,
  images,
  pending,
  error,
  cancelTo,
  cancelState,
  onSubmit,
}: {
  heading: string
  /** 저장 버튼의 글자 */
  submit: string
  /** 새 글에 표시될 내 닉네임. 받는 중이면 빈 글자 */
  nickname?: string
  /** 비회원 글: write는 닉네임·비밀번호를 정한다. edit는 비밀번호를 이미 확인했다 */
  guest?: 'write' | 'edit'
  initial: BoardInput
  /** 지금 붙은 사진. 없으면(비회원 글) 사진 칸이 없고 imageIds를 보내지 않는다 (#277) */
  images?: BoardImage[]
  pending: boolean
  error: string | null
  cancelTo: string
  /** 글 화면이 기억하던 목록 주소를 돌려준다 */
  cancelState?: unknown
  onSubmit: (input: BoardInput) => void
}) {
  const [input, setInput] = useState(initial)
  const [guestInfo, setGuestInfo] = useState<GuestInfo>({ guestNickname: '', guestPassword: '' })
  const photos = usePhotos(images ?? [])
  const blockedId = useId()
  const { data: models } = useProductModels()
  // 목록을 받기 전이거나 못 받았으면 저장된 모델을 그대로 둔다. 모르고 연결을 푸는 일이 없다.
  // 받은 목록에 없는 모델(추적을 그만둔 모델, 잘못된 주소)은 고르지 않은 것으로 본다. 그대로 보내면 서버가 거절한다
  const options: { slug: string; displayName: string }[] = models ?? (input.model ? [{ slug: input.model, displayName: input.model }] : [])
  const model = options.find((m) => m.slug === input.model)?.slug ?? null
  return (
    <section className="mx-auto max-w-190 space-y-6">
      <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">{heading}</h1>
      {nickname !== undefined && (
        // 닉네임을 받는 동안에도 자리를 둬서 쓰던 칸이 밀리지 않는다. 휴대폰에서는 두 줄까지
        <p className="min-h-12 text-[15px] text-dim sm:min-h-6">
          {nickname && (
            <>
              <strong className="text-ink">{nickname}</strong> 닉네임으로 올라갑니다.{' '}
              {/* 쓰던 글이 사라지지 않게 새 탭으로 연다. 돌아오면 바꾼 닉네임이 보인다 */}
              <Link to="/profile" target="_blank" className={linkClass}>
                닉네임 바꾸기
              </Link>
            </>
          )}
        </p>
      )}
      <form
        onSubmit={(e) => {
          e.preventDefault()
          if (photos.blocked) return
          const fields = {
            category: input.category,
            model,
            boardTitle: input.boardTitle.trim(),
            content: input.content,
            ...(images && { imageIds: photos.photos.map((photo) => photo.imageId!) }),
          }
          if (guest === 'write') onSubmit({ ...fields, ...guestInfo, guestNickname: guestInfo.guestNickname.trim() })
          else onSubmit(fields)
        }}
        className="space-y-5"
      >
        {guest === 'write' && <GuestFields what="글" value={guestInfo} onChange={setGuestInfo} />}
        <fieldset className="min-w-0">
          <legend className={`mb-2 ${labelClass}`}>말머리</legend>
          {/* 휴대폰에서는 글꼴을 받기 전에도 한 줄에 들어가게 조금 좁힌다 */}
          <div className="flex flex-wrap gap-2 max-sm:gap-1.5 max-sm:*:px-2.5">
            {CATEGORIES.map((category) => (
              <label
                key={category}
                className={`relative has-focus-visible:outline-2 has-focus-visible:outline-offset-2 has-focus-visible:outline-accent ${category === input.category ? selectedChipClass : chipClass}`}
              >
                <input
                  type="radio"
                  name="category"
                  // 칩 전체를 덮는다. 1px로 숨기면 화면 읽기 프로그램의 터치로 짚기 어렵다
                  className="absolute inset-0 cursor-pointer opacity-0"
                  checked={category === input.category}
                  onChange={() => setInput({ ...input, category })}
                />
                {CATEGORY_NAMES[category]}
              </label>
            ))}
          </div>
        </fieldset>
        <label className="block space-y-1">
          <span className={`block ${labelClass}`}>모델 (선택)</span>
          <select
            value={model ?? ''}
            onChange={(e) => setInput({ ...input, model: e.target.value || null })}
            className={`${inputClass} w-full max-w-70`}
          >
            <option value="">고르지 않음</option>
            {options.map((m) => (
              <option key={m.slug} value={m.slug}>
                {m.displayName}
              </option>
            ))}
          </select>
        </label>
        <Field
          label="제목"
          required
          maxLength={100}
          value={input.boardTitle}
          onChange={(e) => setInput({ ...input, boardTitle: e.target.value })}
        />
        <label className="block space-y-1">
          <span className={labelClass}>내용</span>
          <textarea
            required
            maxLength={10000}
            rows={12}
            value={input.content}
            onChange={(e) => setInput({ ...input, content: e.target.value })}
            className={`${inputClass} w-full`}
          />
        </label>
        {guest === 'edit' && (
          <p className={hintClass}>비회원 글에는 링크와 사진을 넣을 수 없습니다.</p>
        )}
        {images && <PhotoField value={photos} />}
        {error && <Notice kind="error">{error}</Notice>}
        <div className="flex items-center justify-end gap-2.5">
          {photos.blocked && (
            <p id={blockedId} className="min-w-0 flex-1 text-sm break-keep text-dim">
              {photos.blocked}
            </p>
          )}
          <Link to={cancelTo} state={cancelState} className={outlineButtonClass}>
            취소
          </Link>
          <button type="submit" disabled={pending || !!photos.blocked} aria-describedby={photos.blocked && blockedId} className={buttonClass}>
            {submit}
          </button>
        </div>
      </form>
    </section>
  )
}
