package com.omnistock.architecture;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "com.omnistock", importOptions = ImportOption.DoNotIncludeTests.class)
class DomainArchitectureTest {

    // JPA 표준 애노테이션(jakarta.persistence)은 허용한다. docs/adr/001 참고.
    @ArchTest
    static final ArchRule 도메인은_Spring과_Hibernate에_의존하지_않는다 = noClasses()
            .that().resideInAPackage("..domain..")
            .should().dependOnClassesThat().resideInAnyPackage("org.springframework..", "org.hibernate..")
            .because("도메인 규칙은 프레임워크 없이 테스트할 수 있어야 한다");
}
