package org.example.stockradar.feature.board.controller;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

class LegacyBoardPageControllerTest {

    private final MockMvc mockMvc =
            MockMvcBuilders.standaloneSetup(new LegacyBoardPageController("http://front.test")).build();

    @Test
    void 옛_목록_주소는_React_목록으로() throws Exception {
        mockMvc.perform(get("/board/list")).andExpect(redirectedUrl("http://front.test/boards"));
    }

    @Test
    void 옛_상세_주소는_React_상세로() throws Exception {
        mockMvc.perform(get("/board/detail").param("boardId", "7")).andExpect(redirectedUrl("http://front.test/boards/7"));
    }
}
