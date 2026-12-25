import { useState, type ReactNode } from 'react'
import { Link } from 'react-router'
import { INQUIRY_CATEGORIES, useSubmitInquiry } from '../api/inquiries'
import { buttonClass, Field, hintClass, inputClass, labelClass, linkClass, Notice } from '../components/form'

const empty = { title: '', category: '', content: '' }

/** 고객문의 접수. 답변은 가입한 이메일로 간다 */
export default function InquiryPage() {
  const submit = useSubmitInquiry()
  const [form, setForm] = useState(empty)
  const set = (key: keyof typeof form) => (e: { target: { value: string } }) => {
    submit.reset()
    setForm({ ...form, [key]: e.target.value })
  }

  return (
    <section className="space-y-7 break-keep">
      <div className="space-y-1.5">
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">고객문의</h1>
        <p className="text-dim">답변은 가입한 이메일로 보내 드립니다.</p>
      </div>
      <div className="grid gap-x-16 gap-y-10 lg:grid-cols-[1fr_24rem]">
        <form
          onSubmit={(e) => {
            e.preventDefault()
            submit.mutate(
              { title: form.title.trim(), category: Number(form.category), content: form.content },
              { onSuccess: () => setForm(empty) },
            )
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
          {submit.data && <Notice kind="success">문의가 접수되었습니다 (접수 번호 {submit.data.inquiryId}).</Notice>}
          <button type="submit" disabled={submit.isPending} className={`${buttonClass} min-w-32`}>
            문의하기
          </button>
        </form>
        <aside>
          <h2 className="mb-3 text-lg font-semibold">보내기 전에 확인해 보세요</h2>
          <Check title="재입고 알림이 안 와요">
            <Link to="/wishlist" className={`text-ink ${linkClass}`}>
              내 상품
            </Link>
            에서 받을 곳이 켜져 있는지 확인해 주세요. 메일은 스팸함에 있을 수 있습니다.
          </Check>
          <Check title="디스코드 DM이 안 와요">StockRadar 봇과 같은 디스코드 서버에 있어야 받을 수 있습니다.</Check>
          <Check title="비회원 글 비밀번호를 잊었어요">글 주소와 함께 문의를 남겨 주세요.</Check>
        </aside>
      </div>
    </section>
  )
}

function Check({ title, children }: { title: string; children: ReactNode }) {
  return (
    <div className="space-y-1 border-t py-4">
      <h3 className="font-semibold">{title}</h3>
      <p className="text-[15px] text-dim">{children}</p>
    </div>
  )
}
