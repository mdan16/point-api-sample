package com.example.point;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("3層の依存の向き")
class ArchitectureTest {

    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(new ImportOption.DoNotIncludeTests())
            .importPackages("com.example.point");

    @Test
    void ControllerもInfrastructureもServiceに依存し_逆向きの依存はない() {
        layeredArchitecture().consideringOnlyDependenciesInLayers()
                .layer("Controller").definedBy("..controller..")
                .layer("Service").definedBy("..service..")
                .layer("Infrastructure").definedBy("..infrastructure..")
                .whereLayer("Controller").mayNotBeAccessedByAnyLayer()
                .whereLayer("Infrastructure").mayNotBeAccessedByAnyLayer()
                .check(CLASSES);
    }

    @Test
    void ドメインの規則はフレームワークもDBも知らない() {
        classes().that().resideInAPackage("..service.domain..")
                .should().onlyDependOnClassesThat().resideInAnyPackage("java..", "..service.domain..")
                .check(CLASSES);
    }

    @Test
    void ServiceはHTTPもJDBCも知らない() {
        noClasses().that().resideInAPackage("..service..")
                .should().dependOnClassesThat().resideInAnyPackage(
                        "org.springframework.web..", "org.springframework.http..", "org.springframework.jdbc..", "java.sql..")
                .check(CLASSES);
    }
}
