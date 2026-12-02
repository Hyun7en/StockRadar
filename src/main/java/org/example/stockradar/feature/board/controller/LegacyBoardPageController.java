package org.example.stockradar.feature.board.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 옛 게시판 주소를 React 화면으로 넘긴다.
 * 남은 Thymeleaf 메뉴가 목록 주소를 가리키므로 Thymeleaf를 지울 때(#68) 같이 지운다.
 */
@Controller
public class LegacyBoardPageController {

    private final String frontendUrl;

    public LegacyBoardPageController(@Value("${app.frontend-url}") String frontendUrl) {
        this.frontendUrl = frontendUrl;
    }

    @GetMapping("/board/list")
    public String list() {
        return "redirect:" + frontendUrl + "/boards";
    }

    @GetMapping("/board/detail")
    public String detail(@RequestParam Long boardId) {
        return "redirect:" + frontendUrl + "/boards/" + boardId;
    }
}
