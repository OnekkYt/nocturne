package dev.nocturne;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import javax.imageio.ImageIO;

/** What is playing right now, read from any desktop player through playerctl or, on Windows, WindowsMedia. */
public final class Music {
	public static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
		.followRedirects(HttpClient.Redirect.NORMAL)
		.executor(Executors.newCachedThreadPool(Thread.ofPlatform().daemon().name("nocturne-http-", 0).factory())).build();
	private static final ExecutorService WORK = Executors.newFixedThreadPool(2, Thread.ofPlatform().daemon().name("nocturne-work-", 0).factory());
	static final String SEP = "\u001f";

	public enum Sync { LOADING, SYNCED, NONE, OFFLINE }

	public record Track(String title, String artist, String album, long lengthMs, String artUrl) {
		boolean sameSong(Track o) {
			return o != null && title.equals(o.title) && artist.equals(o.artist);
		}
	}

	public static volatile Track track;
	public static volatile boolean playing;
	public static volatile Lyrics lyrics = Lyrics.NONE;
	public static volatile Sync sync = Sync.NONE;
	/** 128x128, taken by the render thread and set back to null. */
	public static volatile BufferedImage newArt;
	public static volatile boolean hasArt;
	/** System.nanoTime() of the last song change. */
	public static volatile long changedAt;
	public static volatile boolean unavailable;

	private static volatile long basePos, baseNanos;
	/** Set by the self test so it never touches the real player. */
	static volatile boolean paused;

	private Music() {}

	public static long position() {
		long ms = basePos + (playing ? (System.nanoTime() - baseNanos) / 1_000_000 : 0);
		Track t = track;
		return t != null && t.lengthMs > 0 ? Math.clamp(ms, 0, t.lengthMs) : Math.max(ms, 0);
	}

	/** Position used for lyrics, with the user's timing offset. */
	public static long lyricTime() {
		return position() + Config.INSTANCE.offsetMs;
	}

	public static void start() {
		Thread.ofPlatform().daemon().name("nocturne-music").start(() -> {
			while (true) {
				try {
					if (!paused) poll();
					Thread.sleep(playing ? 500 : 1000);
				} catch (InterruptedException e) {
					return;
				} catch (java.io.IOException e) {
					if (!unavailable) Nocturne.LOG.warn("The music player cannot be read, music is off", e);
					unavailable = true;
					sleepQuietly(30_000);
				} catch (Exception e) {
					Nocturne.LOG.warn("Reading the music player failed", e);
					sleepQuietly(5_000);
				}
			}
		});
	}

	private static void sleepQuietly(long ms) {
		try {
			Thread.sleep(ms);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private static String playerctl(String... args) throws Exception {
		String[] cmd = new String[args.length + 3];
		cmd[0] = "playerctl";
		cmd[1] = "-p";
		cmd[2] = "spotify,%any";
		System.arraycopy(args, 0, cmd, 3, args.length);
		Process p = new ProcessBuilder(cmd).redirectError(ProcessBuilder.Redirect.DISCARD).start();
		p.getOutputStream().close();
		try {
			if (!p.waitFor(2, TimeUnit.SECONDS)) return "";
			return new String(p.getInputStream().readAllBytes(), StandardCharsets.UTF_8).replace("\n", ""); // strip() would eat empty fields at the end
		} finally {
			p.destroyForcibly();
		}
	}

	private static synchronized void poll() throws Exception {
		long before = System.nanoTime();
		String out = WindowsMedia.WINDOWS ? WindowsMedia.send("metadata") : playerctl("metadata", "--format",
			String.join(SEP, "{{status}}", "{{position}}", "{{mpris:length}}", "{{title}}", "{{artist}}", "{{album}}", "{{mpris:artUrl}}"));
		unavailable = false;
		String[] f = out.split(SEP, -1);
		if (paused) return;
		if (f.length < 7 || f[3].isBlank()) {
			playing = false;
			track = null;
			lyrics = Lyrics.NONE;
			sync = Sync.NONE;
			hasArt = false;
			return;
		}
		update(new Track(f[3], f[4], f[5], number(f[2]) / 1000, f[6]), f[0].equals("Playing"), number(f[1]) / 1000, (before + System.nanoTime()) / 2);
	}

	private static long number(String s) {
		try {
			return (long) Double.parseDouble(s);
		} catch (NumberFormatException e) {
			return 0;
		}
	}

	static void update(Track now, boolean isPlaying, long pos, long atNanos) {
		boolean newSong = !now.sameSong(track);
		// Small differences are only measuring noise, following them would make the words jitter.
		long guess = basePos + (playing ? (atNanos - baseNanos) / 1_000_000 : 0);
		if (newSong || isPlaying != playing || Math.abs(guess - pos) > 200) {
			basePos = pos;
			baseNanos = atNanos;
		}
		playing = isPlaying;
		Track old = track;
		track = now;
		if (newSong) {
			lyrics = Lyrics.NONE;
			sync = Sync.LOADING;
			changedAt = System.nanoTime();
			WORK.execute(() -> loadLyrics(now));
		}
		if (newSong || old == null || !now.artUrl.equals(old.artUrl)) {
			hasArt = false;
			WORK.execute(() -> loadArt(now));
		}
	}

	private static void loadLyrics(Track t) {
		Lyrics found = Lyrics.NONE;
		Sync result;
		try {
			found = Lyrics.fetch(t.title, t.artist, t.album, t.lengthMs);
			result = found.lines().isEmpty() ? Sync.NONE : Sync.SYNCED;
		} catch (Exception e) {
			Nocturne.LOG.warn("Could not load lyrics", e);
			result = Sync.OFFLINE;
		}
		if (t.sameSong(track)) {
			lyrics = found;
			sync = result;
		}
	}

	private static void loadArt(Track t) {
		try {
			URI uri = URI.create(t.artUrl);
			byte[] bytes;
			if ("https".equals(uri.getScheme())) {
				HttpRequest request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(15)).build();
				try (InputStream in = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream()).body()) {
					bytes = in.readNBytes(8 << 20);
				}
			} else if ("data".equals(uri.getScheme())) {
				bytes = Base64.getDecoder().decode(t.artUrl.substring(t.artUrl.indexOf(',') + 1));
			} else if ("file".equals(uri.getScheme())) {
				bytes = Files.readAllBytes(Path.of(uri));
			} else {
				return;
			}
			BufferedImage src = ImageIO.read(new ByteArrayInputStream(bytes));
			if (src == null || !t.sameSong(track)) return;
			int side = Math.min(src.getWidth(), src.getHeight());
			int x = (src.getWidth() - side) / 2, y = (src.getHeight() - side) / 2;
			BufferedImage out = new BufferedImage(128, 128, BufferedImage.TYPE_INT_ARGB);
			Graphics2D g = out.createGraphics();
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			g.drawImage(src, 0, 0, 128, 128, x, y, x + side, y + side, null);
			g.dispose();
			newArt = out;
		} catch (Exception e) {
			Nocturne.LOG.debug("No album cover for {}", t.title, e);
		}
	}

	/** play-pause, next or previous */
	public static void control(String command) {
		WORK.execute(() -> {
			try {
				if (WindowsMedia.WINDOWS) WindowsMedia.send(command);
				else playerctl(command);
				if (!paused) poll();
			} catch (Exception e) {
				Nocturne.LOG.warn("Player command {} failed", command, e);
			}
		});
	}
}
