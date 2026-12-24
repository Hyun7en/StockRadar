package org.example.stockradar.feature.notification.controller;

import org.example.stockradar.feature.auth.repository.MemberRepository;
import org.example.stockradar.feature.notification.dto.NotificationSettingsDto;
import org.example.stockradar.feature.notification.dto.TrackedProductDto;
import org.example.stockradar.feature.notification.service.InterestProductService;
import org.example.stockradar.feature.notification.service.NotificationService;
import org.example.stockradar.feature.notification.service.NotificationSettingService;
import org.example.stockradar.global.exception.ErrorCode;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationControllerTest {

    private final NotificationSettingService notificationSettingService = mock(NotificationSettingService.class);
    private final NotificationService notificationService = mock(NotificationService.class);
    private final InterestProductService interestProductService = mock(InterestProductService.class);
    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final UsernamePasswordAuthenticationToken me = new UsernamePasswordAuthenticationToken("me", null, List.of());
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new NotificationController(
                        notificationService, notificationSettingService, interestProductService, memberRepository))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void 알림설정_조회는_data에_설정을_담는다() throws Exception {
        NotificationSettingsDto settings = new NotificationSettingsDto();
        given(notificationSettingService.getNotificationSettings("me")).willReturn(settings);

        mockMvc.perform(get("/api/v1/members/me/notification-settings")
                        .principal(new UsernamePasswordAuthenticationToken("me", null, List.of())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data").exists());
    }

    @Test
    void 비로그인_관심상품_조회는_401() throws Exception {
        mockMvc.perform(get("/api/v1/members/me/interests"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.UNAUTHORIZED.getErrorCode()));
    }

    @Test
    void 관심상품_등록은_201() throws Exception {
        mockMvc.perform(post("/api/v1/members/me/interests").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productStoreId\":7}").principal(me))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true));
        verify(interestProductService).registerInterestProduct(argThat(r -> r.getProductStoreId() == 7L), any());
    }

    @Test
    void 관심상품_등록에_목표가를_함께_보낼_수_있고_0원_이하면_400() throws Exception {
        mockMvc.perform(post("/api/v1/members/me/interests").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productStoreId\":7,\"targetPrice\":850000}").principal(me))
                .andExpect(status().isCreated());
        verify(interestProductService).registerInterestProduct(argThat(r -> r.getTargetPrice() == 850_000L), any());

        mockMvc.perform(post("/api/v1/members/me/interests").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"productStoreId\":7,\"targetPrice\":0}").principal(me))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("1원 이상")));
    }

    @Test
    void 관심상품_등록에_판매처_상품_ID가_없으면_400() throws Exception {
        mockMvc.perform(post("/api/v1/members/me/interests").contentType(MediaType.APPLICATION_JSON)
                        .content("{}").principal(me))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value(ErrorCode.INVALID_INPUT.getErrorCode()));
        verifyNoInteractions(interestProductService);
    }

    @Test
    void 관심상품_목록의_음수_페이지는_첫_페이지() throws Exception {
        given(interestProductService.getInterestProductsByMemberId(eq("me"), any())).willReturn(Page.empty());

        mockMvc.perform(get("/api/v1/members/me/interests").param("page", "-1").principal(me))
                .andExpect(status().isOk());
        verify(interestProductService).getInterestProductsByMemberId(eq("me"), argThat(p -> p.getPageNumber() == 0));
    }

    @Test
    void 알림_받는_상품은_번호와_목표가만_준다() throws Exception {
        given(interestProductService.getTrackedProducts("me")).willReturn(List.of(new TrackedProductDto(7L, 850_000L), new TrackedProductDto(8L, null)));

        mockMvc.perform(get("/api/v1/members/me/interests/summary").principal(me))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].productStoreId").value(7))
                .andExpect(jsonPath("$.data[0].targetPrice").value(850000))
                .andExpect(jsonPath("$.data[1].targetPrice").value(org.hamcrest.Matchers.nullValue()));
        mockMvc.perform(get("/api/v1/members/me/interests/summary")).andExpect(status().isUnauthorized());
    }

    @Test
    void 관심상품_삭제는_경로의_판매처_상품_ID로_지운다() throws Exception {
        mockMvc.perform(delete("/api/v1/members/me/interests/7").principal(me))
                .andExpect(status().isOk());
        verify(interestProductService).deleteInterestProduct(7L, "me");
    }

    @Test
    void 목표가는_PUT으로_정하고_null이면_끈다() throws Exception {
        mockMvc.perform(put("/api/v1/members/me/interests/7/target-price").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetPrice\":850000}").principal(me))
                .andExpect(status().isOk());
        verify(interestProductService).changeTargetPrice(7L, "me", 850_000L);

        mockMvc.perform(put("/api/v1/members/me/interests/7/target-price").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetPrice\":null}").principal(me))
                .andExpect(status().isOk());
        verify(interestProductService).changeTargetPrice(7L, "me", null);
    }

    @Test
    void 목표가가_0원_이하면_400() throws Exception {
        mockMvc.perform(put("/api/v1/members/me/interests/7/target-price").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"targetPrice\":0}").principal(me))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("1원 이상")));
    }

    @Test
    void 알림설정_저장은_PUT() throws Exception {
        mockMvc.perform(put("/api/v1/members/me/notification-settings").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"emailNotification\":true,\"smsNotification\":false,\"discordNotification\":false}").principal(me))
                .andExpect(status().isOk());
        verify(notificationSettingService).updateSettings(eq("me"), any());
    }
}
