package org.example.stockradar.feature.product;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** 제품은 알림을 모른다. 재고가 바뀌면 StockChangedEvent로 알리기만 한다 (#313, ADR 0032) */
class ProductDependencyTest {

    @Test
    void product는_notification을_쓰지_않는다() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/java/org/example/stockradar/feature/product"))) {
            List<Path> sources = files.filter(file -> file.toString().endsWith(".java")).toList();

            assertThat(sources).isNotEmpty();
            for (Path source : sources) {
                assertThat(Files.readString(source)).as(source.toString()).doesNotContain("stockradar.feature.notification");
            }
        }
    }
}
