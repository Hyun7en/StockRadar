package org.example.stockradar.feature.demo;

import org.example.stockradar.feature.auth.service.AuthService;
import org.example.stockradar.feature.auth.session.AuthCookieManager;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class DemoLoginControllerTest {

    private final DemoAccountService service = mock(DemoAccountService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new DemoLoginController(service, new AuthCookieManager(true))).build();

    @Test
    void 브라우저를_닫으면_지워지는_로그인_쿠키와_회원_요약을_준다() throws Exception {
        given(service.login("127.0.0.1")).willReturn(new AuthService.LoginResult("demo_0123456789ab", "MEMBER", "s1"));

        mockMvc.perform(post("/api/v1/auth/demo-login"))
                .andExpect(status().isOk())
                .andExpect(cookie().value("SESSION_ID", "s1"))
                .andExpect(cookie().maxAge("SESSION_ID", -1))
                .andExpect(jsonPath("$.data.memberId").value("demo_0123456789ab"))
                .andExpect(jsonPath("$.data.role").value("MEMBER"));
    }
}
