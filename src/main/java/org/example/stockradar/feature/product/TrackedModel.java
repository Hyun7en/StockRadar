package org.example.stockradar.feature.product;

import lombok.Getter;

import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * 추적 중인 그래픽카드 모델 (ADR 0006). 크롤러의 crawlingServer/targets.py와 같은 목록을 유지한다.
 */
@Getter
public enum TrackedModel {
    RTX_3050("rtx3050", "RTX 3050"),
    RTX_5060("rtx5060", "RTX 5060"),
    RTX_5060_TI("rtx5060ti", "RTX 5060 Ti"),
    RTX_5070("rtx5070", "RTX 5070");

    /** URL에 쓰는 이름. 예: /product/gpu/rtx5060ti */
    private final String slug;
    /** 화면에 보이는 이름 */
    private final String displayName;
    /** DB에서 후보를 좁힐 때 쓰는 숫자 부분. 예: "5060" */
    private final String searchToken;
    private final Pattern namePattern;

    TrackedModel(String slug, String displayName) {
        this.slug = slug;
        this.displayName = displayName;
        this.searchToken = displayName.replaceAll("[^0-9]", "");
        this.namePattern = buildPattern(displayName);
    }

    /** 'RTX 5060'이 'RTX 5060 Ti'·'RTX 5060 SUPER'와 섞이지 않도록 정확히 그 모델만 매칭 (crawlingServer/compuzone.py의 model_pattern과 같은 규칙) */
    private static Pattern buildPattern(String displayName) {
        String[] words = displayName.split(" ");
        StringBuilder body = new StringBuilder();
        for (int i = 0; i < words.length; i++) {
            if (i > 0) {
                body.append("\\s*");
            }
            body.append(Pattern.quote(words[i]));
        }
        String suffix = displayName.toLowerCase().endsWith("ti") ? "" : "(?!\\s*Ti\\b)(?!\\s*Super\\b)";
        return Pattern.compile("(?<![0-9A-Za-z])" + body + "(?![0-9])" + suffix, Pattern.CASE_INSENSITIVE);
    }

    public boolean matches(String productName) {
        return productName != null && namePattern.matcher(productName).find();
    }

    public static Optional<TrackedModel> fromDisplayName(String displayName) {
        return Arrays.stream(values()).filter(m -> m.displayName.equals(displayName)).findFirst();
    }

    public static Optional<TrackedModel> fromSlug(String slug) {
        return Arrays.stream(values()).filter(m -> m.slug.equalsIgnoreCase(slug)).findFirst();
    }
}
