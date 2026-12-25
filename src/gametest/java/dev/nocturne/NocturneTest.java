package dev.nocturne;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import java.util.List;

/** Checks the lyric parsers, then plays a made up song in a real world and takes screenshots. */
public class NocturneTest implements FabricClientGameTest {
	private static final Music.Track SONG = new Music.Track("Midnight Drive", "Nocturne Radio", "Test", 192_000, "");
	private static final Lyrics LYRICS = Lyrics.parseLrc("[00:10.00] Let the music light up the sky\n[00:14.00] And the stars will sing along tonight\n[00:18.00] Hey\n[00:22.00]");

	private static void check(boolean ok, String what) {
		if (!ok) throw new AssertionError(what);
	}

	private static void parsers() {
		check(LYRICS.lines().size() == 3, "lrc line count");
		check(LYRICS.lines().getFirst().words().size() == 7, "lrc words");
		check(LYRICS.indexAt(9_999) == -1 && LYRICS.indexAt(10_000) == 0 && LYRICS.indexAt(15_000) == 1, "line lookup");
		Lyrics sync = Lyrics.parseWordSync("""
			version: '1.0'
			lines:
			- text: We'd make out: loud
			  start_ms: 7080
			  end_ms: 9967
			  words:
			  - text: 'We''d '
			    start_ms: 7122
			  - text: 'make '
			    start_ms: 7297
			  - text: "out: "
			    start_ms: 7478
			  - text: loud
			    start_ms: 7665
			- text: No word timing here but a long line that
			    goes on
			  start_ms: 11000
			  end_ms: 14000
			plain: |-
			  - text: not a lyric
			""");
		check(sync.lines().size() == 2, "yaml line count " + sync);
		check(sync.lines().get(0).text().equals("We'd make out: loud"), "yaml quoting " + sync);
		check(sync.lines().get(0).wordAt(7_300) == 1 && sync.lines().get(0).end() == 9967, "yaml timing " + sync);
		check(sync.lines().get(1).text().endsWith("that goes on"), "yaml folded text " + sync);
		check(Lyrics.parseWordSync("").lines().isEmpty() && Lyrics.parseLrc("").lines().isEmpty(), "empty input");
	}

	/** Colours crash the game outside 0 to 1, which happened when letters were wider than their word. */
	private static void layouts(ClientGameTestContext ctx) {
		List<String> words = List.of("I", "a", "Hey", "illicit", "Tili", "wow", "WWWW", "don't", "...", "fi", "żółć", "日本語", "Привет", "🎵", "", "supercalifragilistic");
		ctx.runOnClient(mc -> {
			float old = 0;
			for (Lyrics3D.Look look : Lyrics3D.LOOKS) {
				for (String word : words) {
					float letters = 0;
					for (int cp : word.codePoints().toArray()) letters += mc.font.width(Ui.styled(Character.toString(cp), look.font()));
					if (!word.isEmpty()) old = Math.max(old, letters / mc.font.width(Ui.styled(word, look.font())));
					for (Lyrics3D.Glyph g : Lyrics3D.layout(List.of(word), look)) check(g.blend() >= 0 && g.blend() <= 1, word + " " + look.name() + " " + g.blend());
				}
			}
			Nocturne.LOG.info("TEST layouts ok, letters were up to {} times the word", old);
		});
	}

	private static void play(long at) {
		Music.track = SONG;
		Music.lyrics = LYRICS;
		Music.sync = Music.Sync.SYNCED;
		Music.changedAt = System.nanoTime() - (at < 5000 ? 1_500_000_000L : 60_000_000_000L);
		Music.update(SONG, false, at, System.nanoTime());
	}

	/** Needs a player called "spotify" on the bus, see test/fake_player.py. */
	private static void realPlayer(ClientGameTestContext ctx) {
		ctx.waitFor(mc -> Music.track != null && Music.sync != Music.Sync.LOADING, 600);
		Nocturne.LOG.info("TEST player: {} {} lines {} at {}", Music.track, Music.sync, Music.lyrics.lines().size(), Music.position());
		check(Music.track.title().equals("The One That Got Away") && Music.track.lengthMs() == 227_000, "track " + Music.track);
		check(Music.playing && Math.abs(Music.position() - 60_000) < 40_000, "position " + Music.position());
		check(Music.sync == Music.Sync.SYNCED && Music.lyrics.lines().size() > 20, "lyrics " + Music.sync);
		long before = Music.position();
		ctx.waitTicks(20);
		check(Music.position() > before, "position moves");
		Music.control("play-pause");
		ctx.waitFor(mc -> !Music.playing, 100);
		Music.control("next");
		ctx.waitFor(mc -> Music.track != null && Music.track.title().equals("Second song"), 100);
		if (System.getenv("FAKE_ART") != null) ctx.waitFor(mc -> Music.newArt != null || Music.hasArt, 100);
		Nocturne.LOG.info("TEST player controls work");
	}

	/** Left click at a spot of the menu's 640x360 canvas, which is 3 times smaller than the test window. */
	private static void click(ClientGameTestContext ctx, int x, int y) {
		ctx.getInput().setCursorPos(x * 3, y * 3);
		ctx.waitTicks(3);
		ctx.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		ctx.waitTicks(45);
		Nocturne.LOG.info("TEST click {},{} focused {} fps {} screen {}", x, y, ctx.<Boolean, RuntimeException>computeOnClient(mc -> mc.isWindowActive()),
			ctx.<Integer, RuntimeException>computeOnClient(mc -> mc.getFps()), ctx.<String, RuntimeException>computeOnClient(mc -> String.valueOf(mc.gui.screen())));
	}

	private static void clicks(ClientGameTestContext ctx) {
		Config.INSTANCE.sky = "Aurora";
		MenuScreen.showPage(MenuScreen.Page.SKIES);
		ctx.getInput().pressKey(Nocturne.menuKey);
		ctx.waitForScreen(MenuScreen.class);
		ctx.waitTicks(10);
		click(ctx, 470, 130); // the third sky card
		check(Config.INSTANCE.sky.equals("Galaxy"), "clicked sky is " + Config.INSTANCE.sky);
		ctx.getInput().scroll(-3);
		ctx.waitTicks(10);
		ctx.takeScreenshot("menu_skies_scrolled");
		click(ctx, 225, 103); // Lyrics in the sidebar
		boolean before = Config.INSTANCE.lyricsOn;
		click(ctx, 600, 126); // Show lyrics
		check(Config.INSTANCE.lyricsOn != before, "toggle");
		click(ctx, 600, 126);
		check(Config.INSTANCE.lyricsOn == before, "toggle back");
		click(ctx, 225, 166); // Performance
		click(ctx, 507, 133); // middle of the render distance slider
		int distance = ctx.<Integer, RuntimeException>computeOnClient(mc -> mc.options.renderDistance().get());
		check(distance >= 16 && distance <= 18, "slider set " + distance);
		click(ctx, 613, 25); // X
		ctx.waitFor(mc -> mc.gui.screen() == null, 100);
		ctx.getInput().pressKey(Nocturne.menuKey);
		ctx.waitForScreen(MenuScreen.class);
		ctx.waitTicks(3);
		ctx.getInput().pressKey(Nocturne.menuKey);
		ctx.waitFor(mc -> mc.gui.screen() == null, 100);
		Nocturne.LOG.info("TEST clicks work");
	}

	private static void fps(ClientGameTestContext ctx) {
		ctx.runOnClient(mc -> {
			mc.options.enableVsync().set(false);
			mc.options.framerateLimit().set(260);
			mc.player.setXRot(-60);
		});
		Config.INSTANCE.lyricsOn = false;
		for (String sky : new String[] {"", "Saturn", "Aurora", "Nebula", "Black Hole", "Sakura"}) {
			Config.INSTANCE.skyOn = !sky.isEmpty();
			Config.INSTANCE.sky = sky;
			ctx.waitTicks(45);
			Nocturne.LOG.info("TEST fps {}: {}", sky.isEmpty() ? "vanilla sky" : sky, ctx.<Integer, RuntimeException>computeOnClient(mc -> mc.getFps()));
		}
		Config.INSTANCE.skyOn = true;
		Config.INSTANCE.lyricsOn = true;
	}

	@Override
	public void runTest(ClientGameTestContext ctx) {
		parsers();
		if (System.getenv("NOCTURNE_FAKE_PLAYER") != null) realPlayer(ctx);
		Music.paused = true;
		Config cfg = Config.INSTANCE;
		ctx.getInput().resizeWindow(1920, 1080);
		try (TestSingleplayerContext world = ctx.worldBuilder().create()) {
			world.getServer().runCommand("give @a totem_of_undying");
			world.getServer().runCommand("give @a obsidian");
			world.getServer().runCommand("give @a respawn_anchor");
			world.getServer().runCommand("execute as @a at @s run setblock ~-2 ~ ~5 obsidian");
			world.getServer().runCommand("execute as @a at @s run setblock ~2 ~ ~5 respawn_anchor[charges=4]");
			world.getServer().runCommand("execute as @a at @s run summon end_crystal ~ ~ ~6");
			ctx.runOnClient(mc -> mc.player.setYRot(0));
			ctx.waitTicks(150); // until the advancement popups are gone

			layouts(ctx);
			play(12_000);
			ctx.takeScreenshot("lyrics_front");
			for (Sky sky : new Sky[] {Sky.SATURN, Sky.AURORA, Sky.METEORS, Sky.ECLIPSE}) {
				cfg.sky = sky.label;
				cfg.lyricsOn = false;
				ctx.runOnClient(mc -> {
					mc.player.setXRot(-28);
					mc.player.setYRot(180);
				});
				ctx.waitTicks(3);
				ctx.takeScreenshot("sky_" + sky.name().toLowerCase());
			}
			cfg.lyricsOn = true;
			cfg.sky = "Aurora";
			cfg.inSky = true;
			Music.lyrics = Lyrics.NONE;
			ctx.waitTicks(3);
			play(15_500);
			ctx.waitTicks(3);
			ctx.takeScreenshot("lyrics_sky");
			cfg.inSky = false;
			cfg.wordByWord = false;
			cfg.look = 4;
			ctx.waitTicks(5);
			ctx.takeScreenshot("lyrics_whole_line");
			cfg.wordByWord = true;

			play(12_000);
			for (MenuScreen.Page page : MenuScreen.Page.values()) {
				MenuScreen.showPage(page);
				ctx.setScreen(MenuScreen::new);
				ctx.waitTicks(12);
				ctx.takeScreenshot("menu_" + page.name().toLowerCase());
			}
			ctx.setScreen(() -> null);

			cfg.crystal = "Aqua";
			cfg.totem = "Amethyst";
			cfg.obsidian = "Outline White";
			cfg.anchor = "Neon";
			ctx.runOnClient(mc -> Styles.apply());
			ctx.waitTicks(5);
			ctx.waitFor(mc -> mc.gui.overlay() == null, 1200);
			ctx.runOnClient(mc -> {
				mc.player.setXRot(5);
				mc.player.setYRot(0);
			});
			ctx.waitTicks(40);
			ctx.takeScreenshot("styles_world");
			clicks(ctx);
			if (System.getenv("NOCTURNE_FPS") != null) fps(ctx);
		}
	}
}
