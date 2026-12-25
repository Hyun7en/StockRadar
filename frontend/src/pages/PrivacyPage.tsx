import { Link } from 'react-router'
import type { ReactNode } from 'react'
import { linkClass } from '../components/form'

/** 개인정보 처리방침 (/privacy). 실제로 저장·전송하는 항목만 적는다 */
export default function PrivacyPage() {
  return (
    <article className="max-w-3xl space-y-6 text-sm leading-relaxed">
      <h1 className="text-2xl font-semibold tracking-tight">개인정보 처리방침</h1>

      <Section title="1. 수집하는 항목">
        <ul className="list-inside list-disc">
          <li>회원가입: 이메일(아이디), 비밀번호(암호화해 저장), 닉네임, 휴대폰 번호</li>
          <li>소셜 로그인(네이버·구글·Discord): 제공자가 주는 이메일과 계정 고유 ID(Discord는 알림에도 씁니다). 이름은 저장하지 않습니다</li>
          <li>서비스 이용 중: 알림 받는 상품과 목표가, 알림 채널 설정, 알림 발송 기록, 게시글·댓글, 고객문의</li>
          <li>글에 붙인 사진: 사진만 저장하고, 찍은 위치나 시각 같은 촬영 정보는 저장하지 않습니다</li>
          <li>로그인하지 않고 쓰는 게시글·댓글(비회원): 닉네임, 비밀번호(암호화해 저장), 작성 IP</li>
          <li>글과 댓글 신고: 신고 이유, 자세한 내용(선택), 결과를 받을 이메일(선택)</li>
        </ul>
      </Section>

      <Section title="2. 이용 목적">
        <ul className="list-inside list-disc">
          <li>로그인과 회원 관리, 휴대폰 본인 확인(회원가입·번호 변경·아이디 찾기)</li>
          <li>재고와 목표가 알림 발송(이메일·SMS·Discord)</li>
          <li>비밀번호 재설정 메일, 고객문의 답변</li>
          <li>비회원 게시글·댓글: 고치거나 지울 때 비밀번호 확인, 도배와 불법 게시물 대응(작성 IP)</li>
          <li>신고할 때 남긴 이메일: 신고 처리 결과를 알리는 메일 한 번</li>
        </ul>
      </Section>

      <Section title="3. 처리를 맡기는 곳">
        <p>알림과 인증 메시지를 보내기 위해 아래 서비스에 받는 사람 정보와 메시지 내용을 전달합니다.</p>
        <ul className="list-inside list-disc">
          <li>CoolSMS: SMS 인증번호, 재고 알림 문자</li>
          <li>Gmail(SMTP): 재고 알림·비밀번호 재설정·문의 답변·신고 결과 메일</li>
          <li>Discord: 재고 알림 DM</li>
        </ul>
      </Section>

      <Section title="4. 보관 기간">
        <ul className="list-inside list-disc">
          <li>회원 정보, 알림 받는 상품, 알림 설정과 발송 기록, 고객문의: 탈퇴할 때까지. 탈퇴하면 바로 지우고, 백업에 남은 사본은 16일 안에 지워집니다.</li>
          <li>
            게시글과 댓글: 탈퇴해도 작성자를 ‘탈퇴한 회원’으로 바꿔 남깁니다. 삭제한 게시글은 화면에서 바로 사라지고 3개월 뒤 댓글과
            함께 완전히 지웁니다. 삭제한 댓글은 화면에서 바로 사라지지만, 그 게시글이 완전히 지워질 때까지 보관합니다.
          </li>
          <li>
            글에 붙인 사진: 게시글을 지우면 화면에서 바로 사라지고, 3개월 뒤 게시글과 함께 완전히 지웁니다. 탈퇴해도 게시글과 함께
            남고, 탈퇴한 뒤에는 직접 지울 수 없습니다. 올리고 글에 붙이지 않았거나 글에서 뺀 사진은 하루에서 이틀 사이에 지웁니다.
          </li>
          <li>
            비회원의 작성 IP: 쓴 날부터 3개월 뒤 지웁니다(게시글·댓글을 지워도 같습니다). 백업에 남은 사본은 그 뒤 16일 안에 지워집니다.
            닉네임과 비밀번호는 게시글·댓글과 함께 보관하고 함께 지웁니다.
          </li>
          <li>
            신고할 때 남긴 이메일: 신고를 처리해 결과를 보낼 때 지웁니다. 한 주소로 메일이 몰리지 않게, 주소를 알아볼 수 없게 바꾼 값만
            하루 동안 둡니다. 백업에 남은 사본은 그 뒤 16일 안에 지워집니다. 신고 이유와 내용은 신고된 게시글이 완전히 지워질 때까지
            보관하고, 탈퇴하면 누가 신고했는지와 이메일을 바로 지웁니다.
          </li>
        </ul>
      </Section>

      <Section title="5. 이용자의 권리">
        <p>
          <Link to="/profile" className={linkClass}>
            내 정보
          </Link>
          에서 정보를 고치거나 탈퇴할 수 있고, 알림 채널은 내 정보의 내 상품에서 끌 수 있습니다. 그 밖의 요청은{' '}
          <Link to="/inquiry" className={linkClass}>
            고객문의
          </Link>
          로 남겨 주세요.
        </p>
        <p>
          비회원 게시글·댓글은 쓸 때 정한 비밀번호로 지울 수 있습니다(게시글은 고칠 수도 있습니다). 비밀번호를 잊었으면 로그인한 뒤
          고객문의로 알려 주세요.
        </p>
      </Section>
    </article>
  )
}

function Section({ title, children }: { title: string; children: ReactNode }) {
  return (
    <section className="space-y-2">
      <h2 className="text-base font-semibold">{title}</h2>
      {children}
    </section>
  )
}
