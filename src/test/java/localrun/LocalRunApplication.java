package localrun;

import net.dv8tion.jda.api.JDA;
import org.example.stockradar.StockradarApplication;
import org.mockito.Mockito;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * 로컬 확인용 실행기: Discord 봇 토큰 없이 앱을 띄우기 위해 JDA를 mock으로 교체한다.
 * 실행: ./gradlew bootTestRun (DB·Redis·Kafka 접속 정보와 JWT_SECRET 등은 환경변수로 지정)
 * org.example.stockradar 패키지 밖에 두어 컴포넌트 스캔과 다른 테스트에 영향을 주지 않는다.
 */
public class LocalRunApplication {

    @TestConfiguration(proxyBeanMethods = false)
    static class FakeExternalServices {
        @Bean
        JDA jda() {
            return Mockito.mock(JDA.class, Mockito.RETURNS_DEEP_STUBS);
        }
    }

    public static void main(String[] args) {
        System.setProperty("spring.main.allow-bean-definition-overriding", "true");
        SpringApplication.from(StockradarApplication::main).with(FakeExternalServices.class).run(args);
    }
}
