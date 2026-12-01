package com.lufilt.collector;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * 계층 의존 방향: web·infra → application → domain.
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
}
