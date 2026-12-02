package org.example.stockradar.feature.notification.controller;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;

class LegacyWishlistPageControllerTest {

    @Test
    void 옛_관심상품_주소는_React로() throws Exception {
        MockMvcBuilders.standaloneSetup(new LegacyWishlistPageController("http://front.test")).build()
                .perform(get("/notification/wishlist"))
                .andExpect(redirectedUrl("http://front.test/wishlist"));
    }
}
