package com.autorescue.architecture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;

/**
 * Proves the rules work, because the real modules are still empty:
 * a small, well-behaved example code base passes every rule, and each
 * deliberately "planted" violation is caught by its rule
 * (backlog M2-BE-02: "fails on a planted violation, passes on clean code").
 *
 * The examples live in src/test/java/archfixtures. They are test-only and
 * never part of the application.
 */
class ArchitectureRulesSelfTest {

	@Test
	void cleanExampleCodePassesEveryRule() {
		String root = "archfixtures.good";
		JavaClasses classes = importPackage(root);
		// Guard: the rules allow an empty code base, so make sure the example was really imported.
		assertThat(classes.contain("archfixtures.good.assistance.application.RequestService")).isTrue();
		for (ArchRule rule : ArchitectureRules.all(root)) {
			rule.check(classes);
		}
	}

	@Test
	void catchesAForbiddenModuleDependency() {
		// notification may use no business module (section 4.1, rule 3)
		String root = "archfixtures.bad.forbiddenmodule";
		assertViolated(ArchitectureRules.modulesUseOnlyAllowedModulesThroughTheirApplicationPackage(root), root,
				"Module 'notification' may not use module 'provider'");
	}

	@Test
	void catchesUseOfAnotherModulesInternals() {
		// auth may use user, but only through user.application, never its repository (rule 1)
		String root = "archfixtures.bad.internals";
		assertViolated(ArchitectureRules.modulesUseOnlyAllowedModulesThroughTheirApplicationPackage(root), root,
				"Module 'auth' may use module 'user' only through its application package");
	}

	@Test
	void catchesCommonUsingAModule() {
		// common depends on nothing else (rule 4)
		String root = "archfixtures.bad.common";
		assertViolated(ArchitectureRules.modulesUseOnlyAllowedModulesThroughTheirApplicationPackage(root), root,
				"Module 'common' may not use module 'user'");
	}

	@Test
	void catchesACycleBetweenModules() {
		// vehicle -> catalog -> vehicle (rule 2)
		String root = "archfixtures.bad.cycle";
		assertViolated(ArchitectureRules.modulesHaveNoCycles(root), root, "Cycle detected");
	}

	@Test
	void catchesAControllerSkippingTheApplicationLayer() {
		// provider.api uses provider.infra directly (section 4.2)
		String root = "archfixtures.bad.layers";
		assertViolated(ArchitectureRules.layersRespectTheirDirection(root), root, "ProviderRepository");
	}

	@Test
	void catchesWebCodeInTheDomain() {
		// review.domain uses a Spring web class (section 4.2)
		String root = "archfixtures.bad.domainweb";
		assertViolated(ArchitectureRules.domainHasNoWebCode(root), root, "UriComponentsBuilder");
	}

	private static JavaClasses importPackage(String root) {
		return new ClassFileImporter().importPackages(root);
	}

	private static void assertViolated(ArchRule rule, String root, String expectedText) {
		JavaClasses classes = importPackage(root);
		assertThatThrownBy(() -> rule.check(classes)).isInstanceOf(AssertionError.class)
			.hasMessageContaining(expectedText);
	}

}
