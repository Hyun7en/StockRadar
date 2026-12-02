package org.example.stockradar.feature.product.dto;

import org.example.stockradar.feature.product.TrackedModel;

/** 추적 중인 모델 (화면의 모델 목록·탭) */
public record ProductModelDto(String slug, String displayName) {

    public static ProductModelDto from(TrackedModel model) {
        return new ProductModelDto(model.getSlug(), model.getDisplayName());
    }
}
