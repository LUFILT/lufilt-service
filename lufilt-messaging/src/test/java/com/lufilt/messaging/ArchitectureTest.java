package com.lufilt.messaging;

import com.lufilt.messaging.event.KafkaTopics;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noFields;

/** lufilt-messaging은 메시징 도구만 둠(설계 1.10) */
@AnalyzeClasses(packages = "com.lufilt.messaging", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    /** 서비스 코드에 기대지 않음 */
    @ArchTest
    static final ArchRule no_service_code = noClasses()
            .should().dependOnClassesThat().resideInAnyPackage("com.lufilt.pipeline..", "com.lufilt.api..");

    /** 토픽 이름과 파티션 수는 각 서비스가 정함. 지금은 Topic 필드가 없어 대상이 비어도 통과 */
    @ArchTest
    static final ArchRule no_topic_constants = noFields()
            .that().haveRawType(KafkaTopics.Topic.class)
            .should().beStatic()
            .allowEmptyShould(true);

    /** 오류 코드는 각 서비스가 정함 */
    @ArchTest
    static final ArchRule no_error_codes = noClasses()
            .should().haveSimpleNameEndingWith("ErrorCode");
}
