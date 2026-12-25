package dev.nocturne;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Asks Windows what is playing through one hidden PowerShell that stays open, see windows_media.ps1. */
final class WindowsMedia {
	static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");
	private static Process process;
	private static BufferedReader answers;
	private static String cover = "";

	private WindowsMedia() {}

	/** "metadata" gives the same fields as playerctl in Music, other commands give an empty string. */
	static synchronized String send(String command) throws IOException {
		if (process == null || !process.isAlive()) start();
		process.getOutputStream().write((command + "\n").getBytes(StandardCharsets.US_ASCII));
		process.getOutputStream().flush();
		String line = answers.readLine();
		if (line == null || line.startsWith("fatal ")) {
			process.destroyForcibly();
			throw new IOException("Windows media info is not available: " + line);
		}
		if (line.startsWith("error ")) throw new IllegalStateException(line);
		int last = line.lastIndexOf(Music.SEP) + 1;
		if (last == 0) return line;
		// The cover is big, so it is only sent when it changes.
		if (!line.startsWith("=", last)) cover = line.substring(last);
		return line.substring(0, last) + cover;
	}

	private static void start() throws IOException {
		String script;
		try (InputStream in = WindowsMedia.class.getResourceAsStream("/assets/nocturne/windows_media.ps1")) {
			script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		process = new ProcessBuilder("powershell.exe", "-NoLogo", "-NoProfile", "-NonInteractive", "-Command", script)
			.redirectError(ProcessBuilder.Redirect.DISCARD).start();
		answers = process.inputReader(StandardCharsets.UTF_8);
	}
}
