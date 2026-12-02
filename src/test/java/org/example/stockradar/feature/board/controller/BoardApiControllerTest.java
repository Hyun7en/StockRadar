package org.example.stockradar.feature.board.controller;

import org.example.stockradar.feature.board.service.BoardService;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BoardApiControllerTest {

    private final BoardService boardService = mock(BoardService.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new BoardApiController(boardService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 경로의_게시글_ID와_비밀번호로_지운다() throws Exception {
        given(boardService.deleteBoard(3L, "pw", "me")).willReturn(true);

        mockMvc.perform(delete("/api/v1/boards/3").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"pw\"}")
                        .principal(new UsernamePasswordAuthenticationToken("me", null, List.of())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.redirectUrl").value("/board/list"));
    }

    @Test
    void 비밀번호가_틀리면_400() throws Exception {
        mockMvc.perform(delete("/api/v1/boards/3").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"wrong\"}")
                        .principal(new UsernamePasswordAuthenticationToken("me", null, List.of())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.PASSWORD_MISMATCH.getErrorCode()));
    }
}
