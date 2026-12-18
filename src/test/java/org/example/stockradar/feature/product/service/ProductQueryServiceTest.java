package org.example.stockradar.feature.product.service;

import org.example.stockradar.feature.product.repository.ProductStoreRepository;
import org.example.stockradar.feature.product.TrackedModel;
import org.example.stockradar.feature.product.dto.ProductResponseDto;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

class ProductQueryServiceTest {

    private final ProductStoreRepository repository = mock(ProductStoreRepository.class);
    private final ProductQueryService service = new ProductQueryService(repository);

    private static ProductResponseDto dto(long id, String name, int availability, Long price) {
        return new ProductResponseDto(id, id, name, availability, price, LocalDateTime.now(), "https://x/" + id, "컴퓨존");
    }

    @Test
    void 그_모델만_골라_재고있는_상품부터_가격순으로_정렬한다() {
        given(repository.findDtosByProductNameContaining("5060")).willReturn(List.of(
                dto(1, "지포스 RTX 5060 A", 0, null),         // 품절
                dto(2, "지포스 RTX 5060 Ti B", 1, 600_000L),  // 다른 모델 (Ti)
                dto(3, "지포스 RTX 5060 C", 1, 720_000L),
                dto(4, "지포스 RTX 5060 D", 1, 690_000L)));

        List<ProductResponseDto> result = service.findByModel(TrackedModel.RTX_5060);

        assertThat(result).extracting(ProductResponseDto::getProductStoreId).containsExactly(4L, 3L, 1L);
    }
}
