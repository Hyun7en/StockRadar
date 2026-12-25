package org.example.stockradar.feature.news.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.example.stockradar.feature.news.entity.NewsCategory;

/** 뉴스 올리기 (#271). 앞뒤 공백은 지우고 본다 */
public record NewsRequestDto(
        /* 화면에서 링크가 되므로 javascript: 같은 주소를 막는다. 서버는 이 주소에 접속하지 않는다 */
        @NotBlank(message = "기사 주소를 넣어 주세요.") @Size(max = 500, message = "기사 주소는 500자까지 쓸 수 있습니다.")
        @Pattern(regexp = "(?i)https?://[^\\s/?#]\\S*", message = "기사 주소는 http://나 https://로 시작해야 합니다.") String url,
        @NotBlank(message = "제목을 넣어 주세요.") @Size(max = 100, message = "제목은 100자까지 쓸 수 있습니다.") String title,
        @NotBlank(message = "매체 이름을 넣어 주세요.") @Size(max = 50, message = "매체 이름은 50자까지 쓸 수 있습니다.") String source,
        @NotNull(message = "분류를 골라 주세요.") NewsCategory category,
        @NotBlank(message = "한 줄 소개를 넣어 주세요.") @Size(max = 200, message = "한 줄 소개는 200자까지 쓸 수 있습니다.") String summary,
        /* true면 앞의 크게 보이는 뉴스는 보통 뉴스가 된다 */
        boolean featured) {

    public NewsRequestDto {
        url = strip(url);
        title = strip(title);
        source = strip(source);
        summary = strip(summary);
    }

    private static String strip(String value) {
        return value == null ? null : value.strip();
    }
}
