package com.lufilt.messaging;

import com.lufilt.messaging.event.EventEnvelope;
import com.lufilt.messaging.event.KafkaTopics;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import java.util.Objects;
import java.util.function.Supplier;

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

    /** 설정값은 @ConfigurationProperties record로 받음(@Value 금지) */
    @ArchTest
    static final ArchRule no_value_injection = noClasses()
            .should().dependOnClassesThat().haveFullyQualifiedName("org.springframework.beans.factory.annotation.Value")
            .because("설정값은 @ConfigurationProperties record로 받음");

    /** 주입받는 빈에 null 검사를 쓰지 않음. 업무 인자는 Lombok @NonNull */
    @ArchTest
    static final ArchRule no_require_non_null = noClasses()
            .that().doNotHaveFullyQualifiedName(EventEnvelope.class.getName())   // Kafka에서 받은 JSON 검증(EventEnvelopeTest)
            // 인자 하나짜리는 javac가 메서드 참조(obj::m)에 스스로 넣으므로 검사하지 않음
            .should().callMethod(Objects.class, "requireNonNull", Object.class, String.class)
            .orShould().callMethod(Objects.class, "requireNonNull", Object.class, Supplier.class)
            .because("빈 주입은 null이 오지 않고, 업무 인자는 Lombok @NonNull로 검사함");
}
