package dev.nocturne;

import java.io.ByteArrayInputStream;
import java.util.Base64;
import java.util.function.Predicate;
import javax.imageio.ImageIO;

/** Reads and controls player.html, open in a browser on Windows. Started by .github/workflows/build.yml. */
public class WindowsMediaTest {
	private static String[] waitFor(String what, Predicate<String[]> ok) throws Exception {
		String[] f = {};
		for (int i = 0; i < 60; i++) {
			f = WindowsMedia.send("metadata").split(Music.SEP, -1);
			if (f.length == 7 && ok.test(f)) {
				System.out.println("ok: " + what + " | " + f[0] + " " + f[1] + " " + f[2] + " " + f[3] + " | " + f[4] + " | " + f[5] + " | cover " + f[6].length());
				return f;
			}
			Thread.sleep(500);
		}
		throw new AssertionError(what + ", last answer: " + String.join(" | ", f));
	}

	private static int colour(String[] f) throws Exception {
		byte[] bytes = Base64.getDecoder().decode(f[6].substring(f[6].indexOf(',') + 1));
		var image = ImageIO.read(new ByteArrayInputStream(bytes));
		return image.getRGB(image.getWidth() / 2, image.getHeight() / 2);
	}

	public static void main(String[] args) throws Exception {
		waitFor("first song", f -> f[0].equals("Playing") && f[3].equals("The One That Got Away – żółć 日本") && f[4].equals("Katy Perry")); // browsers do not pass on the album
		waitFor("length", f -> Math.abs(Long.parseLong(f[2]) - 227_000_000L) < 1_000_000);
		int red = colour(waitFor("cover", f -> !f[6].isEmpty()));
		if ((red >> 16 & 255) < 200 || (red & 255) > 60) throw new AssertionError("cover colour " + Integer.toHexString(red));
		long before = Long.parseLong(waitFor("position", f -> Long.parseLong(f[1]) > 25_000_000)[1]);
		Thread.sleep(3000);
		long moved = Long.parseLong(waitFor("position again", f -> true)[1]) - before;
		if (moved < 2_000_000 || moved > 5_000_000) throw new AssertionError("position moved " + moved + " in 3 seconds");
		WindowsMedia.send("play-pause");
		waitFor("paused", f -> f[0].equals("Paused"));
		WindowsMedia.send("play-pause");
		waitFor("playing", f -> f[0].equals("Playing"));
		WindowsMedia.send("next");
		waitFor("next", f -> f[3].equals("Second song"));
		int blue = colour(waitFor("second cover", f -> !f[6].isEmpty()));
		if ((blue & 255) < 200 || (blue >> 16 & 255) > 60) throw new AssertionError("second cover colour " + Integer.toHexString(blue));
		WindowsMedia.send("previous");
		waitFor("previous", f -> f[4].equals("Katy Perry"));
		System.out.println("Windows music reading works");
	}
}
