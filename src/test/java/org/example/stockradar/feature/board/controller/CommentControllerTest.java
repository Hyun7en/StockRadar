package org.example.stockradar.feature.board.controller;

import org.example.stockradar.feature.board.dto.CommentResponseDto;
import org.example.stockradar.feature.board.service.CommentService;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CommentControllerTest {

    private final CommentService commentService = mock(CommentService.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new CommentController(commentService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 댓글_조회는_data에_페이지를_담는다() throws Exception {
        given(commentService.getComments(eq(1L), any(), isNull()))
                .willReturn(new PageImpl<>(List.of(CommentResponseDto.builder().commentId(7L).content("hi").build()), PageRequest.of(0, 10), 1));

        mockMvc.perform(get("/api/v1/boards/1/comments"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content[0].commentId").value(7))
                .andExpect(jsonPath("$.data.totalPages").value(1));
    }

    @Test
    void 비로그인_댓글_삭제는_서비스가_댓글을_보고_정한다() throws Exception {
        // 비회원 댓글은 로그인 없이 댓글 비밀번호로 지운다. 회원 댓글이면 서비스가 401을 준다 (#215, GuestPostTest)
        given(commentService.softDeleteComment(any(), isNull())).willReturn(true);

        mockMvc.perform(delete("/api/v1/comments/1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"1234\"}"))
                .andExpect(status().isOk());
        verify(commentService).softDeleteComment(argThat(r -> r.getCommentId() == 1L && "1234".equals(r.getPassword())), isNull());
    }

    @Test
    void 비로그인이면_비회원_정보로_댓글을_달고_요청_IP를_넘긴다() throws Exception {
        given(commentService.insertGuestComment(any(), eq("127.0.0.1"))).willReturn(7L);
        given(commentService.findPage(7L, 10)).willReturn(2);

        mockMvc.perform(post("/api/v1/boards/5/comments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"hi\",\"guestNickname\":\"손님\",\"guestPassword\":\"1234\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.commentId").value(7))
                .andExpect(jsonPath("$.data.page").value(2))
                // 받은 비밀번호를 응답으로 돌려주지 않는다
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("1234"))));
        verify(commentService).insertGuestComment(argThat(r -> r.getBoardId() == 5L && "손님".equals(r.getGuestNickname())), eq("127.0.0.1"));
        verify(commentService, never()).insertComment(any(), any());
    }

    @Test
    void 답글은_부모_번호를_넘기고_부모가_있는_쪽을_준다() throws Exception {
        given(commentService.insertComment(argThat(r -> r.getParentId() == 3L), eq("me"))).willReturn(8L);
        given(commentService.findPage(3L, 10)).willReturn(1);

        mockMvc.perform(post("/api/v1/boards/5/comments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"hi\",\"parentId\":3}")
                        .principal(new UsernamePasswordAuthenticationToken("me", null, List.of())))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.commentId").value(8))
                .andExpect(jsonPath("$.data.page").value(1));
    }

    @Test
    void 비회원_정보도_없는_비로그인_댓글은_401() throws Exception {
        mockMvc.perform(post("/api/v1/boards/5/comments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"hi\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.UNAUTHORIZED.getErrorCode()));
        verify(commentService, never()).insertGuestComment(any(), any());
    }

    @Test
    void 로그인했으면_비회원_정보가_와도_회원_댓글로_단다() throws Exception {
        given(commentService.insertComment(any(), eq("me"))).willReturn(7L);

        mockMvc.perform(post("/api/v1/boards/5/comments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"hi\",\"guestNickname\":\"손님\",\"guestPassword\":\"1234\"}")
                        .principal(new UsernamePasswordAuthenticationToken("me", null, List.of())))
                .andExpect(status().isCreated());
        verify(commentService, never()).insertGuestComment(any(), any());
    }

    @Test
    void 비밀번호가_틀리면_400_PASSWORD_MISMATCH() throws Exception {
        given(commentService.softDeleteComment(any(), eq("me"))).willReturn(false);

        mockMvc.perform(delete("/api/v1/comments/1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"pw\"}")
                        .principal(new UsernamePasswordAuthenticationToken("me", null, List.of())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.PASSWORD_MISMATCH.getErrorCode()));
    }

    @Test
    void 댓글_삭제_성공은_message를_담는다() throws Exception {
        given(commentService.softDeleteComment(any(), eq("me"))).willReturn(true);

        mockMvc.perform(delete("/api/v1/comments/1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"pw\"}")
                        .principal(new UsernamePasswordAuthenticationToken("me", null, List.of())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("댓글 삭제에 성공했습니다."));
    }

    @Test
    void 경로의_ID로_댓글을_등록하고_지운다() throws Exception {
        given(commentService.insertComment(any(), eq("me"))).willReturn(7L);
        given(commentService.softDeleteComment(any(), eq("me"))).willReturn(true);
        UsernamePasswordAuthenticationToken me = new UsernamePasswordAuthenticationToken("me", null, List.of());

        mockMvc.perform(post("/api/v1/boards/5/comments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"hi\"}").principal(me))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.commentId").value(7));
        verify(commentService).insertComment(argThat(r -> r.getBoardId() == 5L), eq("me"));

        mockMvc.perform(delete("/api/v1/comments/9").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"pw\"}").principal(me))
                .andExpect(status().isOk());
        verify(commentService).softDeleteComment(argThat(r -> r.getCommentId() == 9L && "pw".equals(r.getPassword())), eq("me"));
    }

    @Test
    void 로그인하면_조회자_ID를_넘긴다() throws Exception {
        given(commentService.getComments(eq(1L), any(), eq("me")))
                .willReturn(new PageImpl<>(List.of(CommentResponseDto.builder().commentId(7L).mine(true).build()), PageRequest.of(0, 10), 1));

        mockMvc.perform(get("/api/v1/boards/1/comments")
                        .principal(new UsernamePasswordAuthenticationToken("me", null, List.of())))
                .andExpect(jsonPath("$.data.content[0].mine").value(true));
    }

    @Test
    void 빈_댓글은_400() throws Exception {
        mockMvc.perform(post("/api/v1/boards/5/comments").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"  \"}")
                        .principal(new UsernamePasswordAuthenticationToken("me", null, List.of())))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 비밀번호_확인은_맞으면_200이고_틀리면_400() throws Exception {
        given(commentService.checkPassword(9L, "1234", null)).willReturn(true);

        mockMvc.perform(post("/api/v1/comments/9/password-check").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"1234\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/comments/9/password-check").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"9876\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.PASSWORD_MISMATCH.getErrorCode()));
        verify(commentService, never()).softDeleteComment(any(), any());
    }
}
