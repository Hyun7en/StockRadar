package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 닉네임은 30일에 한 번 바꾸고, 예전 닉네임은 30일 동안 남이 쓰지 못한다. 실제 MySQL의 정렬 규칙으로 확인한다 (#362, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({NicknameService.class, SocialLoginService.class, WithdrawnAccountService.class})
class NicknameServiceTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired NicknameService service;
    @Autowired SocialLoginService socialLoginService;
    @Autowired MemberRepository memberRepository;
    @Autowired TestEntityManager em;

    private Member member(String nickname) {
        return em.persistAndFlush(new Member(nickname + "@test.com", "pw", nickname, null, Role.MEMBER));
    }

    /** 바꾼 때와 막아 둔 기한을 그만큼 앞으로 당긴다 */
    private void daysPass(Member member, int days) {
        em.flush();
        em.getEntityManager().createNativeQuery("UPDATE member SET nickname_changed_at = nickname_changed_at - INTERVAL ? DAY WHERE member_code = ?")
                .setParameter(1, days).setParameter(2, member.getMemberCode()).executeUpdate();
        em.getEntityManager().createNativeQuery("UPDATE nickname_hold SET held_until = held_until - INTERVAL ? DAY WHERE member_code = ?")
                .setParameter(1, days).setParameter(2, member.getMemberCode()).executeUpdate();
        em.refresh(member);
    }

    private List<?> held() {
        em.flush();
        return em.getEntityManager().createNativeQuery("SELECT nickname FROM nickname_hold ORDER BY nickname").getResultList();
    }

    @Test
    void 처음은_바로_바꾸고_두_번째는_30일_뒤에_바꾼다() {
        Member me = member("radar");
        service.change(me, "second");

        assertThatThrownBy(() -> service.change(me, "third")).extracting("errorCode").isEqualTo(ErrorCode.NICKNAME_CHANGED_RECENTLY);
        daysPass(me, 29);
        assertThatThrownBy(() -> service.change(me, "third")).extracting("errorCode").isEqualTo(ErrorCode.NICKNAME_CHANGED_RECENTLY);

        daysPass(me, 1);
        service.change(me, "third");
        assertThat(me.getNickname()).isEqualTo("third");
    }

    @Test
    void 다시_바꿀_수_있는_날은_30일_뒤_그날이_시작될_때다() {
        Member me = new Member("me@test.com", "pw", "radar", null, Role.MEMBER);
        assertThat(me.nicknameChangeableAt(LocalDateTime.of(2026, 12, 31, 15, 0))).isNull();

        me.changeNickname("second", LocalDateTime.of(2026, 12, 31, 15, 0));
        LocalDateTime at = LocalDateTime.of(2027, 1, 30, 0, 0);
        assertThat(me.nicknameChangeableAt(at.minusNanos(1))).isEqualTo(at);
        assertThat(me.nicknameChangeableAt(at)).isNull();
    }

    @Test
    void 예전_닉네임은_30일_동안_대소문자를_바꿔도_남이_쓸_수_없고_그_뒤에는_쓸_수_있다() {
        Member me = member("radar");
        Member other = member("other");
        service.change(me, "second");

        // 가입, 소셜 가입, 닉네임 변경 모두 이미 쓰는 닉네임과 같은 답이다
        assertThatThrownBy(() -> service.requireFree("RADAR", null)).extracting("errorCode").isEqualTo(ErrorCode.DUPLICATE_NICKNAME);
        assertThatThrownBy(() -> socialLoginService.register(new SocialAccount("google", "g-1", "new@test.com"), "radar"))
                .extracting("errorCode").isEqualTo(ErrorCode.DUPLICATE_NICKNAME);
        assertThatThrownBy(() -> service.change(other, "radar")).extracting("errorCode").isEqualTo(ErrorCode.DUPLICATE_NICKNAME);
        assertThat(service.isTaken("radar", null)).isTrue(); // 추천 닉네임도 이것을 보고 피한다

        daysPass(me, 30);
        assertThatCode(() -> service.requireFree("radar", null)).doesNotThrowAnyException();
        service.change(other, "radar");
        assertThat(other.getNickname()).isEqualTo("radar");
    }

    @Test
    void 예전_주인은_30일이_지나면_되돌릴_수_있고_돌아온_뒤의_변경도_막힌다() {
        Member me = member("radar");
        service.change(me, "second");
        daysPass(me, 29);
        assertThat(service.isTaken("radar", me.getMemberCode())).isFalse(); // 막아 둔 것은 남에게만 적용된다

        daysPass(me, 1);
        service.change(me, "radar");
        daysPass(me, 30);
        service.change(me, "third"); // 기한이 지난 옛 줄이 남아 있어도 덮어쓴다

        assertThat(service.isTaken("radar", null)).isTrue();
    }

    @Test
    void 대소문자만_바꾸면_막아_두는_닉네임은_없다() {
        Member me = member("radar");
        service.change(me, "Radar");

        assertThat(held()).isEmpty();
        assertThatThrownBy(() -> service.change(me, "RADAR")).extracting("errorCode").isEqualTo(ErrorCode.NICKNAME_CHANGED_RECENTLY);
    }

    @Test
    void 예전_주인이_탈퇴하면_막아_둔_닉네임도_없어진다() {
        Member me = member("radar");
        service.change(me, "second");
        em.flush();

        memberRepository.deleteRowByMemberCode(me.getMemberCode());

        assertThat(service.isTaken("radar", null)).isFalse();
        assertThat(service.isTaken("second", null)).isFalse();
    }

    @Test
    void 기한이_지난_것만_매일_지운다() {
        Member old = member("old1");
        Member recent = member("recent1");
        service.change(old, "old2");
        service.change(recent, "recent2");
        daysPass(old, 30);

        service.deleteExpiredHolds();

        assertThat(held()).isEqualTo(List.of("recent1"));
    }
}
