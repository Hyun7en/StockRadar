package org.example.stockradar.config;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** API 문서(#89): 새 API를 추가하면 태그와 요약도 같이 달게 한다 */
class OpenApiDocsTest {

    private static List<Class<?>> restControllers() {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        return scanner.findCandidateComponents("org.example.stockradar.feature").stream()
                .map(bd -> ClassUtils.resolveClassName(bd.getBeanClassName(), null))
                .<Class<?>>map(c -> c)
                .toList();
    }

    @Test
    void 모든_API에_태그와_요약이_있다() {
        List<Class<?>> controllers = restControllers();
        assertThat(controllers).hasSizeGreaterThanOrEqualTo(9);

        List<String> missing = new ArrayList<>();
        for (Class<?> controller : controllers) {
            Tag tag = controller.getAnnotation(Tag.class);
            if (tag == null || tag.name().isBlank()) {
                missing.add(controller.getSimpleName() + " (@Tag)");
            }
            Arrays.stream(controller.getDeclaredMethods())
                    .filter(m -> AnnotatedElementUtils.hasAnnotation(m, RequestMapping.class))
                    .filter(m -> !hasSummary(m))
                    .forEach(m -> missing.add(controller.getSimpleName() + "." + m.getName() + " (@Operation summary)"));
        }
        assertThat(missing).as("문서 태그·요약이 빠진 API").isEmpty();
    }

    private static boolean hasSummary(Method method) {
        Operation op = method.getAnnotation(Operation.class);
        return op != null && !op.summary().isBlank();
    }
}
