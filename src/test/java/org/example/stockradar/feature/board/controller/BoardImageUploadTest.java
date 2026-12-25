package org.example.stockradar.feature.board.controller;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import org.example.stockradar.feature.board.dto.BoardImageDto;
import org.example.stockradar.feature.board.image.BoardImageService;
import org.example.stockradar.global.exception.BusinessException;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.servlet.autoconfigure.MultipartAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.tomcat.autoconfigure.servlet.TomcatServletWebServerAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** 사진 올리기 요청 (#275). 파일 크기 한도는 MockMvc로는 걸리지 않아 application.yml의 설정으로 실제 Tomcat을 띄운다 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, classes = BoardImageUploadTest.Server.class)
class BoardImageUploadTest {

    private static final int MB = 1024 * 1024;

    @Configuration
    @ImportAutoConfiguration({TomcatServletWebServerAutoConfiguration.class, DispatcherServletAutoConfiguration.class,
            WebMvcAutoConfiguration.class, MultipartAutoConfiguration.class, JacksonAutoConfiguration.class,
            HttpMessageConvertersAutoConfiguration.class})
    @Import({BoardImageController.class, GlobalExceptionHandler.class})
    static class Server {

        /** 보안 필터 대신 로그인한 회원으로 만든다 (비로그인은 SecurityConfigTest) */
        @Bean
        Filter login() {
            Principal me = new UsernamePasswordAuthenticationToken("me@test.com", null, List.of());
            return (request, response, chain) -> chain.doFilter(new HttpServletRequestWrapper((HttpServletRequest) request) {
                @Override
                public Principal getUserPrincipal() {
                    return me;
                }
            }, response);
        }
    }

    @LocalServerPort int port;
    @MockitoBean BoardImageService imageService;

    private final HttpClient client = HttpClient.newHttpClient();

    private HttpResponse<String> post(String contentType, byte[] body) throws IOException, InterruptedException {
        return client.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/v1/images"))
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.ofByteArray(body)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> upload(String field, int size) throws IOException, InterruptedException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.writeBytes(("--XX\r\nContent-Disposition: form-data; name=\"" + field + "\"; filename=\"../../a.jpg\"\r\n"
                + "Content-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8));
        body.writeBytes(new byte[size]);
        body.writeBytes("\r\n--XX--\r\n".getBytes(StandardCharsets.UTF_8));
        return post("multipart/form-data; boundary=XX", body.toByteArray());
    }

    @Test
    void 한도_안의_파일은_201과_번호를_준다() throws Exception {
        UUID imageId = UUID.randomUUID();
        given(imageService.upload(eq("me@test.com"), any())).willReturn(new BoardImageDto(imageId, 40, 30));

        HttpResponse<String> response = upload("file", 3 * MB);

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(response.body()).contains("\"imageId\":\"" + imageId + "\"", "\"width\":40", "\"height\":30").doesNotContain("a.jpg");
        verify(imageService).countUpload("me@test.com");
    }

    @Test
    void 한도를_넘으면_413과_공통_응답이고_횟수에_들어간다() throws Exception {
        // 3MB(파일 한도)를 조금 넘을 때와 4MB(요청 한도)를 훨씬 넘을 때
        for (int size : new int[]{3 * MB + 1, 10 * MB}) {
            HttpResponse<String> response = upload("file", size);

            assertThat(response.statusCode()).isEqualTo(413);
            assertThat(response.body()).contains("\"success\":false", ErrorCode.IMAGE_TOO_LARGE.getErrorCode(), "3MB");
        }
        verify(imageService, times(2)).countUpload("me@test.com");
        verify(imageService, never()).upload(any(), any());
    }

    @Test
    void 횟수를_넘으면_파일을_읽지_않고_429() throws Exception {
        willThrow(new BusinessException(ErrorCode.TOO_MANY_REQUESTS)).given(imageService).countUpload("me@test.com");

        assertThat(upload("file", 10 * MB).statusCode()).isEqualTo(429); // 413이면 파일을 먼저 읽은 것이다
    }

    @Test
    void 파일이_없거나_본문이_깨졌으면_400이고_multipart가_아니면_415() throws Exception {
        assertThat(upload("image", 10).statusCode()).isEqualTo(400);
        assertThat(post("multipart/form-data; boundary=XX", "깨진 본문".getBytes(StandardCharsets.UTF_8)).statusCode()).isEqualTo(400);
        assertThat(post("multipart/form-data", new byte[10]).statusCode()).isEqualTo(400);
        HttpResponse<String> json = post("application/json", "{}".getBytes(StandardCharsets.UTF_8));
        assertThat(json.statusCode()).isEqualTo(415);
        assertThat(json.body()).contains("multipart/form-data");
        verify(imageService, never()).upload(any(), any());
    }
}
