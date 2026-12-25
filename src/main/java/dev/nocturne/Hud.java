package dev.nocturne;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.util.Mth;

/** The top bar: FPS, the song with its lyrics, ping. */
final class Hud {
	private static final float H = 15, Y = 4, CENTER = 210;
	private static final String FONT = "poppins";
	private static float scroll;

	private Hud() {}

	static void register() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.BOSS_BAR, Nocturne.id("top_bar"), (g, delta) -> draw(g));
		HudElementRegistry.replaceElement(VanillaHudElements.BOSS_BAR, old -> (g, delta) -> {
			g.pose().pushMatrix();
			if (visible()) g.pose().translate(0, H + 3);
			old.extractRenderState(g, delta);
			g.pose().popMatrix();
		});
	}

	private static boolean visible() {
		Minecraft mc = Minecraft.getInstance();
		return Config.INSTANCE.topBar && mc.player != null && !mc.debugEntries.isOverlayVisible();
	}

	private static void pill(GuiGraphicsExtractor g, float x, float w) {
		Ui.round(g, x, Y, w, H, H / 2, 0xC8141019, 0xC80C0A12);
		Ui.ring(g, x, Y, w, H, H / 2, 0x66A79BD0);
	}

	private static void draw(GuiGraphicsExtractor g) {
		if (!visible()) return;
		Minecraft mc = Minecraft.getInstance();
		float w = Math.min(CENTER, g.guiWidth() - 130), x = (g.guiWidth() - w) / 2F;

		String fps = mc.getFps() + " FPS";
		float fw = Ui.width(fps, FONT, 7) + 14;
		pill(g, x - 5 - fw, fw);
		Ui.text(g, fps, FONT, x - 5 - fw + 7, Y + 3.7F, 7, 0xFFFFFFFF);

		PlayerInfo info = mc.getConnection() == null ? null : mc.getConnection().getPlayerInfo(mc.player.getUUID());
		int ping = info == null ? 0 : info.getLatency();
		String ms = ping + " ms";
		float pw = Ui.width(ms, FONT, 7) + 26;
		pill(g, x + w + 5, pw);
		int strength = ping < 60 ? 3 : ping < 150 ? 2 : 1;
		int color = strength == 3 ? 0xFF6FE39A : strength == 2 ? 0xFFF5CF5B : 0xFFF0685F;
		for (int i = 0; i < 3; i++) {
			float h = 2.5F + i * 2;
			Ui.round(g, x + w + 13 + i * 2.8F, Y + 10.7F - h, 2, h, 0.8F, i < strength ? color : 0x44FFFFFF);
		}
		Ui.text(g, ms, FONT, x + w + 24, Y + 3.7F, 7, 0xFFFFFFFF);

		pill(g, x, w);
		song(g, x, w);
	}

	private static void song(GuiGraphicsExtractor g, float x, float w) {
		Music.Track track = Music.track;
		if (track == null) {
			Ui.icon(g, Ui.Icon.LYRICS, x + 5, Y + 4, 7, 0xFF8F87A8);
			Ui.text(g, "No music playing", FONT, x + 17, Y + 3.7F, 7, 0xFF8F87A8);
			return;
		}
		Ui.cover(g, x + 2.5F, Y + 2.5F, H - 5, (H - 5) / 2);
		String time = Ui.clock(Music.position());
		Ui.text(g, time, FONT, x + 16, Y + 4, 6.5F, 0xFFB9AFD6);
		Ui.bars(g, x + w - 17, Y + 4, 10, 7, 4, Ui.accent(255, 1.25F));

		float left = x + 18 + Ui.width("0:00", FONT, 6.5F) + 3, right = x + w - 21, room = right - left;
		g.enableScissor(Mth.floor(left), (int) Y, Mth.ceil(right), (int) (Y + H));
		long t = Music.lyricTime();
		Lyrics lyrics = Music.lyrics;
		int i = lyrics.indexAt(t);
		Lyrics.Line line = i < 0 ? null : lyrics.lines().get(i);
		if (line == null || t > line.end() + 2500) {
			String text = track.artist().isBlank() ? track.title() : track.title() + " · " + track.artist();
			Ui.text(g, text, FONT, left, Y + 3.7F, 7, 0xFFFFFFFF);
			scroll = 0;
		} else {
			words(g, line, t, left, room);
		}
		g.disableScissor();
	}

	private static void words(GuiGraphicsExtractor g, Lyrics.Line line, long t, float left, float room) {
		int active = line.wordAt(t);
		float space = 2.6F, total = 0, activeMiddle = 0;
		float[] widths = new float[line.words().size()];
		for (int i = 0; i < widths.length; i++) {
			widths[i] = Ui.width(line.words().get(i).text(), FONT, 7);
			if (i == active) activeMiddle = total + widths[i] / 2;
			total += widths[i] + space;
		}
		float target = total <= room ? 0 : Mth.clamp(activeMiddle - room / 2, 0, total - room);
		scroll = active <= 0 ? target : Mth.lerp(0.12F, scroll, target);
		float x = left - scroll;
		for (int i = 0; i < widths.length; i++) {
			if (i == active) Ui.round(g, x - 2, Y + 2.2F, widths[i] + 4, H - 4.4F, 4, Ui.accent(255, 0.95F));
			Ui.text(g, line.words().get(i).text(), FONT, x, Y + 3.7F, 7, i <= active ? 0xFFFFFFFF : 0xFF8780A3);
			x += widths[i] + space;
		}
	}
}
