package io.toadlabs.forgificator;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

final class Config {

	private static final String SYSTEM_PROPERTIES_BASE = Config.class.getPackage().getName();

	private static Optional<String> property(String prop) {
		return Optional.ofNullable(System.getProperty(SYSTEM_PROPERTIES_BASE + "." + prop));
	}

	private static String requiredProperty(String prop) {
		String fullProp = SYSTEM_PROPERTIES_BASE + "." + prop;
		String value = System.getProperty(fullProp);
		if (value == null) {
			throw new IllegalStateException("System property must be specified: " + fullProp);
		}
		return value;
	}

	public Config() {
		verbose = Boolean.getBoolean(SYSTEM_PROPERTIES_BASE + ".verbose");
		librariesDir = Paths.get(requiredProperty("librariesDir"));
		cacheDir = property("cacheDir").map(Paths::get).orElse(librariesDir.resolve(".forgificator-cache"));
		installerJarPath = Paths.get(requiredProperty("installerJarPath"));
		installerJVMPath = property("installerJVMPath").map(Paths::get);
		installerJVMArgs = property("installerJVMArgs").map((x) -> Arrays.asList(x.split(" ")))
				.orElse(Collections.emptyList());
	}

	public final boolean verbose;
	public final Path librariesDir;
	public final Path cacheDir;
	public final Path installerJarPath;
	public final Optional<Path> installerJVMPath;
	public final List<String> installerJVMArgs;
}
