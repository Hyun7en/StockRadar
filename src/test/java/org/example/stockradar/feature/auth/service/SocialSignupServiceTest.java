package org.example.stockradar.feature.auth.service;

import jakarta.persistence.EntityManager;
import org.example.stockradar.feature.auth.dto.SocialSignupResponse;
import org.example.stockradar.feature.auth.entity.Member;
import org.example.stockradar.feature.auth.entity.Role;
import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.auth.session.LoginSessionService;
import org.example.stockradar.global.exception.ErrorCode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import tools.jackson.databind.json.JsonMapper;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** 처음 소셜 로그인한 사람의 가입을 실제 MySQL과 Redis에서 확인한다 (#320, ADR 0033, Docker 필요) */
@Testcontainers
@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Import({SocialLoginService.class, NicknameService.class, WithdrawnAccountService.class})
class SocialSignupServiceTest {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");
    @Container
    static GenericContainer<?> redis = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);

    static LettuceConnectionFactory factory;
    static StringRedisTemplate template;

    @Autowired SocialLoginService logins;
    @Autowired MemberRepository members;
    @Autowired TransactionTemplate tx;
    @Autowired EntityManager em;

    private SocialSignupStore store;
    private LoginSessionService sessions;
    private SocialSignupService service;
    /** 테스트마다 다른 계정 */
    private final String key = UUID.randomUUID().toString().substring(0, 8);
    private final String email = key + "@test.com";
    private final SocialProfile profile = new SocialProfile("google", "g-" + key, email, true);
    private final SocialAccount account = SocialAccount.of(profile);

    @BeforeAll
    static void connect() {
        factory = new LettuceConnectionFactory(new RedisStandaloneConfiguration(redis.getHost(), redis.getMappedPort(6379)));
        factory.afterPropertiesSet();
        template = new StringRedisTemplate(factory);
        template.afterPropertiesSet();
    }

    @AfterAll
    static void disconnect() {
        factory.destroy();
    }

    @BeforeEach
    void setUp() {
        store = new SocialSignupStore(template, new JsonMapper());
        sessions = new LoginSessionService(template);
        service = new SocialSignupService(store, logins, sessions);
    }

    private Member save(String memberId, String pw, String nickname) {
        return tx.execute(status -> {
            Member member = new Member(memberId, pw, nickname, null, Role.MEMBER);
            em.persist(member);
            return member;
        });
    }

    private Member find() {
        return members.findByMemberId(email);
    }

    @Test
    void 가입하기_전에는_회원이_없고_가입하면_고른_닉네임으로_로그인된다() {
        assertThat(logins.resolveMemberId(profile, null)).isNull();
        String token = store.create(account, false);

        SocialSignupResponse info = service.get(token);
        assertThat(info.provider()).isEqualTo("google");
        assertThat(info.email()).isEqualTo(email);
        assertThat(info.suggestedNickname()).matches("회원[0-9]{6}");
        assertThat(find()).isNull();

        SocialSignupService.SignedUp result = service.signUp(token, "닉" + key);

        assertThat(find().getNickname()).isEqualTo("닉" + key);
        assertThat(find().getGoogleId()).isEqualTo("g-" + key);
        assertThat(sessions.getMemberId(result.sessionId())).isEqualTo(email);
        assertThat(result.remember()).isFalse();
        // 다음부터는 가입 화면 없이 로그인된다
        assertThat(logins.resolveMemberId(profile, null)).isEqualTo(email);
    }

    @Test
    void 로그인_상태_유지를_골랐으면_가입한_뒤에도_14일_유지된다() {
        SocialSignupService.SignedUp result = service.signUp(store.create(account, true), "닉" + key);

        assertThat(result.remember()).isTrue();
        assertThat(Duration.ofSeconds(template.getExpire("SESSION:" + result.sessionId())))
                .isBetween(Duration.ofDays(14).minusMinutes(1), Duration.ofDays(14));
    }

    @Test
    void 닉네임이_겹치면_저장하지_않고_다른_닉네임으로_다시_가입할_수_있다() {
        save("other-" + email, "pw", "닉" + key);
        String token = store.create(account, false);

        assertThatThrownBy(() -> service.signUp(token, "닉" + key.toUpperCase())) // 대소문자만 달라도 겹친다
                .extracting("errorCode").isEqualTo(ErrorCode.DUPLICATE_NICKNAME);
        assertThat(find()).isNull();

        service.signUp(token, "새" + key);
        assertThat(find().getNickname()).isEqualTo("새" + key);
    }

    @Test
    void 대기_정보는_10분만_두고_없거나_가입을_마쳤으면_다시_로그인하라고_한다() {
        String token = store.create(account, false);
        assertThat(template.getExpire("SOCIAL_SIGNUP:" + token)).isBetween(590L, 600L);
        service.signUp(token, "닉" + key);

        for (String gone : new String[]{token, "없는-토큰", null}) {
            assertThatThrownBy(() -> service.get(gone)).extracting("errorCode").isEqualTo(ErrorCode.SOCIAL_SIGNUP_EXPIRED);
            assertThatThrownBy(() -> service.signUp(gone, "새" + key)).extracting("errorCode").isEqualTo(ErrorCode.SOCIAL_SIGNUP_EXPIRED);
        }
        assertThat(find().getNickname()).isEqualTo("닉" + key);
    }

    @Test
    void 탭_두_개에서_차례로_가입해도_회원은_하나이고_둘_다_로그인된다() {
        String first = store.create(account, false);
        String second = store.create(account, false);
        service.signUp(first, "닉" + key);

        SocialSignupService.SignedUp result = service.signUp(second, "새" + key);

        assertThat(sessions.getMemberId(result.sessionId())).isEqualTo(email);
        assertThat(find().getNickname()).isEqualTo("닉" + key);
    }

    @Test
    void 가입_화면을_보는_사이_같은_이메일로_회원이_생기면_합치지_않는다() {
        String token = store.create(account, false);
        save(email, "$2a$hash", "먼저" + key);

        assertThatThrownBy(() -> service.signUp(token, "닉" + key)).extracting("errorCode").isEqualTo(ErrorCode.DUPLICATE_MEMBER);
        assertThat(find().getGoogleId()).isNull();
    }

    /** 먼저 저장한 트랜잭션이 끝나기 전에 가입하기를 누른다. 유일 제약에 걸려 기다리다가 먼저 것이 저장된 뒤에 실패한다 */
    private CompletableFuture<SocialSignupService.SignedUp> signUpDuring(Runnable first, String nickname) {
        String token = store.create(account, false);
        return tx.execute(status -> {
            first.run();
            em.flush();
            CompletableFuture<SocialSignupService.SignedUp> signUp = CompletableFuture.supplyAsync(() -> service.signUp(token, nickname));
            assertThatThrownBy(() -> signUp.get(500, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            return signUp;
        });
    }

    @Test
    void 같은_순간에_두_번_눌러도_회원은_하나이고_그_회원으로_로그인된다() {
        SocialSignupService.SignedUp result = signUpDuring(() -> logins.register(account, "닉" + key), "닉" + key).join();

        assertThat(sessions.getMemberId(result.sessionId())).isEqualTo(email);
        assertThat(members.findAll().stream().filter(m -> ("g-" + key).equals(m.getGoogleId()))).hasSize(1);
    }

    @Test
    void 같은_순간에_같은_이메일로_비밀번호_회원이_생기면_합치지_않는다() {
        CompletableFuture<SocialSignupService.SignedUp> signUp =
                signUpDuring(() -> em.persist(new Member(email, "$2a$hash", "먼저" + key, null, Role.MEMBER)), "닉" + key);

        assertThatThrownBy(signUp::join).cause().extracting("errorCode").isEqualTo(ErrorCode.DUPLICATE_MEMBER);
        assertThat(find().getGoogleId()).isNull();
    }

    @Test
    void 같은_순간에_남이_같은_닉네임을_쓰면_중복이라고_알리고_다시_가입할_수_있다() {
        CompletableFuture<SocialSignupService.SignedUp> signUp =
                signUpDuring(() -> em.persist(new Member("other-" + email, "pw", "닉" + key, null, Role.MEMBER)), "닉" + key);

        assertThatThrownBy(signUp::join).cause().extracting("errorCode").isEqualTo(ErrorCode.DUPLICATE_NICKNAME);
        assertThat(find()).isNull();
    }

    @Test
    void 여러_번을_한꺼번에_눌러도_회원은_하나다() {
        String token = store.create(account, false);
        List<CompletableFuture<Object>> clicks = IntStream.range(0, 8).mapToObj(i -> CompletableFuture.<Object>supplyAsync(() -> {
            try {
                return service.signUp(token, "닉" + key).memberId();
            } catch (org.example.stockradar.global.exception.BusinessException e) {
                return e.getErrorCode();
            }
        })).toList();

        // 먼저 끝난 요청이 대기 정보를 지운 뒤에 온 것만 만료로 답한다
        assertThat(clicks).extracting(CompletableFuture::join).contains(email).isSubsetOf(email, ErrorCode.SOCIAL_SIGNUP_EXPIRED);
        assertThat(members.findAll().stream().filter(m -> email.equals(m.getMemberId()))).hasSize(1);
    }
}
