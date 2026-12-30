import { Component, type ReactNode } from 'react'
import { buttonClass } from './form'
import Guide from './Guide'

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
      <Guide
        role="alert"
        expression="dizzy"
        title="화면을 보여 주지 못했어요"
        description="새로고침하거나 다른 메뉴로 가 보세요."
        action={
          <button type="button" onClick={() => window.location.reload()} className={buttonClass}>
            새로고침
          </button>
        }
      />
    )
  }
}
