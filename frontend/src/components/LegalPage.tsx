import type { ReactNode } from 'react'
import { legal, UNDECIDED } from '../legal'

/** 이용약관과 개인정보 처리방침이 함께 쓰는 틀 (#281). 왼쪽에 번호와 제목, 오른쪽에 내용. 좁으면 위아래로 쌓인다 */
export default function LegalPage({ title, sections }: { title: string; sections: { title: string; items: ReactNode[] }[] }) {
  return (
    <article>
      <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em] max-sm:text-[28px]">{title}</h1>
      <p className="mt-1.5 mb-8 text-[15px] text-dim">시행일: {legal.effectiveDate || UNDECIDED}</p>
      {sections.map((section, i) => (
        <section key={section.title} className="grid gap-x-12 gap-y-2.5 border-t py-6 md:grid-cols-[280px_minmax(0,680px)]">
          <h2 className="text-lg font-semibold break-keep">
            {i + 1}. {section.title}
          </h2>
          <BulletList items={section.items} />
        </section>
      ))}
    </article>
  )
}

export function BulletList({ items }: { items: ReactNode[] }) {
  return (
    <ul className="list-disc space-y-1 pl-4.5 leading-relaxed break-keep wrap-anywhere">
      {items.map((item, i) => (
        <li key={i}>{item}</li>
      ))}
    </ul>
  )
}

/** 문의받을 이메일. 정하기 전에는 그렇다고 적는다 */
export function ContactEmail() {
  return legal.email ? (
    <a href={`mailto:${legal.email}`} className="underline decoration-mute underline-offset-4 hover:decoration-ink">
      {legal.email}
    </a>
  ) : (
    UNDECIDED
  )
}
