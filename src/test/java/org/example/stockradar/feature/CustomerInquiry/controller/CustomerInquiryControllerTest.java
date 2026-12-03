package org.example.stockradar.feature.CustomerInquiry.controller;

import org.example.stockradar.feature.CustomerInquiry.dto.CustomerInquiryResponseDto;
import org.example.stockradar.feature.CustomerInquiry.service.CustomerInquiryService;
import org.example.stockradar.global.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CustomerInquiryControllerTest {

    private final CustomerInquiryService service = mock(CustomerInquiryService.class);
    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new CustomerInquiryController(service))
            .setControllerAdvice(new GlobalExceptionHandler()).build();
    private final UsernamePasswordAuthenticationToken me = new UsernamePasswordAuthenticationToken("me@test.com", null, List.of());

    @Test
    void 접수하면_201과_문의_번호() throws Exception {
        given(service.saveCustomerInquiry(any(), eq("me@test.com"))).willReturn(new CustomerInquiryResponseDto(12L));

        mockMvc.perform(post("/api/v1/inquiries").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"배송\",\"category\":2,\"content\":\"언제 와요?\"}").principal(me))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.inquiryId").value(12));
        verify(service).saveCustomerInquiry(argThat(r -> r.getCategory() == 2 && "배송".equals(r.getTitle())), eq("me@test.com"));
    }

    @Test
    void 카테고리가_범위_밖이면_400() throws Exception {
        mockMvc.perform(post("/api/v1/inquiries").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"배송\",\"category\":9,\"content\":\"언제 와요?\"}").principal(me))
                .andExpect(status().isBadRequest());
        verify(service, never()).saveCustomerInquiry(any(), any());
    }

    @Test
    void 내용이_255자를_넘으면_400() throws Exception {
        String content = "가".repeat(256);
        mockMvc.perform(post("/api/v1/inquiries").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"배송\",\"category\":1,\"content\":\"" + content + "\"}").principal(me))
                .andExpect(status().isBadRequest());
    }

    @Test
    void 옛_주소는_React로() throws Exception {
        MockMvc legacy = MockMvcBuilders.standaloneSetup(new LegacyInquiryPageController("http://front.test")).build();
        legacy.perform(get("/customerInquiry/customerInquiry")).andExpect(redirectedUrl("http://front.test/inquiry"));
        legacy.perform(get("/customerInquiryprocessing/customerInquiryprocessing")).andExpect(redirectedUrl("http://front.test/admin/inquiries"));
        legacy.perform(get("/customerInquiryprocessing/detail/5")).andExpect(redirectedUrl("http://front.test/admin/inquiries/5"));
    }
}
