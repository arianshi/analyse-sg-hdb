package io.github.arianshi.hdb;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

/** The dependency rules the design depends on: each layer only uses the layers below it, and web is the outermost. */
@AnalyzeClasses(packages = "io.github.arianshi.hdb", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule ingestIsBelowEverything = noClasses()
            .that().resideInAPackage("..hdb.ingest..")
            .should().dependOnClassesThat().resideInAnyPackage("..hdb.data..", "..hdb.analytics..", "..hdb.insights..", "..hdb.ask..", "..hdb.web..");

    @ArchTest
    static final ArchRule dataDoesNotUseAbove = noClasses()
            .that().resideInAPackage("..hdb.data..")
            .should().dependOnClassesThat().resideInAnyPackage("..hdb.analytics..", "..hdb.insights..", "..hdb.ask..", "..hdb.web..");

    @ArchTest
    static final ArchRule analyticsDoesNotUseAbove = noClasses()
            .that().resideInAPackage("..hdb.analytics..")
            .should().dependOnClassesThat().resideInAnyPackage("..hdb.insights..", "..hdb.ask..", "..hdb.web..");

    @ArchTest
    static final ArchRule insightsDoesNotUseAbove = noClasses()
            .that().resideInAPackage("..hdb.insights..")
            .should().dependOnClassesThat().resideInAnyPackage("..hdb.ask..", "..hdb.web..");

    @ArchTest
    static final ArchRule nothingUsesWeb = noClasses()
            .that().resideOutsideOfPackage("..hdb.web..")
            .should().dependOnClassesThat().resideInAPackage("..hdb.web..");
}
