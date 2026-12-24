package io.toadlabs.forgificator;

import java.util.List;

final class VersionFile {
	String mainClass;
	List<Library> libraries;

	static class Artifact {
		String url;
		String path;
		String sha1;
		int size;
	}

	static class Library {
		static class Downloads {
			Artifact artifact;
		}

		Downloads downloads;
	}
}
