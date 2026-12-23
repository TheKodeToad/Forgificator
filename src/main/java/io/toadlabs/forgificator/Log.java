package io.toadlabs.forgificator;

import java.io.PrintStream;

class Log {
	static void log(LogLevel level, String msg) {
		level.out.println("Forgificator - " + level + ": " + msg);
	}

	static void info(String msg) {
		log(LogLevel.INFO, msg);
	}

	static void debug(String msg) {
		log(LogLevel.DEBUG, msg);
	}

	static void error(String msg) {
		log(LogLevel.ERROR, msg);
	}

	enum LogLevel {
		INFO(System.out),
		DEBUG(System.out),
		ERROR(System.err);

		private PrintStream out;

		private LogLevel(PrintStream out) {
			this.out = out;
		}
	}
}
