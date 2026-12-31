import { useState } from 'react'
import { Link } from 'react-router'
import { INQUIRY_CATEGORIES, useSubmitInquiry } from '../api/inquiries'
import Character from '../components/Character'
import { buttonClass, Field, hintClass, inputClass, labelClass, linkClass, Notice, outlineButtonClass } from '../components/form'

/** 보낸 뒤 칸이 사라지므로 키보드와 화면 읽기 프로그램의 위치를 결과로 옮긴다 */
const focus = (element: HTMLElement | null) => element?.focus()

/** 문의하기 (/inquiry/new). 답변은 내 문의에서 보고, 메일로는 답변이 왔다고만 알린다 */
export default function InquiryFormPage() {
  const submit = useSubmitInquiry()
  const [form, setForm] = useState({ title: '', category: '', content: '' })
  const set = (key: keyof typeof form) => (e: { target: { value: string } }) => {
    submit.reset()
    setForm({ ...form, [key]: e.target.value })
  }

  if (submit.data) {
    return (
      <section className="flex flex-col items-center gap-1.5 py-12 text-center break-keep sm:py-18">
        <Character expression="laugh" className="w-33 sm:w-37.5" />
        <h1 ref={focus} tabIndex={-1} className="mt-3.5 text-xl font-semibold outline-none">
          문의를 잘 받았어요
        </h1>
        <p className="text-[15px] text-dim">답변이 오면 메일로 알려 드릴게요.</p>
        <Link to="/profile/inquiries" className={`mt-3.5 ${outlineButtonClass}`}>
          내 문의 보기
        </Link>
      </section>
    )
  }
  return (
    <section className="max-w-160 space-y-6 break-keep">
      <Link to="/inquiry" className={`inline-block text-[15px] ${linkClass}`}>
        고객문의로 돌아가기
      </Link>
      <div className="space-y-1.5">
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">문의하기</h1>
        <p className="text-dim">답변은 내 문의에서 볼 수 있고, 답변이 오면 이메일로 알려 드립니다.</p>
      </div>
      <form
        onSubmit={(e) => {
          e.preventDefault()
          submit.mutate({ title: form.title.trim(), category: Number(form.category), content: form.content })
        }}
        className="space-y-5"
      >
        <label className="block space-y-1">
          <span className={labelClass}>분류</span>
          <select required value={form.category} onChange={set('category')} className={`${inputClass} w-full`}>
            <option value="" disabled>
              분류를 선택하세요
            </option>
            {Object.entries(INQUIRY_CATEGORIES).map(([value, label]) => (
              <option key={value} value={value}>
                {label}
              </option>
            ))}
          </select>
        </label>
        <Field label="제목" required maxLength={255} value={form.title} onChange={set('title')} />
        <label className="block space-y-1">
          <span className={labelClass}>내용</span>
          <textarea required maxLength={255} rows={8} value={form.content} onChange={set('content')} className={`${inputClass} w-full`} />
        </label>
        <p className={`-mt-4 text-right tabular-nums ${hintClass}`}>{form.content.length}/255</p>
        {submit.error && <Notice kind="error">{submit.error.message}</Notice>}
        <button type="submit" disabled={submit.isPending} className={`${buttonClass} min-w-32 max-sm:w-full`}>
          {submit.isPending ? '보내는 중…' : '문의하기'}
        </button>
      </form>
    </section>
  )
}
