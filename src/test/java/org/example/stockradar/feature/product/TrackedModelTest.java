package org.example.stockradar.feature.product;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TrackedModelTest {

    @Test
    void 정확히_그_모델만_매칭하고_Ti와_Super는_구분한다() {
        assertThat(TrackedModel.RTX_5060.matches("[MSI] 지포스 RTX 5060 벤투스 2X OC D7 8GB")).isTrue();
        assertThat(TrackedModel.RTX_5060.matches("지포스 RTX5060 8GB")).isTrue();
        assertThat(TrackedModel.RTX_5060.matches("[MSI] 지포스 RTX 5060 Ti 벤투스 2X OC D7 8GB")).isFalse();
        assertThat(TrackedModel.RTX_5060.matches("지포스 RTX 5060 SUPER")).isFalse();
        assertThat(TrackedModel.RTX_5060.matches("지포스 RTX 50600")).isFalse();
        assertThat(TrackedModel.RTX_5060_TI.matches("[ZOTAC] GAMING 지포스 RTX 5060Ti Twin Edge")).isTrue();
        assertThat(TrackedModel.RTX_5070.matches("지포스 RTX 5070 Ti 16GB")).isFalse();
    }

    @Test
    void slug로_모델을_찾고_DB_검색용_숫자_토큰을_만든다() {
        assertThat(TrackedModel.fromSlug("rtx5060ti")).contains(TrackedModel.RTX_5060_TI);
        assertThat(TrackedModel.fromSlug("RTX3050")).contains(TrackedModel.RTX_3050);
        assertThat(TrackedModel.fromSlug("rtx4060ti")).isEmpty();
        assertThat(TrackedModel.RTX_5060_TI.getSearchToken()).isEqualTo("5060");
    }
}
