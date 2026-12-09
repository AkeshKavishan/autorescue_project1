package com.autorescue.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;
import static com.tngtech.archunit.library.dependencies.SlicesRuleDefinition.slices;

import java.util.List;
import java.util.Map;
import java.util.Set;

import com.tngtech.archunit.core.domain.Dependency;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;

/**
 * The dependency rules of docs/02-architecture.md section 4, written as ArchUnit rules
 * (backlog task M2-BE-02, ADR-16).
 *
 * Every rule takes the root package as a parameter. The real code is checked with
 * "com.autorescue" (ArchitectureTest); small example packages under "archfixtures"
 * prove that each rule really catches a violation (ArchitectureRulesSelfTest).
 *
 * Not checked here, on purpose:
 * - Section 4.1 rule 5 ("events, not calls, when a dependency would point backwards")
 *   is a design technique. Its effect is enforced by the allowed-direction map below:
 *   a backwards call simply fails that rule.
 * - The read-only exception for "discovery" is about SQL: its PostGIS query reads the
 *   provider and catalog tables directly. That is invisible to ArchUnit, which sees
 *   Java classes only, so no extra Java access is granted. If discovery ever needs
 *   classes of provider or catalog outside their application package, that is a
 *   design decision to approve first, and it would be added here.
 */
public final class ArchitectureRules {

	/** Shared plumbing: every module may use it, and it uses no module (section 4.1, rule 4). */
	static final String COMMON = "common";

	/**
	 * The arrows of the module diagram in section 4.1: which other modules each module
	 * may use. Anything not listed is forbidden (section 4.1, rule 2).
	 */
	static final Map<String, Set<String>> ALLOWED_MODULE_DEPENDENCIES = Map.ofEntries(
			Map.entry("auth", Set.of("user")),
			Map.entry("user", Set.of("vehicle", "provider", "assistance")),
			Map.entry("catalog", Set.of()),
			Map.entry("vehicle", Set.of("catalog")),
			Map.entry("provider", Set.of("catalog", "storage", "notification")),
			Map.entry("discovery", Set.of("provider", "catalog")),
			Map.entry("assistance", Set.of("discovery", "vehicle", "notification")),
			Map.entry("review", Set.of("assistance", "notification")),
			Map.entry("notification", Set.of()), // section 4.1, rule 3
			Map.entry("admin", Set.of("provider", "user", "assistance", "review", "catalog", "notification")),
			Map.entry("storage", Set.of()),
			Map.entry(COMMON, Set.of())); // section 4.1, rule 4

	private ArchitectureRules() {
	}

	/** All rules, for checking a whole code base at once. */
	public static List<ArchRule> all(String root) {
		return List.of(modulesUseOnlyAllowedModulesThroughTheirApplicationPackage(root), modulesHaveNoCycles(root),
				layersRespectTheirDirection(root), domainHasNoWebCode(root));
	}

	/**
	 * Section 4.1 rules 1 to 4: a module may use another module only if the diagram has
	 * an arrow for it, and then only through that module's application package (its
	 * public services), never its api, domain or infra classes.
	 */
	public static ArchRule modulesUseOnlyAllowedModulesThroughTheirApplicationPackage(String root) {
		return classes().that()
			.resideInAPackage(root + "..")
			.should(useOtherModulesOnlyAsAllowed(root))
			.because("modules may only use the modules the architecture allows, and only through their"
					+ " application package (docs/02-architecture.md section 4.1, rules 1 to 4)")
			.allowEmptyShould(true);
	}

	/** Section 4.1 rule 2: no cycles between modules. */
	public static ArchRule modulesHaveNoCycles(String root) {
		return slices().matching(root + ".(*)..")
			.should()
			.beFreeOfCycles()
			.because("there must be no cycles between modules (docs/02-architecture.md section 4.1, rule 2)")
			.allowEmptyShould(true);
	}

	/**
	 * Section 4.2: controllers (api) and admin pages (web) are entry points that nothing
	 * else calls; they call the application services; only application services use
	 * the repositories in infra; domain classes (entities, rules) are used by the
	 * layers above and by infra, and use none of them. Calls inside the same layer,
	 * such as one module's service calling another module's service, are allowed here
	 * and checked by the module rule above.
	 */
	public static ArchRule layersRespectTheirDirection(String root) {
		return layeredArchitecture().consideringOnlyDependenciesInLayers()
			.withOptionalLayers(true)
			.layer("API").definedBy(root + ".*.api..")
			.layer("Web").definedBy(root + ".*.web..")
			.layer("Application").definedBy(root + ".*.application..")
			.layer("Domain").definedBy(root + ".*.domain..")
			.layer("Infra").definedBy(root + ".*.infra..")
			.whereLayer("API").mayNotBeAccessedByAnyLayer()
			.whereLayer("Web").mayNotBeAccessedByAnyLayer()
			.whereLayer("Application").mayOnlyBeAccessedByLayers("API", "Web")
			.whereLayer("Domain").mayOnlyBeAccessedByLayers("API", "Web", "Application", "Infra")
			.whereLayer("Infra").mayOnlyBeAccessedByLayers("Application")
			.because("each module is layered api/web -> application -> domain, with infra used only by"
					+ " application (docs/02-architecture.md section 4.2)")
			.allowEmptyShould(true);
	}

	/** Section 4.2: the domain layer holds no Spring web code. */
	public static ArchRule domainHasNoWebCode(String root) {
		return noClasses().that()
			.resideInAPackage(root + ".*.domain..")
			.should()
			.dependOnClassesThat()
			.resideInAnyPackage("org.springframework.web..", "jakarta.servlet..")
			.because("domain classes contain no Spring web code (docs/02-architecture.md section 4.2)")
			.allowEmptyShould(true);
	}

	private static ArchCondition<JavaClass> useOtherModulesOnlyAsAllowed(String root) {
		return new ArchCondition<>("use other modules only as allowed") {
			@Override
			public void check(JavaClass origin, ConditionEvents events) {
				String from = moduleOf(root, origin.getPackageName());
				if (from == null) {
					return; // a class directly in the root package, such as AutoRescueApplication
				}
				for (Dependency dependency : origin.getDirectDependenciesFromSelf()) {
					String targetPackage = dependency.getTargetClass().getPackageName();
					String to = moduleOf(root, targetPackage);
					if (to == null || to.equals(from) || to.equals(COMMON)) {
						continue; // outside the project, inside the same module, or shared plumbing
					}
					String applicationPackage = root + "." + to + ".application";
					if (!ALLOWED_MODULE_DEPENDENCIES.getOrDefault(from, Set.of()).contains(to)) {
						events.add(SimpleConditionEvent.violated(dependency, "Module '" + from
								+ "' may not use module '" + to + "': " + dependency.getDescription()));
					}
					else if (!targetPackage.equals(applicationPackage)
							&& !targetPackage.startsWith(applicationPackage + ".")) {
						events.add(SimpleConditionEvent.violated(dependency, "Module '" + from
								+ "' may use module '" + to + "' only through its application package: "
								+ dependency.getDescription()));
					}
				}
			}
		};
	}

	/** The module a package belongs to ("auth" for root.auth.api), or null outside the modules. */
	static String moduleOf(String root, String packageName) {
		if (!packageName.startsWith(root + ".")) {
			return null;
		}
		String rest = packageName.substring(root.length() + 1);
		int dot = rest.indexOf('.');
		return (dot < 0) ? rest : rest.substring(0, dot);
	}

}
