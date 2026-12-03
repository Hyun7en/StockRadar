package org.example.stockradar.feature.auth.controller;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

class LegacyAuthPageControllerTest {

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new LegacyAuthPageController("http://front.test")).build();

    @Test
    void 옛_로그인_회원가입_로그아웃_주소는_React로() throws Exception {
        mockMvc.perform(get("/login")).andExpect(redirectedUrl("http://front.test/login"));
        mockMvc.perform(get("/auth/signUp")).andExpect(redirectedUrl("http://front.test/signup"));
        mockMvc.perform(get("/auth/logout")).andExpect(redirectedUrl("http://front.test/logout"));
        mockMvc.perform(get("/profile")).andExpect(redirectedUrl("http://front.test/profile"));
        mockMvc.perform(get("/auth/idInquiry")).andExpect(redirectedUrl("http://front.test/find-id"));
        mockMvc.perform(get("/password/pwInquiry")).andExpect(redirectedUrl("http://front.test/password-reset"));
        mockMvc.perform(get("/password/resetPwForm").param("token", "a b")).andExpect(redirectedUrl("http://front.test/password-reset?token=a+b"));
    }
}
