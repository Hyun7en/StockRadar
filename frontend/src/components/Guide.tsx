import { useQueryClient, type Query } from '@tanstack/react-query'
import type { ReactNode } from 'react'
import { isServerDown } from '../api/client'
import Character, { type Expression } from './Character'
import { buttonClass, linkClass, Notice } from './form'

type GuideProps = {
  expression: Expression
  title: string
  description?: string
  /** 갈 곳이나 할 일 하나 */
  action: ReactNode
  /** 화면에 이미 제목(h1)이 있으면 h2 */
  heading?: 'h1' | 'h2'
  /** 하려던 일이 막혔을 때는 alert로 바로 읽힌다 */
  role?: 'alert'
}

/** 보여 줄 것이 없을 때의 안내: 캐릭터, 제목, 설명, 버튼 (#326). 말투는 "~요" */
export default function Guide({ expression, title, description, action, heading: Heading = 'h1', role }: GuideProps) {
  return (
    <section role={role} className="flex flex-col items-center gap-1.5 py-12 text-center break-keep sm:py-18">
      <Character expression={expression} className="w-33 sm:w-37.5" />
      <Heading className="mt-3.5 text-xl font-semibold">{title}</Heading>
      {description && <p className="text-[15px] text-dim">{description}</p>}
      <div className="pt-3.5">{action}</div>
    </section>
  )
}

const failed = (query: Query) => query.state.status === 'error'

/** 실패한 조회를 모두 다시 부른다. 서버가 돌아왔으면 헤더처럼 다른 자리도 함께 돌아온다 */
function useRetry() {
  const client = useQueryClient()
  return () => void client.refetchQueries({ type: 'active', predicate: failed })
}

/** 서버에 연결하지 못했을 때. 화면 하나에 한 번만 보인다 */
export function ServerDown({ heading }: { heading?: 'h1' | 'h2' }) {
  const retry = useRetry()
  return (
    <Guide
      role="alert"
      heading={heading}
      expression="dizzy"
      title="서버에 연결하지 못했어요"
      description="잠시 뒤에 다시 시도해 주세요."
      action={
        <button type="button" onClick={retry} className={buttonClass}>
          다시 시도
        </button>
      }
    />
  )
}

/**
 * 조회에 실패한 자리. 서버에 연결하지 못했으면 안내와 "다시 시도"를, 다른 실패(4xx 등)는 서버가 준 이유를 보여 준다.
 * small: 화면의 한 칸일 때. 캐릭터 없이 한 줄로 보인다
 */
export function LoadError({ error, small = false }: { error: Error; small?: boolean }) {
  const retry = useRetry()
  if (!isServerDown(error)) return <Notice kind="error">{error.message}</Notice>
  if (!small) return <ServerDown heading="h2" />
  return (
    <div>
      <Notice kind="error">서버에 연결하지 못했습니다.</Notice>
      <button type="button" onClick={retry} className={`min-h-11 text-[15px] ${linkClass}`}>
        다시 시도
      </button>
    </div>
  )
}
