package org.example.stockradar.feature.product.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.example.stockradar.feature.product.TrackedModel;

/**
 * 비교하고 고르는 단위인 카드(모델 + 메모리 용량). 재고 수와 최저가는 {@link ProductModelDto}와 같은 규칙이다 (#253).
 *
 * @param name 화면 이름. 용량이 둘인 모델만 용량을 붙인다. 예: RTX 5070, RTX 5060 Ti 16GB
 */
public record ModelCardDto(String slug, String name, int memoryGb, int powerWatts, int recommendedPsuWatts,
                           int inStockCount, @Schema(nullable = true) Long lowestPrice) {

    public static ModelCardDto of(TrackedModel model, TrackedModel.Spec spec, int inStockCount, Long lowestPrice) {
        String name = model.getSpecs().size() == 1 ? model.getDisplayName() : model.getDisplayName() + " " + spec.memoryGb() + "GB";
        return new ModelCardDto(model.getSlug(), name, spec.memoryGb(), spec.powerWatts(), spec.recommendedPsuWatts(), inStockCount, lowestPrice);
    }
}
