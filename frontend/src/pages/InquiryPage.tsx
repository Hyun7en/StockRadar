import { useState } from 'react'
import { INQUIRY_CATEGORIES, useSubmitInquiry } from '../api/inquiries'
import { buttonClass, Field, hintClass, inputClass, labelClass, Notice } from '../components/form'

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
    <section className="max-w-xl space-y-6">
      <h1 className="text-2xl font-semibold tracking-tight">고객문의</h1>
      <p className="text-sm text-silk-dim">답변은 가입한 이메일로 보내 드립니다.</p>
      <form
        onSubmit={(e) => {
          e.preventDefault()
          submit.mutate(
            { title: form.title.trim(), category: Number(form.category), content: form.content },
            { onSuccess: () => setForm(empty) },
          )
        }}
        className="space-y-4"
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
          <textarea required maxLength={255} rows={6} value={form.content} onChange={set('content')} className={`${inputClass} w-full`} />
        </label>
        <p className={`-mt-3 text-right tabular-nums ${hintClass}`}>{form.content.length}/255</p>
        {submit.error && <Notice kind="error">{submit.error.message}</Notice>}
        {submit.data && <Notice kind="success">문의가 접수되었습니다 (접수 번호 {submit.data.inquiryId}).</Notice>}
        <button type="submit" disabled={submit.isPending} className={buttonClass}>
          문의하기
        </button>
      </form>
    </section>
  )
}
