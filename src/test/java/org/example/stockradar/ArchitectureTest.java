package org.example.stockradar;

import com.tngtech.archunit.core.domain.JavaCall;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.CacheMode;
import com.tngtech.archunit.lang.ArchRule;
import jakarta.persistence.Entity;
import org.springframework.beans.factory.annotation.Autowired;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.GeneralCodingRules.NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;
import static com.tngtech.archunit.library.freeze.FreezingArchRule.freeze;

/**
 * 계층과 패키지 규칙 (#348). freeze한 규칙은 src/test/resources/archunit에 기록된 옛 위반은 넘어가고 새 위반만 실패한다.
 * 기록은 저절로 바뀌지 않는다. 옛 위반을 고쳤으면 아래를 실행해 줄어든 기록을 함께 커밋한다.
 * <pre>
 * JAVA_TOOL_OPTIONS=-Darchunit.freeze.store.default.allowStoreUpdate=true ./gradlew test --tests '*ArchitectureTest'
 * </pre>
 * 이 명령은 규칙을 새로 넣거나 문구를 바꾼 경우 그때의 위반을 모두 기록한다. 기록이 늘었는지 git diff로 확인한다.
 */
@AnalyzeClasses(packagesOf = StockradarApplication.class, importOptions = ImportOption.DoNotIncludeTests.class,
        cacheMode = CacheMode.PER_CLASS)
class ArchitectureTest {

    @ArchTest
    static final ArchRule layers = freeze(layeredArchitecture().consideringOnlyDependenciesInLayers()
            .layer("Controller").definedBy("..controller..")
            .layer("Service").definedBy("..service..")
            .layer("Repository").definedBy("..repository..")
            .whereLayer("Controller").mayNotBeAccessedByAnyLayer()
            .whereLayer("Service").mayOnlyBeAccessedByLayers("Controller")
            .whereLayer("Repository").mayOnlyBeAccessedByLayers("Service"));

    /** 이미 있는 순환에 호출이 늘어도 새 위반으로 보지 않게, 지나는 패키지 순서만 비교한다 */
    @ArchTest
    static final ArchRule featureCycles = freeze(slices()
            .matching("org.example.stockradar.feature.(*)..").should().beFreeOfCycles())
            .associateViolationLinesVia((a, b) -> cyclePath(a).equals(cyclePath(b)));

    /** 엔티티를 받아서 넘기기만 해도 잡는다. 엔티티 패키지의 enum은 요청과 응답에도 쓰므로 괜찮다 */
    @ArchTest
    static final ArchRule controllersWithoutEntities = freeze(noClasses().that().resideInAPackage("..controller..")
            .should().dependOnClassesThat().areAnnotatedWith(Entity.class)
            .orShould().callCodeUnitWhere(describe("an entity is passed or returned", ArchitectureTest::handlesEntity)));

    @ArchTest
    static final ArchRule noFieldInjection = noFields().should().beAnnotatedWith(Autowired.class);

    @ArchTest
    static final ArchRule noStandardStreams = freeze(NO_CLASSES_SHOULD_ACCESS_STANDARD_STREAMS);

    private static String cyclePath(String violation) {
        return violation.split("1\\. Dependencies of")[0];
    }

    private static boolean handlesEntity(JavaCall<?> call) {
        return call.getTarget().resolveMember().stream()
                .flatMap(codeUnit -> codeUnit.getAllInvolvedRawTypes().stream())
                .anyMatch(type -> type.isAnnotatedWith(Entity.class));
    }
}
