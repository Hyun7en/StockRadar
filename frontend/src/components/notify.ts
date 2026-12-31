import { createContext, useContext } from 'react'
import type { Expression } from './Character'

/**
 * 버튼을 누른 결과를 화면을 밀지 않고 알린다 (#247). 화면 아래에 잠깐 띄운다.
 * quiet면 보이지 않고 화면 읽기 프로그램에만 알린다 (버튼 글자가 바뀌어 눈으로는 이미 알 수 있을 때).
 * expression을 주면 캐릭터가 말한다 (#355). 한 문장이라 4초만 띄우고 닫기 버튼이 없다. detail은 그 아래에 작게 덧붙인다.
 */
export type NotifyOptions = { quiet?: boolean; expression?: Expression; detail?: string }
export type Notify = (message: string, options?: NotifyOptions) => void

export const NotifyContext = createContext<Notify>(() => {})

export const useNotify = () => useContext(NotifyContext)
