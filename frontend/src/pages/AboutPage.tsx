import { Link } from 'react-router'
import { linkClass } from '../components/form'
import { isDemo } from '../demo'

/** 공개 사이트는 문자를 보내지 않는다 (ADR 0021) */
const features = () => [
  { title: '판매처별 재고·가격', body: '같은 모델을 파는 여러 판매처의 재고와 현재가를 한 화면에서 비교합니다.' },
  {
    title: '재고 알림',
    body: `관심상품으로 등록한 판매처의 재고가 바뀌면 ${isDemo() ? '이메일·Discord' : '이메일·SMS·Discord'} 중 고른 채널로 알려 드립니다.`,
  },
  { title: '커뮤니티', body: '구매 정보와 후기를 게시판에서 나눌 수 있습니다.' },
]

/** 서비스 소개 (/about) */
export default function AboutPage() {
  return (
    <section className="space-y-8">
      <header className="space-y-2">
        <h1 className="text-2xl font-semibold tracking-tight">StockRadar 소개</h1>
        <p className="text-silk-dim">
          StockRadar는 PC 부품을 판매처별로 모아 재고와 가격을 보여 주고, 재고가 바뀌면 알림을 보내는 서비스입니다.
        </p>
      </header>
      {isDemo() && (
        <section className="space-y-2 border-l-2 border-gold bg-board p-4 text-sm">
          <h2 className="font-semibold">예시 데이터 안내</h2>
          <p>
            이 사이트의 판매처, 상품, 가격, 재고는 모두 만들어 낸 예시입니다. 실제 서비스라면 상품 이름을 눌렀을 때 이 화면 대신
            판매처의 상품 페이지가 열립니다.
          </p>
          <p>
            이름에 "5분마다 재고 변경"이 있는 상품의 알림 받기를 누르면 10분쯤 안에 재고 알림을 받아 볼 수 있습니다. 재고가 들어왔다고
            한 번 알린 뒤 자동으로 해제됩니다.
          </p>
          <p>
            알림을 받으려면 구글이나 디스코드로 로그인하세요. 문자는 보내지 않아 회원가입과 문자 알림은 쓸 수 없습니다. Discord DM은
            StockRadar 봇과 같은 디스코드 서버에 있어야 받을 수 있습니다.
          </p>
        </section>
      )}
      <ul className="grid gap-6 sm:grid-cols-3">
        {features().map((f) => (
          <li key={f.title} className="space-y-1 border-t pt-3">
            <h2 className="font-semibold">{f.title}</h2>
            <p className="text-sm text-silk-dim">{f.body}</p>
          </li>
        ))}
      </ul>
      <p className="text-sm text-silk-dim">
        궁금한 점은{' '}
        <Link to="/inquiry" className={`text-silk ${linkClass}`}>
          고객문의
        </Link>
        로 남겨 주세요.
      </p>
    </section>
  )
}
