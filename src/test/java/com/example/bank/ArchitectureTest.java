package com.example.bank;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

// The dependency rule of the hexagon, checked on the compiled main classes: adapter -> application -> domain.
@AnalyzeClasses(packages = "com.example.bank", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule domainUsesOnlyJava = classes()
            .that().resideInAPackage("..domain..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("..domain..", "java..")
            .because("the domain is plain Java: no Spring, no Jakarta, no adapters");

    @ArchTest
    static final ArchRule applicationDoesNotUseAdapters = noClasses()
            .that().resideInAPackage("..application..")
            .should().dependOnClassesThat().resideInAPackage("..adapter..")
            .because("the application reaches the outside only through its ports");

    // One slice per adapter: adapter.in.web, adapter.out.persistence, and any new one.
    @ArchTest
    static final ArchRule adaptersDoNotUseEachOther = slices()
            .matching("..adapter.(*).(*)..")
            .should().notDependOnEachOther()
            .because("an adapter talks to the application, not to another adapter");
}
