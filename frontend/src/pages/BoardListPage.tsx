import { useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { formatDateTime, useBoards } from '../api/boards'
import { buttonClass, Notice } from '../components/form'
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
        <h1 className="text-2xl font-bold">커뮤니티</h1>
        {/* 로그인하지 않았으면 비회원으로 쓴다 (#230) */}
        <Link to="/boards/new" className={buttonClass}>
          글쓰기
        </Link>
      </div>

      {/* key: 주소의 검색어가 바뀌면(뒤로 가기 등) 입력칸도 맞춘다 */}
      <SearchForm key={keyword} initial={keyword} onSearch={(k) => go({ keyword: k, page: 0 })} />

      {isPending && <p className="text-gray-500">불러오는 중…</p>}
      {error && <Notice kind="error">{error.message}</Notice>}
      {data &&
        (data.totalElements === 0 ? (
          <p className="text-gray-600">{keyword ? `'${keyword}' 검색 결과가 없습니다.` : '아직 게시글이 없습니다.'}</p>
        ) : (
          <>
            <table className="w-full border-collapse bg-white text-sm">
              <thead className="border-b bg-gray-100 text-left">
                <tr>
                  <th className="p-2">제목</th>
                  <th className="p-2">작성자</th>
                  <th className="p-2">작성일</th>
                  <th className="p-2 text-right">조회</th>
                </tr>
              </thead>
              <tbody>
                {data.content.map((board) => (
                  <tr key={board.boardId} className="border-b last:border-0">
                    <td className="p-2">
                      <Link to={`/boards/${board.boardId}`} className="hover:text-blue-600 hover:underline">
                        {board.boardTitle}
                      </Link>
                      {board.commentCount > 0 && (
                        <span className="ml-1 text-blue-600" aria-label={`댓글 ${board.commentCount}개`}>
                          [{board.commentCount}]
                        </span>
                      )}
                    </td>
                    <td className="p-2">
                      <WriterName nickname={board.nickname} guest={board.guest} />
                    </td>
                    <td className="p-2 text-gray-500">{formatDateTime(board.createdAt)}</td>
                    <td className="p-2 text-right text-gray-500">{board.viewCount}</td>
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
        className="flex-1 rounded border px-3 py-2"
      />
      <button type="submit" className={buttonClass}>
        검색
      </button>
    </form>
  )
}
