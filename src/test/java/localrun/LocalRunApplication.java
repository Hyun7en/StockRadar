package localrun;

import jakarta.mail.internet.MimeMessage;
import net.dv8tion.jda.api.JDA;
import org.example.stockradar.StockradarApplication;
import org.mockito.Mockito;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;

/**
 * 로컬 확인용 실행기: Discord 봇 토큰 없이 앱을 띄우기 위해 JDA를 mock으로 교체하고,
 * 메일 계정 없이도 메일을 보내는 기능(문의 답변 등)을 확인할 수 있게 메일은 실제로 보내지 않는다.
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

        /** 메시지는 만들되 SMTP로 보내지 않는다 */
        @Bean
        JavaMailSender javaMailSender() {
            return new JavaMailSenderImpl() {
                @Override
                public void send(MimeMessage... mimeMessages) {
                    System.out.println("[local] 메일 " + mimeMessages.length + "건 발송 생략");
                }
            };
        }
    }

    public static void main(String[] args) {
        System.setProperty("spring.main.allow-bean-definition-overriding", "true");
        SpringApplication.from(StockradarApplication::main).with(FakeExternalServices.class).run(args);
    }
}
