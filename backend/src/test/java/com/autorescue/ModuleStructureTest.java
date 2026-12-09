package com.autorescue;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Checks that the source folders match the module list in
 * docs/02-architecture.md section 4 (backlog task M2-BE-01).
 *
 * It only looks at folders and files, so it needs no database and no Spring.
 * The rules about which module may call which come later, with ArchUnit (M2-BE-02).
 */
class ModuleStructureTest {

	private static final Path ROOT = Path.of("src", "main", "java", "com", "autorescue");

	private static final List<String> LAYERS = List.of("api", "application", "domain", "infra");

	/** Every approved module and the packages it is allowed to have directly below it. */
	private static final Map<String, List<String>> MODULES = new LinkedHashMap<>();

	static {
		MODULES.put("auth", LAYERS);
		MODULES.put("user", LAYERS);
		MODULES.put("catalog", LAYERS);
		MODULES.put("vehicle", LAYERS);
		MODULES.put("provider", LAYERS);
		MODULES.put("discovery", LAYERS);
		MODULES.put("assistance", LAYERS);
		MODULES.put("review", LAYERS);
		MODULES.put("notification", LAYERS);
		MODULES.put("admin", List.of("api", "application", "domain", "infra", "web"));
		MODULES.put("storage", List.of("application", "infra"));
		MODULES.put("common", List.of("config", "error", "security", "time"));
	}

	@Test
	void everyApprovedPackageExistsWithItsDescription() {
		for (Map.Entry<String, List<String>> module : MODULES.entrySet()) {
			assertThat(ROOT.resolve(module.getKey()).resolve("package-info.java"))
				.as("description file of module %s", module.getKey())
				.isRegularFile();
			for (String layer : module.getValue()) {
				assertThat(ROOT.resolve(module.getKey()).resolve(layer).resolve("package-info.java"))
					.as("package %s.%s", module.getKey(), layer)
					.isRegularFile();
			}
		}
	}

	@Test
	void noUnknownModules() throws IOException {
		assertThat(foldersWithJavaFiles(ROOT))
			.as("module folders under com.autorescue")
			.isEqualTo(new TreeSet<>(MODULES.keySet()));
	}

	@Test
	void noUnknownLayersInsideAModule() throws IOException {
		for (Map.Entry<String, List<String>> module : MODULES.entrySet()) {
			assertThat(foldersWithJavaFiles(ROOT.resolve(module.getKey())))
				.as("packages directly inside module %s", module.getKey())
				.isEqualTo(new TreeSet<>(module.getValue()));
		}
	}

	/**
	 * Names of the folders directly inside {@code parent} that contain at least one
	 * .java file somewhere below them. Empty folders are ignored: they hold no code.
	 */
	private static Set<String> foldersWithJavaFiles(Path parent) throws IOException {
		Set<String> names = new TreeSet<>();
		try (Stream<Path> children = Files.list(parent)) {
			for (Path child : children.filter(Files::isDirectory).toList()) {
				try (Stream<Path> files = Files.walk(child)) {
					if (files.anyMatch(f -> f.toString().endsWith(".java"))) {
						names.add(child.getFileName().toString());
					}
				}
			}
		}
		return names;
	}

}
