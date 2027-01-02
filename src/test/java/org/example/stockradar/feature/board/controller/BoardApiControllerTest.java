package org.example.stockradar.feature.board.controller;

import org.example.stockradar.feature.board.dto.BoardLikeDto;
import org.example.stockradar.feature.board.dto.BoardResponseDto;
import org.example.stockradar.feature.board.dto.TalkedModelDto;
import org.example.stockradar.feature.board.entity.Board;
import org.example.stockradar.feature.board.entity.BoardCategory;
import org.example.stockradar.feature.board.service.BoardLikeService;
import org.example.stockradar.feature.board.service.BoardService;
import org.example.stockradar.global.exception.BusinessException;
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

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class BoardApiControllerTest {

    private final BoardService boardService = mock(BoardService.class);
    private final BoardLikeService boardLikeService = mock(BoardLikeService.class);
    private final UsernamePasswordAuthenticationToken me = new UsernamePasswordAuthenticationToken("me@test.com", null, List.of());
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new BoardApiController(boardService, boardLikeService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    private BoardResponseDto boardBy(String authorId) {
        return new BoardResponseDto(3L, "제목", "내용", 5L, 1L, LocalDateTime.now(), null, 1L, authorId, "작성자");
    }

    @Test
    void 조건이_없으면_전체_목록() throws Exception {
        given(boardService.findBoards(null, null, null, PageRequest.of(1, 10)))
                .willReturn(new PageImpl<>(List.of(boardBy("a@test.com")), PageRequest.of(1, 10), 11));

        mockMvc.perform(get("/api/v1/boards").param("page", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].boardTitle").value("제목"))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                // 화면이 쓰는 필드만 고정된 모양으로 (#127): PageImpl을 그대로 내보내지 않는다
                .andExpect(jsonPath("$.data.number").value(1))
                .andExpect(jsonPath("$.data.size").value(10))
                .andExpect(jsonPath("$.data.totalElements").value(11))
                .andExpect(jsonPath("$.data.first").value(false))
                .andExpect(jsonPath("$.data.last").value(true))
                .andExpect(jsonPath("$.data.pageable").doesNotExist())
                .andExpect(jsonPath("$.data.sort").doesNotExist());
    }

    @Test
    void 말머리와_모델과_검색어를_함께_넘긴다() throws Exception {
        given(boardService.findBoards(BoardCategory.QUESTION, "rtx5070", "그래픽", PageRequest.of(0, 10)))
                .willReturn(new PageImpl<>(List.of(boardBy("a@test.com")), PageRequest.of(0, 10), 1));

        mockMvc.perform(get("/api/v1/boards").param("category", "QUESTION").param("model", "rtx5070").param("keyword", " 그래픽 "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].category").value("FREE"));
    }

    @Test
    void 없는_말머리로_조회하면_400() throws Exception {
        mockMvc.perform(get("/api/v1/boards").param("category", "NOTICE"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INVALID_INPUT.getErrorCode()));
    }

    @Test
    void 말머리가_없거나_모르는_값이면_쓰지_않고_400() throws Exception {
        for (String body : new String[]{
                "{\"boardTitle\":\"제목\",\"content\":\"내용\"}",
                "{\"boardTitle\":\"제목\",\"content\":\"내용\",\"category\":\"NOTICE\"}"}) {
            mockMvc.perform(post("/api/v1/boards").contentType(MediaType.APPLICATION_JSON).content(body).principal(me))
                    .andExpect(status().isBadRequest());
        }
        verify(boardService, never()).saveBoard(any(), any());
    }

    @Test
    void 상세는_작성자_이메일_대신_mine을_준다() throws Exception {
        given(boardService.findBoardResponseDtoByBoardId(3L)).willReturn(boardBy("me@test.com"));

        mockMvc.perform(get("/api/v1/boards/3").principal(me))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mine").value(true))
                .andExpect(jsonPath("$.data.nickname").value("작성자"))
                .andExpect(jsonPath("$.data.memberId").doesNotExist())
                .andExpect(jsonPath("$.data.memberCode").doesNotExist());
    }

    @Test
    void 상세는_내가_추천했는지_주고_추천과_취소는_바뀐_수를_준다() throws Exception {
        given(boardService.findBoardResponseDtoByBoardId(3L)).willAnswer(inv -> boardBy("a@test.com"));
        given(boardLikeService.isLiked(3L, "me@test.com")).willReturn(true);
        given(boardLikeService.like(3L, "me@test.com")).willReturn(new BoardLikeDto(8, true));
        given(boardLikeService.unlike(3L, "me@test.com")).willReturn(new BoardLikeDto(7, false));

        mockMvc.perform(get("/api/v1/boards/3").principal(me)).andExpect(jsonPath("$.data.liked").value(true));
        mockMvc.perform(get("/api/v1/boards/3")).andExpect(jsonPath("$.data.liked").value(false));
        mockMvc.perform(put("/api/v1/boards/3/like").principal(me))
                .andExpect(jsonPath("$.data.likeCount").value(8)).andExpect(jsonPath("$.data.liked").value(true));
        mockMvc.perform(delete("/api/v1/boards/3/like").principal(me))
                .andExpect(jsonPath("$.data.likeCount").value(7)).andExpect(jsonPath("$.data.liked").value(false));
    }

    @Test
    void 인기글은_글_번호로_읽히지_않는다() throws Exception {
        given(boardService.findPopular()).willReturn(List.of(boardBy("a@test.com")));

        mockMvc.perform(get("/api/v1/boards/popular"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].boardTitle").value("제목"))
                .andExpect(jsonPath("$.data[0].memberId").doesNotExist());
    }

    @Test
    void 많이_이야기하는_모델도_글_번호로_읽히지_않는다() throws Exception {
        given(boardService.findTalkedModels()).willReturn(List.of(new TalkedModelDto("rtx5070ti", "RTX 5070 Ti", 6)));

        mockMvc.perform(get("/api/v1/boards/models"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].model").value("rtx5070ti"))
                .andExpect(jsonPath("$.data[0].displayName").value("RTX 5070 Ti"))
                .andExpect(jsonPath("$.data[0].boardCount").value(6));
    }

    @Test
    void 비로그인_상세는_mine이_false() throws Exception {
        given(boardService.findBoardResponseDtoByBoardId(3L)).willReturn(boardBy("me@test.com"));

        mockMvc.perform(get("/api/v1/boards/3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mine").value(false));
    }

    @Test
    void 작성하면_201과_새_게시글_ID() throws Exception {
        given(boardService.saveBoard(any(), eq("me@test.com"))).willReturn(Board.builder().boardId(9L).build());

        mockMvc.perform(post("/api/v1/boards").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardTitle\":\"제목\",\"category\":\"FREE\",\"content\":\"내용\"}").principal(me))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.boardId").value(9));
        verify(boardService).saveBoard(argThat(r -> "제목".equals(r.boardTitle()) && "내용".equals(r.content())), eq("me@test.com"));
    }

    @Test
    void 제목이_비면_400() throws Exception {
        mockMvc.perform(post("/api/v1/boards").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardTitle\":\" \",\"category\":\"FREE\",\"content\":\"내용\"}").principal(me))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
        verify(boardService, never()).saveBoard(any(), any());
    }

    @Test
    void 본문이_10000자를_넘으면_저장하지_않고_400() throws Exception {
        String body = "{\"boardTitle\":\"제목\",\"category\":\"FREE\",\"content\":\"%s\"}";

        mockMvc.perform(post("/api/v1/boards").contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted("가".repeat(10_001))).principal(me))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/boards/3").contentType(MediaType.APPLICATION_JSON)
                        .content(body.formatted("가".repeat(10_001))).principal(me))
                .andExpect(status().isBadRequest());
        verify(boardService, never()).saveBoard(any(), any());
        verify(boardService, never()).updateBoard(any(), any(), any());
    }

    @Test
    void 비로그인_작성은_401() throws Exception {
        mockMvc.perform(post("/api/v1/boards").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardTitle\":\"제목\",\"category\":\"FREE\",\"content\":\"내용\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.UNAUTHORIZED.getErrorCode()));
    }

    @Test
    void 비로그인이면_비회원_정보로_작성하고_요청_IP를_넘긴다() throws Exception {
        given(boardService.saveGuestBoard(any(), eq("127.0.0.1"))).willReturn(Board.builder().boardId(9L).build());

        mockMvc.perform(post("/api/v1/boards").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardTitle\":\"제목\",\"category\":\"FREE\",\"content\":\"내용\",\"guestNickname\":\"손님\",\"guestPassword\":\"1234\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.boardId").value(9));
        verify(boardService).saveGuestBoard(argThat(r -> "손님".equals(r.guestNickname()) && "1234".equals(r.guestPassword())), eq("127.0.0.1"));
        verify(boardService, never()).saveBoard(any(), any());
    }

    @Test
    void 로그인했으면_비회원_정보가_와도_회원_글로_쓴다() throws Exception {
        given(boardService.saveBoard(any(), eq("me@test.com"))).willReturn(Board.builder().boardId(9L).build());

        mockMvc.perform(post("/api/v1/boards").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardTitle\":\"제목\",\"category\":\"FREE\",\"content\":\"내용\",\"guestNickname\":\"손님\",\"guestPassword\":\"1234\"}")
                        .principal(me))
                .andExpect(status().isCreated());
        verify(boardService, never()).saveGuestBoard(any(), any());
    }

    @Test
    void 비로그인_수정과_삭제는_서비스가_대상_글을_보고_정한다() throws Exception {
        // 비회원 글은 글 비밀번호로, 회원 글이면 서비스가 401을 준다 (#215, GuestPostTest)
        given(boardService.findBoard(3L)).willReturn(boardBy(null));

        mockMvc.perform(put("/api/v1/boards/3").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardTitle\":\"새 제목\",\"category\":\"FREE\",\"content\":\"새 내용\",\"guestPassword\":\"1234\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mine").value(false));
        verify(boardService).updateBoard(eq(3L), argThat(r -> "1234".equals(r.guestPassword())), isNull());
        mockMvc.perform(delete("/api/v1/boards/3").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"1234\"}"))
                .andExpect(status().isOk());
        verify(boardService).deleteBoard(3L, "1234", null);
    }

    @Test
    void 수정하면_수정된_게시글을_돌려준다() throws Exception {
        given(boardService.findBoard(3L)).willReturn(boardBy("me@test.com"));

        mockMvc.perform(put("/api/v1/boards/3").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"boardTitle\":\"새 제목\",\"category\":\"FREE\",\"content\":\"새 내용\"}").principal(me))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.boardId").value(3))
                .andExpect(jsonPath("$.data.mine").value(true));
        verify(boardService).updateBoard(eq(3L), argThat(r -> "새 제목".equals(r.boardTitle())), eq("me@test.com"));
    }

    @Test
    void 경로의_게시글_ID와_비밀번호로_지운다() throws Exception {
        mockMvc.perform(delete("/api/v1/boards/3").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"pw\"}").principal(me))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("게시글이 삭제되었습니다."));
        verify(boardService).deleteBoard(3L, "pw", "me@test.com");
    }

    @Test
    void 비밀번호가_틀리면_400() throws Exception {
        willThrow(new BusinessException(ErrorCode.PASSWORD_MISMATCH)).given(boardService).deleteBoard(3L, "wrong", "me@test.com");

        mockMvc.perform(delete("/api/v1/boards/3").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"password\":\"wrong\"}").principal(me))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.PASSWORD_MISMATCH.getErrorCode()));
    }

    @Test
    void 비밀번호_확인은_맞으면_200이고_틀리면_400이며_비밀번호를_돌려주지_않는다() throws Exception {
        given(boardService.checkPassword(3L, "1234", null)).willReturn(true);

        mockMvc.perform(post("/api/v1/boards/3/password-check").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"1234\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string(not(containsString("1234"))));
        mockMvc.perform(post("/api/v1/boards/3/password-check").contentType(MediaType.APPLICATION_JSON).content("{\"password\":\"9876\"}").principal(me))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.PASSWORD_MISMATCH.getErrorCode()))
                .andExpect(content().string(not(containsString("9876"))));
        verify(boardService).checkPassword(3L, "9876", "me@test.com");
    }

    @Test
    void 사진이_5장이거나_겹치거나_번호가_아니면_쓰지_않고_400() throws Exception {
        String a = "\"" + UUID.randomUUID() + "\"";
        String five = IntStream.range(0, 5).mapToObj(i -> "\"" + UUID.randomUUID() + "\"").collect(Collectors.joining(","));
        for (String images : new String[]{five, a + "," + a, "null", "\"../../a\""}) {
            String body = "{\"boardTitle\":\"제목\",\"content\":\"내용\",\"category\":\"FREE\",\"imageIds\":[" + images + "]}";
            mockMvc.perform(post("/api/v1/boards").contentType(MediaType.APPLICATION_JSON).content(body).principal(me))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(put("/api/v1/boards/3").contentType(MediaType.APPLICATION_JSON).content(body).principal(me))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(boardService);
    }
}
