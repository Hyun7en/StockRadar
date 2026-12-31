package org.example.stockradar.feature.news.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.example.stockradar.feature.news.entity.NewsCategory;

import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/** 뉴스 올리기와 고치기 (#271, #359). 앞뒤 공백은 지우고 본다 */
public record NewsRequestDto(
        /* 화면에서 링크가 되므로 javascript: 같은 주소를 막는다. 서버는 이 주소에 접속하지 않는다 */
        @NotBlank(message = "기사 주소를 넣어 주세요.") @Size(max = 500, message = "기사 주소는 500자까지 쓸 수 있습니다.")
        @Pattern(regexp = "(?i)https?://[^\\s/?#]\\S*", message = "기사 주소는 http://나 https://로 시작해야 합니다.") String url,
        @NotBlank(message = "제목을 넣어 주세요.") @Size(max = 100, message = "제목은 100자까지 쓸 수 있습니다.") String title,
        @NotBlank(message = "매체 이름을 넣어 주세요.") @Size(max = 50, message = "매체 이름은 50자까지 쓸 수 있습니다.") String source,
        @NotNull(message = "분류를 골라 주세요.") NewsCategory category,
        @NotBlank(message = "한 줄 소개를 넣어 주세요.") @Size(max = 200, message = "한 줄 소개는 200자까지 쓸 수 있습니다.") String summary,
        /* 관련 모델 (TrackedModel의 slug). 없으면 null이나 빈 글자 */
        String model,
        @NotNull(message = "기사가 나온 날짜를 넣어 주세요.") @PastOrPresent(message = "기사가 나온 날짜는 오늘까지만 고를 수 있습니다.") LocalDate publishedOn,
        /* 이 기사에서 볼 수 있는 것. 빈 줄은 버린다 */
        @Size(max = 3, message = "볼 수 있는 것은 세 줄까지 쓸 수 있습니다.")
        List<@Size(max = 60, message = "볼 수 있는 것은 한 줄에 60자까지 쓸 수 있습니다.") String> points,
        /* true면 앞의 크게 보이는 뉴스는 보통 뉴스가 된다 */
        boolean featured) {

    public NewsRequestDto {
        url = strip(url);
        title = strip(title);
        source = strip(source);
        summary = strip(summary);
        model = model == null || model.isBlank() ? null : model.strip();
        points = points == null ? List.of()
                : points.stream().filter(Objects::nonNull).flatMap(String::lines).map(String::strip).filter(line -> !line.isEmpty()).toList();
    }

    private static String strip(String value) {
        return value == null ? null : value.strip();
    }
}
