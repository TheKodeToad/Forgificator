package io.toadlabs.forgificator;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Writer;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.stream.Collectors;

import com.google.gson.Gson;

import io.toadlabs.forgificator.VersionFile.Artifact;

public class Main {

	private static final String NAME = "Forgificator";
	private static final String VERSION = Main.class.getPackage().getImplementationVersion();

	private static void log(String msg) {
		System.out.println(NAME + ": " + msg);
	}

	private static void logError(String msg) {
		System.err.println(NAME + ": " + msg);
	}

	public static void main(String[] args) throws Throwable {
		Config config = new Config();

		if (config.verbose) {
			log("Verbose logging enabled!");
			log("Using " + NAME + " v" + VERSION);
			log("librariesDir = " + config.librariesDir);
			log("cacheDir = " + config.cacheDir);
			log("installerJarPath = " + config.installerJarPath);
		}

		LaunchParams params;
		try {
			params = prepare(config);
		} catch (Throwable err) {
			logError("Using " + NAME + " v" + VERSION);
			logError("Something went wrong trying to set up the mod loader for this instance using "
					+ config.installerJarPath.getFileName() + "!");
			logError("Report issues (including an uploaded log!) to https://github.com/TheKodeToad/forgificator");
			logError(
					"Only report issues to NeoForge or Forge if you can reproduce them using their official installers!");
			logError("Stack trace:");
			err.printStackTrace();
			System.exit(1);
			return;
		}

		if (config.verbose) {
			if (params.classPath.length == 0) {
				log("Launching " + params.mainClass + " with nothing added to classpath");
			} else {
				log("Launching " + params.mainClass + " with appended classpath:");
			}
			for (URL url : params.classPath) {
				log("- " + url.toString());
			}
		}

		for (URL url : params.classPath) {
			Agent.addToClasspath(url);
		}

		Class<?> main = Class.forName(params.mainClass);
		invokeMainClass(main, args);
	}

	private static Gson gson = new Gson();

	private static class LaunchParams {
		String mainClass;
		URL[] classPath;
	}

	private static class ExpectedOutputs {
		public String installer;
		public Map<String, String> libs;
	}

	private static Optional<String> validateExpectedOutputs(ExpectedOutputs outputs, Config config) throws IOException {
		if (outputs.installer == null) {
			return Optional.of("installer not run yet");
		}

		byte[] installerSha1 = sha1sum(Files.readAllBytes(config.installerJarPath));
		if (!byteArrayToHex(installerSha1).equalsIgnoreCase(outputs.installer)) {
			return Optional.of("installer JAR changed");
		}

		if (outputs.libs == null || outputs.libs.isEmpty()) {
			return Optional.of("no outputs recorded from last installer run");
		}

		List<String> badLibs = new ArrayList<>();
		for (Map.Entry<String, String> entry : outputs.libs.entrySet()) {
			Path libPath = config.librariesDir.resolve(entry.getKey());
			if (!Files.exists(libPath)) {
				badLibs.add(entry.getKey());
				continue;
			}

			byte[] libSha1;
			try {
				libSha1 = sha1sum(Files.readAllBytes(libPath));
			} catch (FileNotFoundException err) {
				badLibs.add(entry.getKey());
				continue;
			}

			if (!byteArrayToHex(libSha1).equalsIgnoreCase(entry.getValue())) {
				badLibs.add(entry.getKey());
				continue;
			}

		}

		if (!badLibs.isEmpty()) {
			return Optional.of("modified libraries:\n"
					+ String.join("\n", badLibs.stream().map((x) -> "- " + x).toArray(String[]::new)));
		}

		return Optional.empty();
	}

	private static LaunchParams prepare(Config config) throws IOException, InterruptedException {
		Gson gson = new Gson();

		VersionFile forgeVersion;
		try (JarFile installerJar = new JarFile(config.installerJarPath.toFile())) {
			JarEntry entry = installerJar.getJarEntry("version.json");
			try (InputStreamReader versionInput = new InputStreamReader(installerJar.getInputStream(entry),
					StandardCharsets.UTF_8)) {
				forgeVersion = gson.fromJson(versionInput, VersionFile.class);
			}
		}

		List<Artifact> artifacts = forgeVersion.libraries.stream()
				.filter((x) -> x.downloads != null && x.downloads.artifact != null).map((x) -> x.downloads.artifact)
				.collect(Collectors.toList());
		List<Artifact> downloadableArtifacts = artifacts.stream().filter((x) -> !x.url.isEmpty())
				.collect(Collectors.toList());
		List<Artifact> undownloadableClasspath = artifacts.stream().filter((x) -> x.url.isEmpty())
				.collect(Collectors.toList());

		Files.createDirectories(config.cacheDir);

		Path expectedOutputsPath = config.cacheDir.resolve(config.installerJarPath.getFileName() + ".expected-outputs.json");

		ExpectedOutputs prevOutputs = new ExpectedOutputs();
		try {
			try (Reader reader = Files.newBufferedReader(expectedOutputsPath, StandardCharsets.UTF_8)) {
				prevOutputs = gson.fromJson(reader, ExpectedOutputs.class);
			}
		} catch (NoSuchFileException err) {
			// suppress
		}

		Optional<String> invalidReason = validateExpectedOutputs(prevOutputs, config);
		if (invalidReason.isPresent()) {
			log("Running installer - reason: " + invalidReason.get());

			Path fakeLauncherDir = Files.createTempDirectory(Main.class.getPackage().getName() + ".fakeLauncherDir-");
			try {
				install(config, downloadableArtifacts, fakeLauncherDir, expectedOutputsPath);
			} finally {
				try {
					for (Path file : (Iterable<Path>) Files.walk(fakeLauncherDir)::iterator) {
						if (Files.isRegularFile(file)) {
							Files.delete(file);
						}
					}
				} catch (IOException err) {
					logError("Failed to clean up temporary install files at " + fakeLauncherDir + ":");
					err.printStackTrace();
				}
			}
		}

		List<URL> classPath = new ArrayList<>();
		for (Artifact artifact : undownloadableClasspath) {
			Path path = config.librariesDir.resolve(artifact.path);
			classPath.add(path.toUri().toURL());
		}

		LaunchParams result = new LaunchParams();
		result.mainClass = forgeVersion.mainClass;
		result.classPath = classPath.toArray(new URL[0]);
		return result;
	}

	private static void install(Config config, List<Artifact> downloadableArtifacts, Path fakeLauncherDir,
			Path expectedOutputsPath) throws IOException, InterruptedException {
		Path fakeLibs = fakeLauncherDir.resolve("libraries");

		Set<String> downloadablePaths = new HashSet<>();
		for (Artifact artifact : downloadableArtifacts) {
			downloadablePaths.add(artifact.path);

			Path src = config.librariesDir.resolve(artifact.path);

			if (Files.exists(src)) {
				Path dst = fakeLibs.resolve(artifact.path);
				Files.createDirectories(dst.getParent());

				// NOTE: this check avoids an error if we already copied the same library (for
				// example if the library is listed twice)
				if (!Files.exists(dst)) {
					if (config.verbose) {
						log("Copying already downloaded library from " + src + " to " + dst);
					}
					Files.copy(src, dst);
				}
			}
		}

		int exitCode = invokeInstaller(config, fakeLauncherDir);
		if (exitCode != 0) {
			throw new IllegalStateException("Forge installer exited with non-zero exit code " + exitCode);
		}

		ExpectedOutputs newOutputs = new ExpectedOutputs();
		newOutputs.installer = byteArrayToHex(sha1sum(Files.readAllBytes(config.installerJarPath)));
		newOutputs.libs = new HashMap<>();

		for (Path src : (Iterable<Path>) Files.walk(fakeLibs)::iterator) {
			if (!Files.isRegularFile(src)) {
				continue;
			}

			Path relative = fakeLibs.relativize(src);
			if (downloadablePaths.contains(relative.toString())) {
				continue;
			}

			Path dst = config.librariesDir.resolve(relative);
			String outputSha1 = byteArrayToHex(sha1sum(Files.readAllBytes(src)));
			newOutputs.libs.put(relative.toString(), outputSha1);

			Files.createDirectories(dst.getParent());

			log("Copying output library from " + src + " to " + dst);
			Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING);
		}

		try (Writer writer = Files.newBufferedWriter(expectedOutputsPath, StandardCharsets.UTF_8)) {
			gson.toJson(newOutputs, writer);
		}
	}

	private static int invokeInstaller(Config config, Path dir) throws IOException, InterruptedException {
		Path javaExe = config.installerJVMPath.orElseGet(() -> findJavaExe().orElseThrow(
				() -> new UnsupportedOperationException("Cannot launch Java processes - Java executable not found")));

		// NOTE: Forge installer breaks if this file doesn't exist
		// we don't actually read anything back from here
		Files.write(dir.resolve("launcher_profiles.json"), "{\"profiles\":{}}".getBytes());

		List<String> command = new ArrayList<>();
		command.add(javaExe.toString());
		command.addAll(config.installerJVMArgs);
		command.add("-jar");
		command.add(config.installerJarPath.toAbsolutePath().toString());
		command.add("--installClient");
		command.add(dir.toAbsolutePath().toString());

		if (config.verbose) {
			log("Running installer using " + command);
		}

		try {
			System.out.println("##########################");
			System.out.println("# INSTALLER OUTPUT START #");
			System.out.println("##########################");
			Process proc;
			try {
				proc = new ProcessBuilder(command).directory(dir.toFile()).inheritIO().start();
			} catch (Throwable err) {
				System.out.println("(process failed to start)");
				throw err;
			}

			int result = proc.waitFor();
			return result;
		} finally {
			System.out.println("##########################");
			System.out.println("#  INSTALLER OUTPUT END  #");
			System.out.println("##########################");
		}
	}

	private static byte[] sha1sum(byte[] bytes) {
		try {
			return MessageDigest.getInstance("sha-1").digest(bytes);
		} catch (NoSuchAlgorithmException err) {
			throw new UnsupportedOperationException(err);
		}
	}

	private static String byteArrayToHex(byte[] bytes) {
		StringBuilder result = new StringBuilder(bytes.length * 2);
		for (byte b : bytes) {
			result.append(String.format("%02x", b));
		}
		return result.toString();
	}

	private static Optional<Path> findJavaExe() {
		Path javaBin = Paths.get(System.getProperty("java.home"), "bin").toAbsolutePath();
		for (String fileName : new String[] { "java.exe", "java" }) {
			Path candidate = javaBin.resolve(fileName);
			if (Files.exists(candidate)) {
				return Optional.of(candidate);
			}
		}
		return Optional.empty();
	}

	private static void invokeMainClass(Class<?> clazz, String[] args) throws Throwable {
		MethodHandle main = MethodHandles.lookup().findStatic(clazz, "main",
				MethodType.methodType(void.class, String[].class));

		main.invokeExact(args);
	}

}
