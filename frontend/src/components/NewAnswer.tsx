/** 새 답변이 있다는 파란 점 (#342). 화면 읽기 프로그램은 "새 답변"으로 읽는다. 놓는 자리에 relative나 absolute가 있어야 한다 */
export function NewAnswerDot({ className = 'bg-accent' }: { className?: string }) {
  return (
    <span className={`inline-block size-1.75 shrink-0 rounded-full ${className}`}>
      <span className="sr-only"> 새 답변</span>
    </span>
  )
}

/** 점과 글자. 글자를 둘 자리가 있을 때 */
export default function NewAnswer({ count }: { count?: number }) {
  return (
    <span className="inline-flex items-center gap-1.5 text-sm font-semibold whitespace-nowrap text-accent tabular-nums">
      <span aria-hidden="true" className="size-1.75 rounded-full bg-accent" />
      새 답변{count !== undefined && ` ${count}`}
    </span>
  )
}
