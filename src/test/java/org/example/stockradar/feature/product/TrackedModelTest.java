package org.example.stockradar.feature.product;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class TrackedModelTest {

    /** 크롤러의 tests/test_models.py도 같은 파일을 읽으므로 한쪽만 고치면 실패한다 (#251) */
    private static final Shared SHARED = new ObjectMapper()
            .readValue(Path.of("crawlingServer/tests/fixtures/model_names.json").toFile(), Shared.class);

    record Shared(List<Model> models, List<Name> names) {
    }

    record Model(String name, List<Integer> memoryGb) {
    }

    /** @param model 맞는 모델. 추적하지 않는 상품이면 null */
    record Name(String name, String model, Integer memoryGb) {
    }

    static List<Name> names() {
        return SHARED.names();
    }

    @Test
    void 추적_모델과_메모리_용량이_크롤러와_같다() {
        assertThat(Arrays.stream(TrackedModel.values()).map(m -> new Model(m.getDisplayName(), m.getMemoryGb())))
                .containsExactlyElementsOf(SHARED.models());
    }

    @ParameterizedTest
    @MethodSource("names")
    void 상품_이름은_한_모델에만_맞는다(Name name) {
        assertThat(Arrays.stream(TrackedModel.values()).filter(m -> m.matches(name.name())).map(TrackedModel::getDisplayName))
                .isEqualTo(name.model() == null ? List.of() : List.of(name.model()));
    }

    @ParameterizedTest
    @MethodSource("names")
    void 메모리_용량이_하나면_그_값이고_둘이면_이름에서_읽는다(Name name) {
        assertThat(TrackedModel.fromProductName(name.name()).map(m -> m.memoryOf(name.name())).orElse(null))
                .isEqualTo(name.memoryGb());
    }

    @Test
    void slug로_모델을_찾고_DB_검색용_숫자_토큰을_만든다() {
        assertThat(TrackedModel.fromSlug("rtx5060ti")).contains(TrackedModel.RTX_5060_TI);
        assertThat(TrackedModel.fromSlug("RTX3050")).contains(TrackedModel.RTX_3050);
        assertThat(TrackedModel.fromSlug("rx9070xt")).contains(TrackedModel.RX_9070_XT);
        assertThat(TrackedModel.fromSlug("rtx4060ti")).isEmpty();
        assertThat(TrackedModel.RTX_5060_TI.getSearchToken()).isEqualTo("5060");
    }
}
