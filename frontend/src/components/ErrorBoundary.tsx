import { Component, type ReactNode } from 'react'
import { buttonClass } from './form'

type Props = { children: ReactNode; resetKey: string }
type State = { failed: boolean; resetKey: string }

/** 화면을 그리다 오류가 나면 흰 화면 대신 안내를 보여 준다 (#140). resetKey(주소)가 바뀌면 다시 그려 본다 */
export default class ErrorBoundary extends Component<Props, State> {
  state: State = { failed: false, resetKey: this.props.resetKey }

  static getDerivedStateFromError(): Partial<State> {
    return { failed: true }
  }

  static getDerivedStateFromProps({ resetKey }: Props, state: State): State | null {
    return resetKey === state.resetKey ? null : { failed: false, resetKey }
  }

  render() {
    if (!this.state.failed) {
      return this.props.children
    }
    return (
      <section role="alert" className="space-y-4 py-16 text-center">
        <h1 className="text-xl font-bold">화면을 표시하지 못했습니다</h1>
        <p className="text-gray-600">잠시 후 새로고침하거나 다른 메뉴를 이용해 주세요.</p>
        <button type="button" onClick={() => window.location.reload()} className={buttonClass}>
          새로고침
        </button>
      </section>
    )
  }
}
