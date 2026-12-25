package org.example.stockradar.feature.product;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 추적 중인 그래픽카드 모델과 메모리 용량. 화면에도 이 순서로 나온다 (ADR 0026).
 * 크롤러의 crawlingServer/targets.py와 이름, 순서가 같아야 한다. TrackedModelTest가 양쪽이 함께 쓰는 목록으로 확인한다.
 * 전력과 권장 파워는 제조사의 기준 모델 값이다:
 * https://www.nvidia.com/en-us/geforce/graphics-cards/compare/ , https://www.amd.com/en/products/graphics/desktops/radeon.html
 */
@Getter
public enum TrackedModel {
    RTX_5090("rtx5090", "RTX 5090", new Spec(32, 575, 1000)),
    RTX_5080("rtx5080", "RTX 5080", new Spec(16, 360, 850)),
    RTX_5070_TI("rtx5070ti", "RTX 5070 Ti", new Spec(16, 300, 750)),
    RTX_5070("rtx5070", "RTX 5070", new Spec(12, 250, 650)),
    RTX_5060_TI("rtx5060ti", "RTX 5060 Ti", new Spec(8, 180, 600), new Spec(16, 180, 600)),
    RTX_5060("rtx5060", "RTX 5060", new Spec(8, 145, 550)),
    RTX_5050("rtx5050", "RTX 5050", new Spec(8, 130, 550)),
    RTX_3050("rtx3050", "RTX 3050", new Spec(6, 70, 300), new Spec(8, 130, 550)),
    RX_9070_XT("rx9070xt", "RX 9070 XT", new Spec(16, 304, 750)),
    RX_9070("rx9070", "RX 9070", new Spec(16, 220, 650)),
    RX_9060_XT("rx9060xt", "RX 9060 XT", new Spec(8, 150, 450), new Spec(16, 160, 450)),
    RX_7600("rx7600", "RX 7600", new Spec(8, 165, 550));

    /** 상품 이름의 "16GB", "16G", "8 GB". "28Gbps", "GDDR7", "D6 G"는 용량이 아니다 */
    private static final Pattern MEMORY = Pattern.compile("(?<![0-9D])([0-9]+)\\s*GB?(?![A-Za-z])", Pattern.CASE_INSENSITIVE);

    /** URL에 쓰는 이름. 예: /product/gpu/rtx5060ti */
    private final String slug;
    /** 화면에 보이는 이름 */
    private final String displayName;
    /** DB에서 후보를 좁힐 때 쓰는 숫자 부분. 예: "5060" */
    private final String searchToken;
    /** 메모리 용량별 사양. 대부분 하나다 */
    private final List<Spec> specs;
    /** 이 모델로 나온 메모리 용량(GB) */
    private final List<Integer> memoryGb;
    private final Pattern namePattern;

    /**
     * @param powerWatts          카드가 쓰는 전력(W)
     * @param recommendedPsuWatts 권장 파워 용량(W)
     */
    public record Spec(int memoryGb, int powerWatts, int recommendedPsuWatts) {
    }

    TrackedModel(String slug, String displayName, Spec... specs) {
        this.slug = slug;
        this.displayName = displayName;
        this.searchToken = displayName.replaceAll("[^0-9]", "");
        this.specs = List.of(specs);
        this.memoryGb = this.specs.stream().map(Spec::memoryGb).toList();
        this.namePattern = buildPattern(displayName);
    }

    /**
     * 'RX 9070'이 'RX 9070 XT'·'RX 9070 GRE'와 섞이지 않도록 정확히 그 모델만 매칭 (crawlingServer/compuzone.py의 model_pattern과 같은 규칙).
     * 'Ti벤투스', 'Ti16GB'처럼 붙여 쓴 이름도 끊을 수 있게 \\b 대신 영문자가 이어지는지만 본다.
     */
    private static Pattern buildPattern(String displayName) {
        String body = Arrays.stream(displayName.split(" ")).map(Pattern::quote).collect(Collectors.joining("\\s*"));
        String end = Character.isDigit(displayName.charAt(displayName.length() - 1)) ? "(?![0-9])" : "(?![A-Za-z])";
        return Pattern.compile("(?<![0-9A-Za-z])" + body + end + "(?!\\s*(?:Ti|Super|XTX|XT|GRE)(?![A-Za-z]))", Pattern.CASE_INSENSITIVE);
    }

    public boolean matches(String productName) {
        return productName != null && namePattern.matcher(productName).find();
    }

    /** 상품의 메모리 용량(GB). 용량이 둘인 모델은 상품 이름에서 읽고, 이름으로 하나를 고를 수 없으면 null */
    public Integer memoryOf(String productName) {
        if (memoryGb.size() == 1) {
            return memoryGb.get(0);
        }
        List<Integer> found = MEMORY.matcher(productName).results().map(match -> match.group(1))
                .flatMap(gb -> memoryGb.stream().filter(own -> own.toString().equals(gb)))
                .distinct().toList();
        return found.size() == 1 ? found.get(0) : null;
    }

    public static Optional<TrackedModel> fromProductName(String productName) {
        return Arrays.stream(values()).filter(m -> m.matches(productName)).findFirst();
    }

    public static Optional<TrackedModel> fromDisplayName(String displayName) {
        return Arrays.stream(values()).filter(m -> m.displayName.equals(displayName)).findFirst();
    }

    public static Optional<TrackedModel> fromSlug(String slug) {
        return Arrays.stream(values()).filter(m -> m.slug.equalsIgnoreCase(slug)).findFirst();
    }
}
