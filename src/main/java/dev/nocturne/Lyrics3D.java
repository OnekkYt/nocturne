package dev.nocturne;

import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

import java.util.ArrayList;
import java.util.List;

/** Draws the lyrics as curved text in the world. */
public final class Lyrics3D {
	public record Look(String name, String font, int from, int to) {}

	public static final Look[] LOOKS = {
		new Look("Lavender", "poppins", 0xC4A2FF, 0xFFFFFF),
		new Look("Dreamy", "kaushan", 0xFFFFFF, 0xFFB8D9),
		new Look("Fire", "bebas", 0xFFD34D, 0xFF4B1F),
		new Look("Comic", "comic", 0xFFF08A, 0xFFB347),
		new Look("Script", "pacifico", 0xFF7AC6, 0xC79BFF),
		new Look("Ice", "poppins", 0x7FE3FF, 0xFFFFFF),
		new Look("Neon", "orbitron", 0x3DFFD0, 0xFF4FD8),
		new Look("Pop", "bangers", 0xFFE14D, 0x4DE1FF),
		new Look("Pixel", "pixel", 0xFFFFFF, 0xB9A7E8),
	};

	private static final int FULL_BRIGHT = 0xF000F0;
	private static final float WRAP = 115;

	// Where the current line hangs, chosen when it appears.
	private static Object shown;
	private static float yaw, pitch, roll;
	private static Vec3 center = Vec3.ZERO;

	private Lyrics3D() {}

	/** One letter: position in font units from the middle of the text. */
	record Glyph(Component text, float x, float y, int word, float blend) {}

	private static List<Glyph> cachedGlyphs = List.of();
	private static Object cachedFor;
	private static int cachedLook = -1;

	public static void render(LevelRenderContext ctx) {
		Config cfg = Config.INSTANCE;
		Music.Track track = Music.track;
		if (!cfg.lyricsOn || track == null || Minecraft.getInstance().gui.hud.isHidden()) return;
		CameraRenderState camera = ctx.levelState().cameraRenderState;
		Lyrics lyrics = Music.lyrics;
		long t = Music.lyricTime();

		int i = lyrics.indexAt(t);
		Lyrics.Line line = i < 0 ? null : lyrics.lines().get(i);
		long next = i + 1 < lyrics.lines().size() ? lyrics.lines().get(i + 1).start() : Long.MAX_VALUE;
		long hideAt = line == null ? 0 : Math.min(line.end() + 900, next);
		if (line != null && t < hideAt) {
			place(line, camera);
			float fade = Math.min(1, (hideAt - t) / 200F);
			drawLine(ctx, camera, line, t, fade);
			return;
		}

		float intro = (System.nanoTime() - Music.changedAt) / 1e9F;
		if (cfg.songIntro && Music.playing && intro < 5) {
			place(track, camera);
			drawIntro(ctx, camera, track, Math.min(1, Math.min(intro / 0.5F, (5 - intro) / 0.6F)));
		}
	}

	private static void place(Object what, CameraRenderState camera) {
		Config cfg = Config.INSTANCE;
		boolean fresh = what != shown;
		if (fresh) {
			shown = what;
			int h = what.hashCode() * 0x9E3779B9;
			roll = ((h >>> 8 & 255) / 255F - 0.5F) * 14;
			center = camera.pos;
		}
		if (cfg.inSky) {
			if (fresh) {
				yaw = camera.yRot;
				pitch = -32;
			}
			center = camera.pos;
		} else if (cfg.followView || fresh) {
			// Eases after the camera so the text feels like it floats.
			float speed = fresh ? 1 : 0.35F;
			yaw = Mth.rotLerp(speed, yaw, camera.yRot);
			pitch = Mth.lerp(speed, pitch, camera.xRot - 9);
			if (cfg.followView) center = camera.pos;
		}
	}

	private static void drawLine(LevelRenderContext ctx, CameraRenderState camera, Lyrics.Line line, long t, float fade) {
		Look look = LOOKS[Config.INSTANCE.look];
		if (cachedFor != line || cachedLook != Config.INSTANCE.look) {
			cachedFor = line;
			cachedLook = Config.INSTANCE.look;
			cachedGlyphs = layout(line.words().stream().map(Lyrics.Word::text).toList(), look);
		}
		int active = line.wordAt(t);
		PoseStack pose = begin(ctx, camera);
		for (Glyph g : cachedGlyphs) {
			float age = (t - line.words().get(g.word).start()) / 1000F;
			boolean sung = age >= 0;
			if (!sung && Config.INSTANCE.wordByWord) continue;
			float in = sung ? Math.min(1, age / 0.16F) : 0;
			float alpha = fade * (Config.INSTANCE.wordByWord ? 0.2F + 0.8F * in : 0.38F + 0.62F * in);
			float pop = sung ? 1 + 0.3F * (1 - in) * (1 - in) : 1;
			float lift = g.word == active ? 1.6F * in : 0;
			int color = ARGB.linearLerp(g.blend, look.from | 0xFF000000, look.to | 0xFF000000);
			if (!sung) color = ARGB.linearLerp(0.45F, color, 0xFF6E6A8C);
			glyph(ctx.submitNodeCollector(), pose, g.text, g.x, g.y - lift, pop, color, alpha, sung);
		}
		pose.popPose();
	}

	private static void drawIntro(LevelRenderContext ctx, CameraRenderState camera, Music.Track track, float alpha) {
		Look look = LOOKS[Config.INSTANCE.look];
		PoseStack pose = begin(ctx, camera);
		introRow(ctx, pose, "NOW PLAYING", "poppins", -13, 0.45F, 0xE6DCFF, 0xE6DCFF, alpha);
		introRow(ctx, pose, shorten(track.title()), look.font, 0, 1.05F, look.from, look.to, alpha);
		introRow(ctx, pose, shorten(track.artist()), "poppins", 13, 0.6F, 0xFFFFFF, 0xDDD3F5, alpha);
		pose.popPose();
	}

	private static String shorten(String s) {
		return s.length() > 34 ? s.substring(0, 33).strip() + "…" : s;
	}

	private static void introRow(LevelRenderContext ctx, PoseStack pose, String text, String font, float y, float scale, int from, int to, float alpha) {
		Font f = Minecraft.getInstance().font;
		float x = -f.width(Ui.styled(text, font)) * scale / 2;
		int n = text.codePointCount(0, text.length()), i = 0;
		for (int cp : text.codePoints().toArray()) {
			Component c = Ui.styled(Character.toString(cp), font);
			float w = f.width(c) * scale;
			glyph(ctx.submitNodeCollector(), pose, c, x + w / 2, y, scale, ARGB.linearLerp(i++ / (float) n, from | 0xFF000000, to | 0xFF000000), alpha, true);
			x += w;
		}
	}

	private static float distance() {
		// Close by, so walls rarely get in front of it. Text that stays behind needs more room.
		if (!Config.INSTANCE.inSky) return Config.INSTANCE.followView ? 2 : 5;
		// Stay in front of the fog at short render distances.
		return Math.min(90, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16 * 0.55F);
	}

	private static PoseStack begin(LevelRenderContext ctx, CameraRenderState camera) {
		PoseStack pose = ctx.poseStack();
		pose.pushPose();
		pose.translate(center.x - camera.pos.x, center.y - camera.pos.y, center.z - camera.pos.z);
		float rad = Mth.DEG_TO_RAD;
		pose.last().rotate(new Quaternionf().rotationYXZ(Mth.PI - yaw * rad, -pitch * rad, roll * rad));
		return pose;
	}

	private static void glyph(SubmitNodeCollector out, PoseStack pose, Component text, float x, float y, float size, int rgb, float alpha, boolean lit) {
		Config cfg = Config.INSTANCE;
		float dist = distance();
		// Font units to blocks: the text fills the same angle at every distance.
		float unit = dist * (cfg.inSky ? 0.0098F : 0.0062F) * cfg.size;
		float w = Minecraft.getInstance().font.width(text);
		var seq = text.getVisualOrderText();
		Font.DisplayMode mode = Font.DisplayMode.NORMAL;
		pose.pushPose();
		pose.last().rotate(new Quaternionf().rotationY(-x * unit / dist));
		pose.translate(0, -y * unit, -dist);
		float s = unit * size;
		pose.scale(s, -s, s);
		float tx = -w / 2, ty = -4.5F;
		if (cfg.glow && lit && alpha > 0.7F) {
			int glow = ARGB.color((int) (alpha * 34), rgb);
			for (int i = 0; i < 6; i++) {
				float a = i * Mth.TWO_PI / 6;
				pose.pushPose();
				pose.translate(0, 0, -0.06F - 0.01F * i);
				out.order(1).submitText(pose, tx + Mth.cos(a) * 0.9F, ty + Mth.sin(a) * 0.9F, seq, false, mode, FULL_BRIGHT, glow, 0, 0);
				pose.popPose();
			}
		}
		pose.pushPose();
		pose.translate(0, 0, -0.03F);
		out.order(2).submitText(pose, tx + 0.45F, ty + 0.45F, seq, false, mode, FULL_BRIGHT, ARGB.color((int) (alpha * 190), ARGB.scaleRGB(rgb, 0.38F)), 0, 0);
		pose.popPose();
		out.order(3).submitText(pose, tx, ty, seq, false, mode, FULL_BRIGHT, ARGB.color((int) (alpha * 255), rgb), 0, 0);
		pose.popPose();
	}

	static List<Glyph> layout(List<String> words, Look look) {
		Font font = Minecraft.getInstance().font;
		float space = 4;
		float[] widths = new float[words.size()];
		for (int i = 0; i < widths.length; i++) {
			// Letters are placed one by one and each width is rounded up, so add those up instead of measuring the word.
			for (int cp : words.get(i).codePoints().toArray()) widths[i] += font.width(Ui.styled(Character.toString(cp), look.font));
		}

		List<int[]> rows = new ArrayList<>();
		int first = 0;
		float w = 0;
		for (int i = 0; i < widths.length; i++) {
			if (i > first && w + space + widths[i] > WRAP) {
				rows.add(new int[] {first, i});
				first = i;
				w = 0;
			}
			w += (i > first ? space : 0) + widths[i];
		}
		rows.add(new int[] {first, widths.length});

		List<Glyph> glyphs = new ArrayList<>();
		for (int r = 0; r < rows.size(); r++) {
			int from = rows.get(r)[0], to = rows.get(r)[1];
			float total = space * (to - from - 1);
			for (int i = from; i < to; i++) total += widths[i];
			float x = -total / 2, y = (r - (rows.size() - 1) / 2F) * 13;
			for (int i = from; i < to; i++) {
				int start = glyphs.size();
				float at = x;
				for (int cp : words.get(i).codePoints().toArray()) {
					Component c = Ui.styled(Character.toString(cp), look.font);
					float cw = font.width(c);
					glyphs.add(new Glyph(c, at + cw / 2, y, i, widths[i] == 0 ? 0 : (at + cw / 2 - x) / widths[i]));
					at += cw;
				}
				x += widths[i] + space;
			}
		}
		return glyphs;
	}
}
