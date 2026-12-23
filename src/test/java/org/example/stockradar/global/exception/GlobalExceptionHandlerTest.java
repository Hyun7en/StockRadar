package org.example.stockradar.global.exception;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GlobalExceptionHandlerTest {

    @RestController
    static class TestController {
        @GetMapping("/business")
        void business() {
            throw new BusinessException(ErrorCode.BOARD_NOT_FOUND);
        }

        @GetMapping("/business-custom-message")
        void businessCustomMessage() {
            throw new BusinessException(ErrorCode.NOT_AUTHOR, "작성자만 삭제할 수 있습니다.");
        }

        @GetMapping("/unexpected")
        void unexpected() {
            throw new IllegalStateException("내부 정보가 담긴 메시지");
        }

        @PostMapping("/validate")
        void validate(@Valid @RequestBody Body body) {
        }

        @GetMapping("/items/{id}")
        void item(@PathVariable Long id) {
        }
    }

    record Body(@NotBlank String title) {
    }

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new TestController())
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 지원하지_않는_메서드는_405와_허용하는_메서드() throws Exception {
        mockMvc.perform(post("/items/1"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", "GET"))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.METHOD_NOT_ALLOWED.getErrorCode()));
    }

    @Test
    void JSON이_아닌_본문은_415() throws Exception {
        mockMvc.perform(post("/validate").contentType(MediaType.TEXT_PLAIN).content("x"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.UNSUPPORTED_MEDIA_TYPE.getErrorCode()));
    }

    @Test
    void BusinessException은_ErrorCode의_상태와_코드로_응답한다() throws Exception {
        mockMvc.perform(get("/business"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").value(nullValue()))
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.BOARD_NOT_FOUND.getErrorCode()))
                .andExpect(jsonPath("$.message").value(ErrorCode.BOARD_NOT_FOUND.getDescription()));
    }

    @Test
    void BusinessException에_지정한_메시지가_그대로_내려간다() throws Exception {
        mockMvc.perform(get("/business-custom-message"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.NOT_AUTHOR.getErrorCode()))
                .andExpect(jsonPath("$.message").value("작성자만 삭제할 수 있습니다."));
    }

    @Test
    void 검증_실패는_400과_필드_메시지() throws Exception {
        mockMvc.perform(post("/validate").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INVALID_INPUT.getErrorCode()))
                .andExpect(jsonPath("$.message").value(containsString("title")));
    }

    @Test
    void JSON_형식이_잘못되면_500이_아니라_400() throws Exception {
        mockMvc.perform(post("/validate").contentType(MediaType.APPLICATION_JSON).content("{\"title\":"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INVALID_INPUT.getErrorCode()));
    }

    @Test
    void 경로변수_타입이_틀리면_500이_아니라_400() throws Exception {
        mockMvc.perform(get("/items/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INVALID_INPUT.getErrorCode()));
    }

    @Test
    void 없는_경로는_500이_아니라_404() throws Exception {
        mockMvc.perform(get("/no-such-page"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.RESOURCE_NOT_FOUND.getErrorCode()));
    }

    @Test
    void 예상하지_못한_예외는_500이고_내부_메시지를_노출하지_않는다() throws Exception {
        mockMvc.perform(get("/unexpected"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INTERNAL_SERVER_ERROR.getErrorCode()))
                .andExpect(jsonPath("$.message").value("예기치 못한 서버 오류가 발생했습니다."));
    }
}
