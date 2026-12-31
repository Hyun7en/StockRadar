import { Link } from 'react-router'
import StockStrip from '../components/StockStrip'
import { buttonClass, outlineButtonClass } from '../components/form'
import { isDemo } from '../demo'

/** 재고 띠를 설명하는 그림에만 쓰는 예시 값 */
const EXAMPLE_DAYS = [100, 100, 93, 7, 93, 7, 100, 100, 93, 0, 7, 100, 93, 60]

/** 공개 사이트는 문자를 보내지 않는다 (ADR 0021) */
const steps = () => [
  { title: '상품 고르기', body: '모델을 고르고 원하는 상품에서 알림 받기를 누릅니다.' },
  {
    title: '받을 곳 정하기',
    body: `${isDemo() ? '이메일이나 디스코드 DM' : '이메일, 문자, 디스코드 DM'}으로 받습니다. 목표가도 정할 수 있습니다.`,
  },
  { title: '알림이 오면 바로 확인', body: '알림에 있는 링크를 누르면 판매처의 상품 페이지가 열립니다.' },
]

/** 서비스 소개 (/about) */
export default function AboutPage() {
  return (
    <div className="space-y-7 break-keep">
      <header className="max-w-180 space-y-3">
        <h1 className="text-[32px] leading-tight font-semibold tracking-[-0.03em]">StockRadar 소개</h1>
        <p className="text-lg text-dim">PC 부품의 재고와 가격을 판매처별로 모아 보여 주고, 재고가 바뀌면 알려 드립니다.</p>
      </header>
      <section className="grid items-center gap-x-14 gap-y-7 rounded-xl bg-panel p-6 sm:p-8 md:grid-cols-2">
        <div className="space-y-2">
          <h2 className="text-[22px] font-semibold">재고 띠 읽는 법</h2>
          <p className="text-dim">
            칸 하나가 하루입니다. 그날 재고가 있던 시간만큼 아래에서부터 찹니다. 오른쪽 끝이 오늘이고, 비어 있으면 종일 품절이었다는
            뜻입니다. 색이 옅은 칸은 아직 기록이 없는 날입니다.
          </p>
        </div>
        {/* 옆의 글이 설명한다. 예시 값이 실제 재고처럼 읽히지 않게 보조 기술에는 숨긴다 */}
        <div aria-hidden="true" className="space-y-2">
          <StockStrip days={EXAMPLE_DAYS} now="재고 있음" large />
          <div className="flex justify-between text-sm text-dim">
            <span>2주 전</span>
            <span>오늘</span>
          </div>
        </div>
      </section>
      <section className="space-y-5">
        <h2 className="text-[22px] font-semibold">알림을 받는 방법</h2>
        <ol className="grid gap-x-8 gap-y-6 md:grid-cols-3">
          {steps().map((step, i) => (
            <li key={step.title} className="space-y-1.5 border-t pt-4">
              <h3 className="text-lg font-semibold">
                {i + 1}. {step.title}
              </h3>
              <p className="text-dim">{step.body}</p>
            </li>
          ))}
        </ol>
      </section>
      {isDemo() && (
        <section className="space-y-2 rounded-xl border p-6">
          <h2 className="text-lg font-semibold">예시 데이터 안내</h2>
          <div className="space-y-2 text-dim">
            <p>
              이 사이트의 판매처, 상품, 가격, 재고는 모두 만들어 낸 예시입니다. 실제 서비스라면 상품 이름을 눌렀을 때 이 화면 대신
              판매처의 상품 페이지가 열립니다.
            </p>
            <p>
              이름에 "5분마다 재고 변경"이 있는 상품의 알림 받기를 누르면 10분쯤 안에 재고 알림을 받아 볼 수 있습니다. 재고가 들어왔다고
              한 번 알린 뒤 자동으로 해제됩니다.
            </p>
            <p>
              알림을 받으려면 로그인하세요. 이메일로 가입하거나 구글, 디스코드로 로그인할 수 있습니다. 문자 알림은 쓸 수 없습니다. Discord
              DM은 StockRadar 봇과 같은 디스코드 서버에 있어야 받을 수 있습니다.
            </p>
          </div>
        </section>
      )}
      <div className="flex flex-wrap gap-2.5">
        <Link to="/products" className={buttonClass}>
          상품 보기
        </Link>
        <Link to="/inquiry" className={outlineButtonClass}>
          문의하기
        </Link>
      </div>
    </div>
  )
}
