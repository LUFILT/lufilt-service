package com.lufilt.pipeline;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.function.Supplier;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

/**
 * 구조 규칙(설계 1.10). 계층 의존 방향: web, infra → application → domain. 시간대 없는 현재 날짜, 시각 금지.
 * lufilt-api ArchitectureTest와 같은 규칙이라 함께 고침.
 * 해당 계층 클래스가 아직 없어도 통과하도록 allowEmptyShould(true)를 둔다.
 */
@AnalyzeClasses(packages = "com.lufilt.pipeline", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    /** domain은 jakarta.persistence만 허용, 스프링과 다른 계층 금지 */
    @ArchTest
    static final ArchRule domain_is_plain_java = noClasses()
            .that().resideInAPackage("com.lufilt..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework..",
                    "com.lufilt..application..",
                    "com.lufilt..infra..",
                    "com.lufilt..web..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule application_does_not_use_adapters = noClasses()
            .that().resideInAPackage("com.lufilt..application..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "com.lufilt..infra..",
                    "com.lufilt..web..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule web_does_not_use_infra = noClasses()
            .that().resideInAPackage("com.lufilt..web..")
            .should().dependOnClassesThat().resideInAPackage("com.lufilt..infra..")
            .allowEmptyShould(true);

    /** JVM 기본 시간대(UTC)에 기대는 호출 금지. KST 날짜는 LocalDate.now(LufiltTime.BUSINESS_ZONE)처럼 시간대를 넘김 */
    @ArchTest
    static final ArchRule no_default_zone_now = noClasses()
            .should().callMethod(LocalDate.class, "now")
            .orShould().callMethod(LocalDateTime.class, "now")
            .because("JVM 시간대(UTC)로 날짜가 정함. LufiltTime.BUSINESS_ZONE을 넘길 것");

    /** 설정값은 @ConfigurationProperties record로 받음(@Value 금지) */
    @ArchTest
    static final ArchRule no_value_injection = noClasses()
            .should().dependOnClassesThat().haveFullyQualifiedName("org.springframework.beans.factory.annotation.Value")
            .because("설정값은 @ConfigurationProperties record로 받음");

    /** 주입받는 빈에 null 검사를 쓰지 않음. 업무 인자는 Lombok @NonNull */
    @ArchTest
    static final ArchRule no_require_non_null = noClasses()
            // 인자 하나짜리는 javac가 메서드 참조(obj::m)에 스스로 넣으므로 검사하지 않음
            .should().callMethod(Objects.class, "requireNonNull", Object.class, String.class)
            .orShould().callMethod(Objects.class, "requireNonNull", Object.class, Supplier.class)
            .because("빈 주입은 null이 오지 않고, 업무 인자는 Lombok @NonNull로 검사함");

    /** 엔티티 상태는 의미 있는 메서드로만 바꿈(Lombok @Setter, @Data 금지) */
    @ArchTest
    static final ArchRule no_entity_setters = noMethods()
            .that().areDeclaredInClassesThat().areAnnotatedWith("jakarta.persistence.Entity")
            .and().haveNameStartingWith("set")
            .should().bePublic()
            .allowEmptyShould(true)
            .because("엔티티에 @Setter, @Data를 쓰지 않음");

    /** 기능 패키지끼리 서로 의존하지 않음(한 방향만). 순환이 생기면 한쪽을 고칠 때 다른 쪽도 흔들림 */
    @ArchTest
    static final ArchRule features_are_free_of_cycles = slices()
            .matching("com.lufilt.pipeline.(*)..")
            .should().beFreeOfCycles();
}
