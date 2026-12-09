package com.autorescue.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

/**
 * Checks the real AutoRescue code (src/main only, not the tests) against the
 * architecture rules. Today the modules are still empty, so these pass easily;
 * from now on every new class is checked automatically on each build.
 */
class ArchitectureTest {

	private static final String ROOT = "com.autorescue";

	private static final JavaClasses MAIN_CLASSES = new ClassFileImporter()
		.withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
		.importPackages(ROOT);

	@Test
	void theRealCodeIsImported() {
		// Guard: the rules allow empty modules, so make sure the real classes were found at all.
		assertThat(MAIN_CLASSES.contain("com.autorescue.AutoRescueApplication")).isTrue();
	}

	@Test
	void modulesUseOnlyAllowedModulesThroughTheirApplicationPackage() {
		ArchitectureRules.modulesUseOnlyAllowedModulesThroughTheirApplicationPackage(ROOT).check(MAIN_CLASSES);
	}

	@Test
	void modulesHaveNoCycles() {
		ArchitectureRules.modulesHaveNoCycles(ROOT).check(MAIN_CLASSES);
	}

	@Test
	void layersRespectTheirDirection() {
		ArchitectureRules.layersRespectTheirDirection(ROOT).check(MAIN_CLASSES);
	}

	@Test
	void domainHasNoWebCode() {
		ArchitectureRules.domainHasNoWebCode(ROOT).check(MAIN_CLASSES);
	}

}
