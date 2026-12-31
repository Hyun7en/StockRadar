import { useEffect, useRef, useState, type ReactNode } from 'react'
import type { ProductModel } from '../api/products'
import { ModelCells, ModelMenuButton } from './ModelCells'
import { ModelPrice, ModelStock } from './ModelSummary'
import { useMenu } from './useMenu'

type Props = {
  name: string
  model: Pick<ProductModel, 'inStockCount' | 'lowestPrice'>
  models: ProductModel[]
  slug: string
  search: string
  children: ReactNode
}

/**
 * 모델 요약이 헤더 위로 지나가면 헤더 아래에 붙는 한 줄 (#354). 요약 바로 뒤에 둔다.
 * 화면에 띄우므로 나오고 사라져도 본문이 밀리지 않고, 보이지 않을 때는 아예 없어서 Tab이나 화면 읽기 프로그램에도 걸리지 않는다.
 */
export default function FollowBar(props: Props) {
  const [passed, setPassed] = useState(false)
  const end = useRef<HTMLDivElement>(null)
  useEffect(() => {
    // 위쪽은 헤더 높이(64px)만큼 줄이고, 아래쪽은 아주 넓혀서 화면 위로 지나간 때만 벗어난 것이 된다
    const observer = new IntersectionObserver(([entry]) => setPassed(!entry.isIntersecting), { rootMargin: '-64px 0px 100000px 0px' })
    observer.observe(end.current!)
    return () => observer.disconnect()
  }, [])

  return (
    <>
      <div ref={end} />
      {passed && <Bar {...props} />}
    </>
  )
}

function Bar({ name, model, models, slug, search, children }: Props) {
  const menu = useMenu()
  return (
    <section aria-label="보고 있는 모델" className="follow-bar fixed inset-x-0 top-16 z-10 border-b bg-page">
      <div className="relative mx-auto flex min-h-14 max-w-280 items-center gap-x-3 px-6 whitespace-nowrap md:gap-x-5">
        <div ref={menu.box} className="mr-auto min-w-0 md:mr-0">
          <ModelMenuButton name={name} open={menu.open} onClick={menu.toggle} className="min-h-11 max-w-full" />
          {menu.open && (
            <nav aria-label="모델 바꾸기" className="absolute inset-x-6 top-15 max-h-[calc(100dvh-9rem)] overflow-y-auto rounded-xl border border-mute bg-page p-3">
              <ModelCells models={models} slug={slug} search={search} state={{ keepScroll: true, toList: true }} onPick={menu.focusButton} />
            </nav>
          )}
        </div>
        <p className="font-semibold tabular-nums max-md:[&>span]:hidden">
          <ModelPrice model={model} />
        </p>
        {model.inStockCount > 0 && (
          <p className="text-sm font-semibold">
            <ModelStock model={model} />
          </p>
        )}
        <div className="ml-auto flex items-center gap-x-5 max-md:hidden">{children}</div>
      </div>
    </section>
  )
}
