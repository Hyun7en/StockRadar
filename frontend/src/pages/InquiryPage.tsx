import { useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { INQUIRY_CATEGORIES, type InquiryCategory } from '../api/inquiries'
import { buttonClass, chipClass, linkClass, outlineButtonClass, selectedChipClass } from '../components/form'
import { LogoFace } from '../components/Logo'
import { isDemo } from '../demo'

type Question = { category: InquiryCategory; title: string; answer: ReactNode; demoOnly?: boolean }

const QUESTIONS: Question[] = [
  {
    category: '알림',
    title: '재입고 알림이 안 와요',
    answer: (
      <>
        <Link to="/wishlist" className={`text-ink ${linkClass}`}>
          내 제품
        </Link>
        에서 받을 곳이 켜져 있는지 확인해 주세요. 메일은 스팸함에 있을 수 있습니다.
      </>
    ),
  },
  { category: '알림', title: '디스코드 DM이 안 와요', answer: 'StockRadar 봇과 같은 디스코드 서버에 있어야 받을 수 있습니다.' },
  {
    category: '알림',
    title: '알림이 한 번 오고 꺼졌어요',
    answer: '5분마다 재고가 바뀌는 체험 제품은 재고가 들어오면 한 번만 알리고 자동으로 해제합니다. 다른 제품은 직접 끌 때까지 계속 알려 드립니다.',
    demoOnly: true,
  },
  {
    category: '알림',
    title: '목표가가 저장되지 않아요',
    answer: '재고가 있는 제품은 지금 가격보다 낮은 금액만 저장할 수 있습니다. 품절인 제품은 어떤 금액이든 저장됩니다.',
  },
  {
    category: '제품과 가격',
    title: '보이는 가격이 실제 가격인가요?',
    answer: '아닙니다. 이 사이트는 예시 데이터로 운영합니다. 제품, 가격, 재고가 모두 예시입니다.',
    demoOnly: true,
  },
  {
    category: '계정',
    title: '닉네임을 바꾸고 싶어요',
    answer: (
      <>
        <Link to="/profile" className={`text-ink ${linkClass}`}>
          회원 정보
        </Link>
        에서 바꿀 수 있습니다.
      </>
    ),
  },
  {
    category: '계정',
    title: '탈퇴하면 내 글은 어떻게 되나요?',
    answer: '글과 댓글은 남고 작성자가 탈퇴한 회원으로 바뀝니다. 지울 글은 탈퇴하기 전에 지워 주세요.',
  },
  { category: '커뮤니티', title: '비회원 글 비밀번호를 잊었어요', answer: '로그인한 뒤 글 주소와 함께 문의를 남겨 주세요.' },
]

/** 고객문의의 첫 화면: 자주 묻는 질문 (#327). 로그인하지 않아도 보이고, 문의하기(/inquiry/new)만 로그인이 필요하다 */
export default function InquiryPage() {
  const [category, setCategory] = useState<Question['category']>()
  const questions = QUESTIONS.filter((q) => !q.demoOnly || isDemo())
  // 질문이 하나도 없는 분류는 고르지 않게 한다
  const categories = Object.values(INQUIRY_CATEGORIES).filter((c) => questions.some((q) => q.category === c))

  return (
    <section className="space-y-7 break-keep">
      <div className="flex items-center justify-between gap-4">
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">고객문의</h1>
        {/* 넓은 화면에서는 오른쪽 칸의 문의하기가 바로 보인다 */}
        <Link to="/inquiry/new" className={`${outlineButtonClass} lg:hidden`}>
          문의하기
        </Link>
      </div>
      <div className="grid items-start gap-x-10 gap-y-7 lg:grid-cols-[minmax(0,1fr)_300px]">
        <div className="space-y-5">
          <div className="flex items-center gap-4 rounded-xl bg-panel px-4.5 py-4 sm:px-6 sm:py-5">
            <LogoFace className="w-15 shrink-0 sm:w-18" />
            <div>
              <h2 className="text-lg font-semibold">무엇이 궁금하세요?</h2>
              <p className="text-[15px] text-dim">많이 묻는 질문을 먼저 모았어요.</p>
            </div>
          </div>
          <div role="group" aria-label="분류" className="flex flex-wrap gap-2">
            {[undefined, ...categories].map((c) => (
              <button
                key={c ?? ''}
                type="button"
                aria-pressed={c === category}
                onClick={() => setCategory(c)}
                className={c === category ? selectedChipClass : chipClass}
              >
                {c ?? '전체'}
              </button>
            ))}
          </div>
          <ul aria-label="자주 묻는 질문" className="divide-y border-y">
            {questions
              .filter((q) => !category || q.category === category)
              .map((q) => (
                <li key={q.title}>
                  <details className="group">
                    <summary className="flex min-h-14 cursor-pointer list-none items-center justify-between gap-4 py-2.5 font-semibold [&::-webkit-details-marker]:hidden">
                      {q.title}
                      <svg viewBox="0 0 14 14" aria-hidden="true" className="size-3.5 shrink-0 fill-none stroke-dim" strokeWidth="1.8" strokeLinecap="round">
                        <path d="M1 7H13" />
                        <path className="group-open:hidden" d="M7 1V13" />
                      </svg>
                    </summary>
                    <p className="pr-8 pb-4.5 text-[15px] text-dim">{q.answer}</p>
                  </details>
                </li>
              ))}
          </ul>
        </div>
        <aside className="space-y-3 rounded-xl border p-6 lg:sticky lg:top-22">
          <div className="space-y-1">
            <h2 className="text-lg font-semibold">원하는 답이 없나요?</h2>
            <p className="text-[15px] text-dim">로그인하고 문의를 남기면 내 문의에서 답변을 볼 수 있습니다.</p>
          </div>
          <Link to="/inquiry/new" className={`${buttonClass} w-full`}>
            문의하기
          </Link>
          <Link to="/profile/inquiries" className={`${outlineButtonClass} w-full`}>
            내 문의 보기
          </Link>
        </aside>
      </div>
    </section>
  )
}
