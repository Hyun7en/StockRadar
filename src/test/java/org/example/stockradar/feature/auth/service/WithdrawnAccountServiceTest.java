package org.example.stockradar.feature.auth.service;

import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.WithdrawnAccountRepository;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.io.IOException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 탈퇴한 이메일과 소셜 계정으로 30일 동안 다시 가입할 수 없다. 실제 MySQL에서 확인한다 (#367, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({WithdrawnAccountService.class, SocialLoginService.class, NicknameService.class})
class WithdrawnAccountServiceTest {

    private static final String EMAIL = "Left@Test.com";
    private static final SocialAccount GOOGLE = new SocialAccount("google", "g-1", "other@test.com");
    private static final SocialAccount DISCORD = new SocialAccount("discord", "d-1", "discord_d-1");

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");

    @Autowired WithdrawnAccountService service;
    @Autowired WithdrawnAccountRepository accounts;
    @Autowired SocialLoginService logins;
    @Autowired TestEntityManager em;

    /** 구글과 디스코드를 모두 연결한 회원이 탈퇴한다 */
    private void withdraw() {
        Member member = new Member(EMAIL, "", "radar", "", Role.MEMBER);
        member.linkSocial("google", GOOGLE.providerId());
        member.linkSocial("discord", DISCORD.providerId());
        service.block(member);
    }

    private void daysPass(int days) {
        em.getEntityManager().createNativeQuery("UPDATE withdrawn_account SET blocked_until = blocked_until - INTERVAL ? DAY")
                .setParameter(1, days).executeUpdate();
    }

    private List<?> hashes() {
        return em.getEntityManager().createNativeQuery("SELECT key_hash FROM withdrawn_account ORDER BY key_hash").getResultList();
    }

    @Test
    void 탈퇴한_이메일과_구글과_디스코드로_가입하면_날짜와_함께_거절한다() {
        withdraw();

        String from = LocalDate.now().plusDays(30).format(DateTimeFormatter.ofPattern("yyyy년 M월 d일"));
        assertThatThrownBy(() -> service.requireAllowed("left@test.com"))
                .hasMessage("탈퇴한 지 30일이 지나야 다시 가입할 수 있습니다. " + from + "부터 가입할 수 있습니다.")
                .extracting("errorCode").isEqualTo(ErrorCode.REJOIN_BLOCKED);
        // 구글은 계정 번호로, 새 디스코드 계정은 이메일로 걸린다
        for (SocialAccount account : List.of(GOOGLE, DISCORD, new SocialAccount("discord", "d-2", "left@test.com"))) {
            assertThatThrownBy(() -> logins.register(account, "새회원")).hasMessageContaining(from)
                    .extracting("errorCode").isEqualTo(ErrorCode.REJOIN_BLOCKED);
        }

        assertThatCode(() -> service.requireAllowed("new@test.com")).doesNotThrowAnyException();
        // 다른 제공자의 같은 번호는 다른 계정이다
        assertThat(service.blockedUntil(new SocialAccount("discord", "g-1", "discord_g-1"))).isNull();
    }

    @Test
    void 연결을_해제한_소셜_계정도_그_번호로_만든_아이디로_알아본다() {
        service.block(new Member("discord_d-1", "pw", "radar", "", Role.MEMBER));

        assertThat(service.blockedUntil(DISCORD)).isEqualTo(LocalDate.now().plusDays(30));
    }

    @Test
    void 이십구일까지_막고_30일째부터_가입할_수_있다() {
        withdraw();
        daysPass(29);
        assertThatThrownBy(() -> service.requireAllowed("left@test.com")).extracting("errorCode").isEqualTo(ErrorCode.REJOIN_BLOCKED);

        daysPass(1);
        assertThatCode(() -> service.requireAllowed("left@test.com")).doesNotThrowAnyException();
        assertThat(logins.register(GOOGLE, "새회원")).isEqualTo("other@test.com");

        withdraw(); // 지우기 전에 다시 탈퇴해도 옛 줄을 덮어쓴다
        assertThat(service.blockedUntil(DISCORD)).isEqualTo(LocalDate.now().plusDays(30));
        assertThat(hashes()).hasSize(3);
    }

    @Test
    void 소셜_로그인으로_들어오면_회원을_만들지_않고_다시_가입할_수_있는_날을_알려_준다() {
        withdraw();

        assertThatThrownBy(() -> logins.resolveMemberId(new SocialProfile("google", "g-1", "other@test.com", true), null))
                .isInstanceOfSatisfying(OAuth2AuthenticationException.class, e -> assertThat(e.getError())
                        .extracting(OAuth2Error::getErrorCode, OAuth2Error::getDescription)
                        .containsExactly(SocialLoginService.REJOIN_BLOCKED, LocalDate.now().plusDays(30).toString()));
    }

    @Test
    void 이미_있는_회원의_연결과_로그인은_막지_않는다() {
        withdraw();
        em.persistAndFlush(new Member("me@test.com", "pw", "me", "", Role.MEMBER));
        SocialProfile google = new SocialProfile("google", "g-1", "other@test.com", true);

        assertThat(logins.resolveMemberId(google, "me@test.com")).isEqualTo("me@test.com"); // 내 정보에서 연결
        em.flush();
        assertThat(logins.resolveMemberId(google, null)).isEqualTo("me@test.com"); // 연결한 계정으로 로그인
    }

    @Test
    void 표에는_서버_키로_바꾼_값만_남는다() {
        withdraw();

        List<?> saved = hashes();
        assertThat(saved).hasSize(3).allSatisfy(hash -> assertThat(hash.toString()).matches("[0-9a-f]{64}"));
        List<?> columns = em.getEntityManager().createNativeQuery("SHOW COLUMNS FROM withdrawn_account").getResultList();
        assertThat(columns).hasSize(2); // 값과 풀리는 날뿐이라 회원 번호와 이어지지 않는다
        // 키가 다르면 같은 계정도 다른 값이라 알아보지 못한다
        assertThat(new WithdrawnAccountService(accounts, "another-key-0123456789-0123456789").blockedUntil(GOOGLE)).isNull();
    }

    @Test
    void 기한이_지난_것만_매일_지운다() {
        withdraw();
        daysPass(30);
        service.block(new Member("recent@test.com", "pw", "recent", "", Role.MEMBER));

        service.deleteExpired();

        assertThat(hashes()).hasSize(1);
        assertThatThrownBy(() -> service.requireAllowed("recent@test.com")).extracting("errorCode").isEqualTo(ErrorCode.REJOIN_BLOCKED);
    }

    @Test
    void 키가_없거나_짧으면_뜨지_않고_운영_설정에는_기본값이_없다() throws IOException {
        for (String key : List.of("", "x".repeat(31))) {
            assertThatThrownBy(() -> new WithdrawnAccountService(accounts, key)).hasMessageContaining("WITHDRAWN_ACCOUNT_KEY");
        }

        YamlPropertySourceLoader yaml = new YamlPropertySourceLoader();
        String name = "app.withdrawn-account-key";
        assertThat(yaml.load("prod", new ClassPathResource("application-prod.yml")).get(0).getProperty(name)).hasToString("${WITHDRAWN_ACCOUNT_KEY}");
        assertThat(yaml.load("base", new ClassPathResource("application.yml")).get(0).getProperty(name)).isNull();
    }
}
