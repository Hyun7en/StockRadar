import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { formatDateTime, useBoards } from '../api/boards'
import { buttonClass, inputClass, Notice, outlineButtonClass } from '../components/form'
import { WriterName } from '../components/guest'
import Pagination from '../components/Pagination'

/** 커뮤니티 목록. 검색어와 페이지는 주소(?keyword=&page=)에 둬서 뒤로 가기로 돌아올 수 있다 */
export default function BoardListPage() {
  const [params, setParams] = useSearchParams()
  const keyword = params.get('keyword') ?? ''
  const page = Math.max(Number(params.get('page')) || 0, 0)
  const { data, isPending, error } = useBoards(keyword, page)

  const go = (next: { keyword?: string; page?: number }) => {
    const query = new URLSearchParams()
    const k = next.keyword ?? keyword
    if (k) query.set('keyword', k)
    if (next.page) query.set('page', String(next.page))
    setParams(query)
  }

  return (
    <section className="space-y-6">
      <div className="flex items-center justify-between">
        <h1 className="text-2xl font-semibold tracking-tight">커뮤니티</h1>
        {/* 로그인하지 않았으면 비회원으로 쓴다 (#230) */}
        <Link to="/boards/new" className={buttonClass}>
          글쓰기
        </Link>
      </div>

      {/* key: 주소의 검색어가 바뀌면(뒤로 가기 등) 입력칸도 맞춘다 */}
      <SearchForm key={keyword} initial={keyword} onSearch={(k) => go({ keyword: k, page: 0 })} />

      {isPending && <p className="text-silk-dim">불러오는 중…</p>}
      {error && <Notice kind="error">{error.message}</Notice>}
      {data &&
        (data.totalElements === 0 ? (
          <p className="text-silk-dim">{keyword ? `'${keyword}' 검색 결과가 없습니다.` : '아직 게시글이 없습니다.'}</p>
        ) : (
          <>
            <table className="w-full border-collapse bg-board text-sm">
              <thead className="border-b text-left text-xs text-silk-dim">
                <tr>
                  <th className="p-2 font-normal">제목</th>
                  <th className="p-2 font-normal">작성자</th>
                  <th className="p-2 font-normal">작성일</th>
                  <th className="p-2 text-right font-normal">조회</th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((board) => (
                  <tr key={board.boardId} className="border-b last:border-0">
                    <td className="p-2">
                      <Link to={`/boards/${board.boardId}`} className="underline-offset-4 hover:underline">
                        {board.boardTitle}
                      </Link>
                      {board.commentCount > 0 && (
                        <span className="ml-1 tabular-nums text-gold" aria-label={`댓글 ${board.commentCount}개`}>
                          [{board.commentCount}]
                        </span>
                      )}
                    </td>
                    <td className="p-2">
                      <WriterName nickname={board.nickname} guest={board.guest} />
                    </td>
                    <td className="p-2 tabular-nums text-silk-dim">{formatDateTime(board.createdAt)}</td>
                    <td className="p-2 text-right tabular-nums text-silk-dim">{board.viewCount}</td>
                  </tr>
                ))}
              </tbody>
            </table>
            <Pagination page={data} onChange={(p) => go({ page: p })} />
          </>
        ))}
    </section>
  )
}

function SearchForm({ initial, onSearch }: { initial: string; onSearch: (keyword: string) => void }) {
  const [text, setText] = useState(initial)
  return (
    <form
      role="search"
      onSubmit={(e) => {
        e.preventDefault()
        onSearch(text.trim())
      }}
      className="flex gap-2"
    >
      <input
        type="search"
        aria-label="제목 검색"
        placeholder="제목 검색"
        value={text}
        onChange={(e) => setText(e.target.value)}
        className={`${inputClass} min-w-0 flex-1`}
      />
      {/* 금색 버튼은 화면의 주요 동작(글쓰기) 하나에만 (ADR 0024) */}
      <button type="submit" className={outlineButtonClass}>
        검색
      </button>
    </form>
  )
}
