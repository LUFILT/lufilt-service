package com.lufilt.collector;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * 계층 의존 방향: web·infra → application → domain. 시간대 없는 현재 날짜·시각 금지.
 * 해당 계층 클래스가 아직 없어도 통과하도록 allowEmptyShould(true)를 둔다.
 */
@AnalyzeClasses(packages = ArchitectureTest.BASE, importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    static final String BASE = "com.lufilt.collector";

    @ArchTest
    static final ArchRule domain_is_plain_java = noClasses()
            .that().resideInAPackage(BASE + "..domain..")
            .should().dependOnClassesThat().resideInAnyPackage(
                    "org.springframework..", "jakarta.persistence..",
                    BASE + "..application..", BASE + "..infra..", BASE + "..web..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule application_does_not_use_adapters = noClasses()
            .that().resideInAPackage(BASE + "..application..")
            .should().dependOnClassesThat().resideInAnyPackage(BASE + "..infra..", BASE + "..web..")
            .allowEmptyShould(true);

    @ArchTest
    static final ArchRule web_does_not_use_infra = noClasses()
            .that().resideInAPackage(BASE + "..web..")
            .should().dependOnClassesThat().resideInAPackage(BASE + "..infra..")
            .allowEmptyShould(true);

    /** JVM 기본 시간대(UTC)에 기대는 호출 금지. KST 날짜는 LocalDate.now(LufiltTime.BUSINESS_ZONE)처럼 시간대를 넘김 */
    @ArchTest
    static final ArchRule no_default_zone_now = noClasses()
            .should().callMethod(LocalDate.class, "now")
            .orShould().callMethod(LocalDateTime.class, "now")
            .because("JVM 시간대(UTC)로 날짜가 정해짐. LufiltTime.BUSINESS_ZONE을 넘길 것");
}
