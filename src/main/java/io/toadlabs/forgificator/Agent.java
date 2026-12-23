package io.toadlabs.forgificator;

import java.io.File;
import java.io.IOException;
import java.lang.instrument.Instrumentation;
import java.net.URISyntaxException;
import java.net.URL;
import java.util.jar.JarFile;

public final class Agent {

	private static Instrumentation instrumentation;

	public static void premain(String args, Instrumentation instrumentation) {
		Agent.instrumentation = instrumentation;
	}

	static void addToClasspath(URL url) throws IOException, URISyntaxException {
		if (instrumentation == null) {
			throw new UnsupportedOperationException("Forgificator not loaded as an agent!");
		}

		JarFile file = null;
		try {
			file = new JarFile(new File(url.toURI()));
			instrumentation.appendToSystemClassLoaderSearch(file);
			file = null;
		} finally {
			if (file != null) {
				file.close();
			}
		}
	}
}
