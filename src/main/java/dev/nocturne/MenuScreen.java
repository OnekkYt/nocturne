package dev.nocturne;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/**
 * The glass menu. Everything is laid out on a 640x360 canvas that is scaled to the window,
 * and redrawn every frame: drawing a control also registers where it can be clicked.
 */
public class MenuScreen extends Screen {
	enum Page {
		OVERVIEW("Overview", "Welcome to Nocturne!", Ui.Icon.HOME),
		SKIES("Skies", Sky.values().length + " animated skies.", Ui.Icon.SKIES),
		LYRICS("Lyrics", "Song lyrics in 3D, in front of you or in the sky.", Ui.Icon.LYRICS),
		STYLES("Styles", "Recolor crystals, totems, obsidian and anchors.", Ui.Icon.STYLES),
		HUD("HUD", "Top bar, glass hotbar and accent color.", Ui.Icon.HUD),
		PERFORMANCE("Performance", "Graphics presets and quick options.", Ui.Icon.SPEED),
		SETTINGS("Settings", "Menu and keys.", Ui.Icon.SETTINGS),
		INFORMATION("Information", "About this mod.", Ui.Icon.INFO);

		final String title, subtitle;
		final Ui.Icon icon;

		Page(String title, String subtitle, Ui.Icon icon) {
			this.title = title;
			this.subtitle = subtitle;
			this.icon = icon;
		}
	}

	private static final int WHITE = 0xFFF4F1FF, SOFT = 0xFFB7ADD6, DIM = 0xFF827A9E, GREEN = 0xFF6FE39A;
	private static final float LEFT = 282, WIDTH = 336, TOP = 54, BOTTOM = 341;
	private static final int[] ACCENTS = {0x8B5CF6, 0x3B82F6, 0x22C7D6, 0x34D17B, 0xF5B93B, 0xF9743B, 0xEF4466, 0xEC5FB8};

	private record Hot(float x, float y, float w, float h, Runnable click, DoubleConsumer drag) {
		boolean has(double mx, double my) {
			return mx >= x && my >= y && mx < x + w && my < y + h;
		}
	}

	private static Page page = Page.OVERVIEW;
	private static Styles.Kind kind = Styles.Kind.CRYSTAL;
	private static Runnable undoPreset;

	private final long opened = System.nanoTime();
	private long pageOpened = opened, lastFrame = opened;
	private final List<Hot> hots = new ArrayList<>();
	private final Map<String, Float> hovers = new HashMap<>();
	private Hot dragging;
	private float mx, my, y, scroll, scrollTarget, contentHeight, frame;
	private boolean clipped;
	private GuiGraphicsExtractor g;

	public MenuScreen() {
		super(Component.literal("Nocturne"));
	}

	static void showPage(Page p) {
		page = p;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		if (minecraft.level == null) extractPanorama(graphics, a);
		extractBlurredBackground(graphics);
	}

	private float scale() {
		return Math.min(width / 640F, height / 360F);
	}

	private float toX(double x) {
		return (float) ((x - (width - 640 * scale()) / 2) / scale());
	}

	private float toY(double y) {
		return (float) ((y - (height - 360 * scale()) / 2) / scale());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		g = graphics;
		mx = toX(mouseX);
		my = toY(mouseY);
		long now = System.nanoTime();
		frame = Math.min((now - lastFrame) / 1e9F, 0.1F);
		lastFrame = now;
		hots.clear();

		float in = ease((now - opened) / 0.22e9F);
		g.pose().pushMatrix();
		g.pose().translate((width - 640 * scale()) / 2, (height - 360 * scale()) / 2 + (1 - in) * 14);
		g.pose().scale(scale());

		songCard();

		Ui.glow(g, 172, 12, 456, 336, 16, 0x50000000);
		Ui.round(g, 172, 12, 456, 336, 8, 0xE61D1A26, 0xE6120F19);
		Ui.ring(g, 172, 12, 456, 336, 8, 0x77A396D0);
		sidebar();
		Ui.text(g, page.title, LEFT, 19, 13, WHITE);
		Ui.text(g, page.subtitle, LEFT, 34, 7, DIM);
		round("close", 606, 18, 14, 14, 4, this::onClose);
		Ui.icon(g, Ui.Icon.CLOSE, 610, 22, 6, SOFT);
		Ui.round(g, LEFT, 47, WIDTH, 0.7F, 0.3F, 0x44A396D0);

		float slide = (1 - ease((now - pageOpened) / 0.2e9F)) * 10;
		scrollTarget = Mth.clamp(scrollTarget, 0, Math.max(0, contentHeight - (BOTTOM - TOP)));
		scroll = Mth.lerp(1 - (float) Math.exp(-18 * frame), scroll, scrollTarget);
		g.enableScissor((int) LEFT - 4, (int) TOP - 2, (int) (LEFT + WIDTH) + 4, (int) BOTTOM);
		clipped = true;
		y = TOP - scroll + slide;
		switch (page) {
			case OVERVIEW -> overview();
			case SKIES -> skies();
			case LYRICS -> lyrics();
			case STYLES -> styles();
			case HUD -> hud();
			case PERFORMANCE -> performance();
			case SETTINGS -> settings();
			case INFORMATION -> information();
		}
		contentHeight = y - (TOP - scroll + slide);
		clipped = false;
		g.disableScissor();
		float view = BOTTOM - TOP;
		if (contentHeight > view + 1) {
			float bar = view * view / contentHeight;
			Ui.round(g, 622, TOP + (view - bar) * scroll / (contentHeight - view), 2, bar, 1, 0x66B4A8D8);
		}
		g.pose().popMatrix();
	}

	private static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
		return 1 - (1 - t) * (1 - t) * (1 - t);
	}

	// ---- controls ----

	/** Registers a clickable area and returns how strongly it is hovered, 0 to 1. */
	private float hot(String id, float x, float yy, float w, float h, Runnable click, DoubleConsumer drag) {
		Hot hot = new Hot(x, yy, w, h, click, drag);
		boolean inView = !clipped || my >= TOP && my < BOTTOM;
		if (!clipped || yy < BOTTOM && yy + h > TOP) hots.add(hot);
		float target = inView && hot.has(mx, my) ? 1 : 0;
		return hovers.merge(page + id, target, (old, t) -> Mth.lerp(1 - (float) Math.exp(-16 * frame), old, t));
	}

	private void round(String id, float x, float yy, float w, float h, float r, Runnable click) {
		Ui.glass(g, x, yy, w, h, r, hot(id, x, yy, w, h, click, null));
	}

	private void section(String title) {
		Ui.icon(g, Ui.Icon.PLAY, LEFT + 2, y + 2.5F, 4, Ui.accent(255, 1.2F));
		Ui.text(g, title, LEFT + 9, y, 8, SOFT);
		y += 13;
	}

	private void label(String title, String sub, float x, float yy, float h) {
		if (sub.isEmpty()) {
			Ui.text(g, title, x, yy + h / 2 - 4.5F, 8, WHITE);
		} else {
			Ui.text(g, title, x, yy + 3, 8, WHITE);
			Ui.text(g, sub, x, yy + 13, 6, DIM);
		}
	}

	private static void save(Runnable change) {
		change.run();
		Config.INSTANCE.save();
	}

	private void toggle(String title, String sub, BooleanSupplier on, Consumer<Boolean> set) {
		float h = sub.isEmpty() ? 18 : 23;
		round(title, LEFT, y, WIDTH, h, 4, () -> save(() -> set.accept(!on.getAsBoolean())));
		label(title, sub, LEFT + 8, y, h);
		float t = hovers.merge(page + title + "#", on.getAsBoolean() ? 1F : 0F, (old, v) -> Mth.lerp(1 - (float) Math.exp(-18 * frame), old, v));
		float x = LEFT + WIDTH - 30, yy = y + h / 2 - 5.5F;
		Ui.round(g, x, yy, 22, 11, 5.5F, ARGB.linearLerp(t, 0xFF3A3548, Ui.accent(255, 1)));
		Ui.round(g, x + 1.5F + 11 * t, yy + 1.5F, 8, 8, 4, 0xFFFFFFFF);
		y += h + 4;
	}

	private void choice(String title, String value, Runnable previous, Runnable next) {
		float h = 18, x = LEFT + WIDTH - 126;
		Ui.glass(g, LEFT, y, WIDTH, h, 4, 0);
		label(title, "", LEFT + 8, y, h);
		round(title + "<", x, y + 3, 14, 12, 3, () -> save(previous));
		round(title + ">", x + 106, y + 3, 14, 12, 3, () -> save(next));
		Ui.text(g, "<", x + 5, y + 5, 8, SOFT);
		Ui.text(g, ">", x + 111, y + 5, 8, SOFT);
		Ui.text(g, value, x + 60 - Ui.width(value, Ui.menuFont(), 8) / 2, y + 4.5F, 8, WHITE);
		y += h + 4;
	}

	private void slider(String title, String value, float amount, DoubleConsumer set) {
		float h = 18, x = LEFT + WIDTH - 170, w = 118;
		Ui.glass(g, LEFT, y, WIDTH, h, 4, 0);
		label(title, "", LEFT + 8, y, h);
		amount = Mth.clamp(amount, 0, 1);
		float hover = hot(title, x - 4, y, w + 8, h, null, v -> set.accept(Mth.clamp((v - x) / w, 0, 1)));
		Ui.round(g, x, y + h / 2 - 1.5F, w, 3, 1.5F, 0xFF3A3548);
		Ui.round(g, x, y + h / 2 - 1.5F, Math.max(3, w * amount), 3, 1.5F, Ui.accent(255, 1.1F));
		float k = 7 + hover * 1.5F;
		Ui.round(g, x + w * amount - k / 2, y + h / 2 - k / 2, k, k, k / 2, 0xFFFFFFFF);
		Ui.text(g, value, LEFT + WIDTH - 8 - Ui.width(value, Ui.menuFont(), 8), y + 4.5F, 8, SOFT);
		y += h + 4;
	}

	private void button(String text, float x, float yy, float w, float h, boolean strong, Runnable click) {
		float hover = hot(text, x, yy, w, h, click, null);
		if (strong) {
			Ui.round(g, x, yy, w, h, 4, Ui.accent(255, 0.85F + 0.2F * hover), Ui.accent(255, 0.65F + 0.2F * hover));
			Ui.ring(g, x, yy, w, h, 4, 0x55FFFFFF);
		} else {
			Ui.glass(g, x, yy, w, h, 4, hover);
		}
		Ui.text(g, text, x + w / 2 - Ui.width(text, Ui.menuFont(), 8) / 2, yy + h / 2 - 4.5F, 8, WHITE);
	}

	private void note(String text) {
		Ui.text(g, text, LEFT + 8, y, 6.5F, DIM);
		y += 11;
	}

	// ---- frame ----

	private void sidebar() {
		Ui.round(g, 177, 17, 96, 326, 7, 0x662E2A3A, 0x66211D2B);
		Ui.ring(g, 177, 17, 96, 326, 7, 0x33A396D0);
		Ui.icon(g, Ui.Icon.MOON, 184, 24, 14, Ui.accent(255, 1.25F));
		Ui.text(g, "Nocturne", 202, 23, 11, WHITE);
		Ui.text(g, "Music in your sky.", 202, 34, 5.5F, DIM);
		float yy = 52;
		for (Page p : Page.values()) {
			boolean here = p == page;
			float hover = hot("nav" + p, 181, yy, 88, 18, () -> open(p), null);
			if (here) {
				Ui.glow(g, 181, yy, 88, 18, 6, Ui.accent(0x50, 1));
				Ui.round(g, 181, yy, 88, 18, 4, Ui.accent(0xB0, 0.75F), Ui.accent(0xB0, 0.5F));
				Ui.ring(g, 181, yy, 88, 18, 4, Ui.accent(255, 1.1F));
			} else if (hover > 0.02F) {
				Ui.round(g, 181, yy, 88, 18, 4, ARGB.color((int) (hover * 40), 0xFFFFFF));
			}
			int color = here ? WHITE : ARGB.linearLerp(hover, SOFT, WHITE);
			Ui.icon(g, p.icon, 187 + hover, yy + 5, 8, here ? 0xFFFFFFFF : color);
			Ui.text(g, p.title, 200 + hover, yy + 4.5F, 8, color);
			yy += 21;
		}
		Ui.round(g, 182, 322, 86, 0.6F, 0.3F, 0x33A396D0);
		Ui.text(g, "Nocturne v" + version(), 184, 328, 6.5F, DIM);
	}

	private void open(Page p) {
		if (page == Page.STYLES && p != Page.STYLES) Styles.apply();
		page = p;
		scroll = scrollTarget = 0;
		pageOpened = System.nanoTime();
	}

	private static String version() {
		return FabricLoader.getInstance().getModContainer("nocturne").orElseThrow().getMetadata().getVersion().getFriendlyString();
	}

	/** Cover, record, lyrics and player buttons left of the panel. */
	private void songCard() {
		Music.Track track = Music.track;
		float x = 12, w = 146;
		if (track == null) {
			Ui.text(g, Music.unavailable ? WindowsMedia.WINDOWS ? "Cannot read your music" : "playerctl is not installed" : "Nothing is playing", x, 40, 10, WHITE);
			Ui.text(g, Music.unavailable ? WindowsMedia.WINDOWS ? "This needs Windows 10 (1809) or newer." : "The mod needs it to see your music." : "Start a song in Spotify.", x, 54, 7, SOFT);
			return;
		}
		float turn = (Music.position() % 6000) / 6000F * Mth.TWO_PI, cx = x + 88, cy = 78;
		g.pose().pushMatrix();
		g.pose().translate(cx, cy);
		g.pose().rotate(turn);
		Ui.round(g, -42, -42, 84, 84, 42, 0xFF0C0B0F);
		for (int i = 0; i < 5; i++) Ui.ring(g, -40 + i * 4, -40 + i * 4, 80 - i * 8, 80 - i * 8, 40 - i * 4, 0x30FFFFFF);
		Ui.cover(g, -16, -16, 32, 16);
		Ui.round(g, -2, -2, 4, 4, 2, 0xFF0C0B0F);
		g.pose().popMatrix();
		Ui.glow(g, x, 32, 92, 92, 8, 0x70000000);
		Ui.cover(g, x, 32, 92, 5);

		Ui.fit(g, track.title(), x, 134, 11, w, WHITE);
		Ui.fit(g, track.artist(), x, 148, 7.5F, w, SOFT);
		Lyrics lyrics = Music.lyrics;
		int at = lyrics.indexAt(Music.lyricTime());
		float yy = 166;
		for (int i = Math.max(at, 0); i < Math.min(lyrics.lines().size(), Math.max(at, 0) + 4); i++) {
			int color = i == at ? WHITE : ARGB.color(170 - 45 * (i - Math.max(at, 0)), SOFT);
			yy = wrap(lyrics.lines().get(i).text(), x, yy, 8, w, color) + 4;
		}
		if (lyrics.lines().isEmpty()) Ui.text(g, syncText(), x, yy, 7.5F, DIM);

		Ui.bars(g, x, 292, w, 14, 32, 0xCCFFFFFF);
		player("card", x, 312, 24, true);
	}

	private float wrap(String text, float x, float yy, float size, float w, int color) {
		StringBuilder row = new StringBuilder();
		for (String word : text.split(" ")) {
			if (!row.isEmpty() && Ui.width(row + " " + word, Ui.menuFont(), size) > w) {
				Ui.text(g, row.toString(), x, yy, size, color);
				yy += size + 2;
				row.setLength(0);
			}
			row.append(row.isEmpty() ? "" : " ").append(word);
		}
		Ui.text(g, row.toString(), x, yy, size, color);
		return yy + size + 2;
	}

	private static String syncText() {
		return switch (Music.sync) {
			case LOADING -> "Looking for lyrics...";
			case SYNCED -> "Lyrics synced";
			case NONE -> "No synced lyrics";
			case OFFLINE -> "Lyrics service not reachable";
		};
	}

	private void player(String id, float x, float yy, float size, boolean white) {
		float small = size * 0.8F, dy = (size - small) / 2;
		round(id + "prev", x, yy + dy, small, small, 4, () -> Music.control("previous"));
		Ui.icon(g, Ui.Icon.PREVIOUS, x + small * 0.32F, yy + dy + small * 0.32F, small * 0.36F, WHITE);
		float px = x + small + 6;
		float hover = hot(id + "play", px, yy, size, size, () -> Music.control("play-pause"), null);
		Ui.round(g, px, yy, size, size, white ? size / 2 : 5, white ? 0xFFFFFFFF : Ui.accent(255, 1 + 0.15F * hover));
		Ui.icon(g, Music.playing ? Ui.Icon.PAUSE : Ui.Icon.PLAY, px + size * 0.3F, yy + size * 0.3F, size * 0.4F, white ? 0xFF15121C : 0xFFFFFFFF);
		float nx = px + size + 6;
		round(id + "next", nx, yy + dy, small, small, 4, () -> Music.control("next"));
		Ui.icon(g, Ui.Icon.NEXT, nx + small * 0.32F, yy + dy + small * 0.32F, small * 0.36F, WHITE);
	}

	private void nowPlaying() {
		Music.Track track = Music.track;
		Ui.glass(g, LEFT, y, WIDTH, 44, 5, 0);
		Ui.cover(g, LEFT + 6, y + 6, 32, 4);
		float x = LEFT + 45;
		if (track == null) {
			Ui.text(g, "Nothing is playing", x, y + 9, 9, WHITE);
			Ui.text(g, "Start a song in Spotify or your browser.", x, y + 21, 7, DIM);
		} else {
			Ui.fit(g, track.title(), x, y + 5, 9, 180, WHITE);
			Ui.fit(g, track.artist(), x, y + 16, 7, 180, SOFT);
			boolean synced = Music.sync == Music.Sync.SYNCED;
			String state = syncText();
			float sw = Ui.width(state, Ui.menuFont(), 6);
			Ui.round(g, x, y + 26, sw + 8, 8.5F, 4, synced ? 0x552A9D5C : 0x55565066);
			Ui.text(g, state, x + 4, y + 27, 6, synced ? GREEN : SOFT);
			Ui.text(g, Ui.clock(Music.position()) + " / " + Ui.clock(track.lengthMs()), x + sw + 14, y + 27, 6, DIM);
			float w = WIDTH - 45 - 8;
			Ui.round(g, x, y + 38, w, 2, 1, 0xFF3A3548);
			if (track.lengthMs() > 0) Ui.round(g, x, y + 38, Math.max(2, w * Music.position() / track.lengthMs()), 2, 1, Ui.accent(255, 1.2F));
			player("now", LEFT + WIDTH - 72, y + 9, 20, false);
		}
		y += 50;
	}

	// ---- pages ----

	private void overview() {
		Ui.sky(g, Sky.SATURN, LEFT, y, WIDTH, 62, 6, 1);
		Ui.ring(g, LEFT, y, WIDTH, 62, 6, 0x66A396D0);
		Ui.icon(g, Ui.Icon.MOON, LEFT + 14, y + 20, 22, Ui.accent(255, 1.3F));
		Ui.text(g, "Nocturne", LEFT + 44, y + 18, 15, WHITE);
		Ui.text(g, "Skies · Lyrics · Styles", LEFT + 44, y + 36, 7.5F, SOFT);
		y += 69;
		Page[] cards = {Page.SKIES, Page.LYRICS, Page.STYLES, Page.PERFORMANCE, Page.HUD, Page.SETTINGS};
		String[] text = {"Aurora, Black Hole, Sakura and more.", "Your lyrics float in the sky.", "Crystals, totems, obsidian, anchors.",
			"FPS and graphics presets.", "Top bar and glass hotbar.", "Menu font and keys."};
		float w = (WIDTH - 12) / 3, h = 48;
		for (int i = 0; i < cards.length; i++) {
			Page p = cards[i];
			float x = LEFT + i % 3 * (w + 6), yy = y + i / 3 * (h + 6);
			round("card" + p, x, yy, w, h, 5, () -> open(p));
			Ui.round(g, x + 6, yy + 6, 14, 14, 3.5F, Ui.accent(0x80, 0.7F));
			Ui.icon(g, p.icon, x + 9, yy + 9, 8, 0xFFFFFFFF);
			Ui.text(g, p.title, x + 25, yy + 8.5F, 8.5F, WHITE);
			wrap(text[i], x + 7, yy + 25, 6.5F, w - 14, DIM);
		}
		y += 2 * (h + 6) + 2;
		Ui.text(g, "Now playing", LEFT + 2, y, 7, SOFT);
		y += 11;
		nowPlaying();
	}

	private void skies() {
		Config c = Config.INSTANCE;
		toggle("Custom sky", "Works in the Overworld and the End.", () -> c.skyOn, v -> c.skyOn = v);
		toggle("Hide clouds", "", () -> c.hideClouds, v -> c.hideClouds = v);
		y += 2;
		float w = (WIDTH - 18) / 4, h = 58;
		Sky[] all = Sky.values();
		for (int i = 0; i < all.length; i++) {
			Sky s = all[i];
			float x = LEFT + i % 4 * (w + 6), yy = y + i / 4 * (h + 6);
			boolean chosen = c.skyOn && s == Sky.current();
			float hover = hot("sky" + s, x, yy, w, h, () -> save(() -> {
				c.sky = s.label;
				c.skyOn = true;
			}), null);
			if (yy > BOTTOM || yy + h < TOP) continue;
			if (chosen) Ui.glow(g, x, yy, w, h, 6, Ui.accent(0x90, 1));
			Ui.glass(g, x, yy, w, h, 5, hover);
			Ui.sky(g, s, x + 3, yy + 3, w - 6, h - 17, 3.5F, 0);
			Ui.text(g, s.label, x + 5, yy + h - 11.5F, 7.5F, chosen ? WHITE : SOFT);
			if (chosen) Ui.ring(g, x, yy, w, h, 5, Ui.accent(255, 1.25F));
		}
		y += (all.length + 3) / 4 * (h + 6);
	}

	private void lyrics() {
		Config c = Config.INSTANCE;
		nowPlaying();
		section("Lyrics");
		toggle("Show lyrics", "Synced lyrics while you play.", () -> c.lyricsOn, v -> c.lyricsOn = v);
		Runnable where = () -> c.inSky = !c.inSky;
		choice("Where", c.inSky ? "In the sky" : "In front of you", where, where);
		Runnable show = () -> c.wordByWord = !c.wordByWord;
		choice("Show", c.wordByWord ? "Word by word" : "Whole line", show, show);
		note(c.inSky ? "In the sky: big text up in the sky, blocks can cover it." : "In front of you: the text floats close to where you look.");
		if (!c.inSky) toggle("Follow view", "On: the lyrics turn with you. Off: they stay where they appeared.", () -> c.followView, v -> c.followView = v);
		section("Look");
		float w = (WIDTH - 12) / 3, h = 26;
		for (int i = 0; i < Lyrics3D.LOOKS.length; i++) {
			Lyrics3D.Look look = Lyrics3D.LOOKS[i];
			int index = i;
			float x = LEFT + i % 3 * (w + 6), yy = y + i / 3 * (h + 5);
			round("look" + i, x, yy, w, h, 4, () -> save(() -> c.look = index));
			if (c.look == i) Ui.ring(g, x, yy, w, h, 4, Ui.accent(255, 1.25F));
			float tw = Ui.width(look.name(), look.font(), 9);
			Ui.text(g, look.name(), look.font(), x + w / 2 - tw / 2, yy + 5, 9, 0xFF000000 | look.from());
			Ui.round(g, x + w / 2 - 9, yy + 20, 8, 1.8F, 0.9F, 0xFF000000 | look.from());
			Ui.round(g, x + w / 2 + 1, yy + 20, 8, 1.8F, 0.9F, 0xFF000000 | look.to());
		}
		y += 3 * (h + 5) + 3;
		slider("Size", Math.round(c.size * 100) + "%", (c.size - 0.5F) / 1.5F, v -> c.size = Math.round((0.5 + v * 1.5) * 20) / 20F);
		slider("Timing", (c.offsetMs > 0 ? "+" : "") + c.offsetMs + " ms", (c.offsetMs + 2000) / 4000F, v -> c.offsetMs = (int) Math.round((v * 4000 - 2000) / 50) * 50);
		note("Move Timing right if the words come too late.");
		toggle("Glow", "", () -> c.glow, v -> c.glow = v);
		toggle("Song intro", "Shows title and artist when the song changes.", () -> c.songIntro, v -> c.songIntro = v);
	}

	private void styles() {
		float tab = (WIDTH - 18) / 4;
		Styles.Kind[] kinds = Styles.Kind.values();
		for (int i = 0; i < kinds.length; i++) {
			Styles.Kind k = kinds[i];
			button(k.label, LEFT + i * (tab + 6), y, tab, 17, k == kind, () -> {
				kind = k;
				scrollTarget = 0;
			});
		}
		y += 23;
		note("Works with your resource packs. Textures reload when you leave this page.");
		float w = (WIDTH - 24) / 5, h = 62;
		List<String> all = kind.styles();
		for (int i = 0; i < all.size(); i++) {
			String style = all.get(i);
			float x = LEFT + i % 5 * (w + 6), yy = y + i / 5 * (h + 6);
			boolean chosen = kind.chosen().equals(style);
			float hover = hot("style" + style, x, yy, w, h, () -> kind.choose(style), null);
			if (yy > BOTTOM || yy + h < TOP) continue;
			Ui.glass(g, x, yy, w, h, 5, hover);
			if (chosen) Ui.ring(g, x, yy, w, h, 5, Ui.accent(255, 1.25F));
			preview(style, x + w / 2, yy + 26);
			float size = Math.min(7, 7 * (w - 6) / Ui.width(style, Ui.menuFont(), 7));
			Ui.text(g, style, x + w / 2 - Ui.width(style, Ui.menuFont(), size) / 2, yy + h - 11, size, chosen ? WHITE : SOFT);
		}
		y += (all.size() + 4) / 5 * (h + 6);
	}

	private void preview(String style, float cx, float cy) {
		switch (kind) {
			case TOTEM -> Ui.texture(g, Styles.preview(kind, style, 0), cx - 16, cy - 16, 32, 32, 0, 0, 1, 1, -1);
			case OBSIDIAN -> {
				Identifier t = Styles.preview(kind, style, 0);
				cube(cx, cy, 17, t, 1, t, new float[] {0, 0, 1, 1});
			}
			case ANCHOR -> {
				Identifier top = Styles.preview(kind, style, 0);
				var pixels = ((net.minecraft.client.renderer.texture.DynamicTexture) minecraft.getTextureManager().getTexture(top)).getPixels();
				// The top is an animation strip, show its first picture.
				cube(cx, cy, 17, top, pixels.getWidth() / (float) pixels.getHeight(), Styles.preview(kind, style, 8), new float[] {0, 0, 1, 1});
			}
			case CRYSTAL -> {
				Identifier t = Styles.preview(kind, style, 0);
				float bob = Mth.sin((System.nanoTime() - opened) / 6e8F) * 1.5F;
				// Texture is 64x32: one 8x8 face of the frame is at 8,8 and one of the core at 40,8.
				cube(cx, cy + bob, 10, t, 0, t, new float[] {40 / 64F, 8 / 32F, 48 / 64F, 16 / 32F});
				cube(cx, cy + bob, 18, t, 0, t, new float[] {8 / 64F, 8 / 32F, 16 / 64F, 16 / 32F});
			}
		}
	}

	/** Three sides of a block. topV is the used height of the top texture, 0 means it uses the side's area. */
	private void cube(float cx, float cy, float s, Identifier top, float topV, Identifier side, float[] uv) {
		float a = s * 0.866F, b = s * 0.5F;
		float[] tuv = topV == 0 ? uv : new float[] {0, 0, 1, topV};
		face(cx, cy - s, a, b, -a, b, top, tuv, 0xFFFFFFFF);
		face(cx - a, cy - b, a, b, 0, s, side, uv, 0xFFC4C4C4);
		face(cx, cy, a, -b, 0, s, side, uv, 0xFF949494);
	}

	/** A slanted square: x, y is one corner, the two vectors are its edges. */
	private void face(float x, float yy, float ux, float uy, float vx, float vy, Identifier texture, float[] uv, int tint) {
		g.pose().pushMatrix();
		g.pose().mul(new org.joml.Matrix3x2f(ux, uy, vx, vy, x, yy));
		Ui.texture(g, texture, 0, 0, 1, 1, uv[0], uv[1], uv[2], uv[3], tint);
		g.pose().popMatrix();
	}

	private void hud() {
		Config c = Config.INSTANCE;
		toggle("Top bar", "FPS, the current lyric and your ping.", () -> c.topBar, v -> c.topBar = v);
		toggle("Glass hotbar", "", () -> c.glassHotbar, v -> c.glassHotbar = v);
		section("Accent color");
		float s = 28;
		for (int i = 0; i < ACCENTS.length; i++) {
			int color = ACCENTS[i];
			float x = LEFT + 4 + i * (s + 8);
			float hover = hot("accent" + i, x, y, s, s, () -> save(() -> c.accent = color), null);
			Ui.round(g, x + 3 - hover, y + 3 - hover, s - 6 + 2 * hover, s - 6 + 2 * hover, 6, 0xFF000000 | color);
			if (c.accent == color) Ui.ring(g, x, y, s, s, 8, 0xFFFFFFFF);
		}
		y += s + 8;
	}

	private void performance() {
		Options o = minecraft.options;
		Ui.glass(g, LEFT, y, WIDTH, 40, 5, 0);
		Ui.text(g, Integer.toString(minecraft.getFps()), "poppins", LEFT + 12, y + 8, 20, WHITE);
		Ui.text(g, "FPS", LEFT + 16 + Ui.width(Integer.toString(minecraft.getFps()), "poppins", 20), y + 19, 8, DIM);
		button("PvP", LEFT + WIDTH - 164, y + 11, 48, 18, true, () -> preset(8, CloudStatus.OFF, ParticleStatus.MINIMAL, false, 260));
		button("Chill", LEFT + WIDTH - 110, y + 11, 48, 18, false, () -> preset(20, CloudStatus.FANCY, ParticleStatus.ALL, true, 120));
		button("Undo", LEFT + WIDTH - 56, y + 11, 48, 18, false, () -> {
			if (undoPreset != null) undoPreset.run();
			undoPreset = null;
		});
		y += 46;
		note("PvP: short view, no clouds, few particles. Chill: far view, everything on. Undo works until you quit.");
		section("Quick options");
		int limit = o.framerateLimit().get();
		slider("Render distance", o.renderDistance().get() + "", (o.renderDistance().get() - 2) / 30F, v -> set(o.renderDistance(), (int) Math.round(2 + v * 30)));
		slider("FPS limit", limit == 260 ? "None" : limit + "", (limit - 10) / 250F, v -> set(o.framerateLimit(), (int) Math.round(1 + v * 25) * 10));
		toggle("VSync", "", () -> o.enableVsync().get(), v -> set(o.enableVsync(), v));
		toggle("Entity shadows", "", () -> o.entityShadows().get(), v -> set(o.entityShadows(), v));
		toggle("Fewer particles", "", () -> o.particles().get() == ParticleStatus.MINIMAL, v -> set(o.particles(), v ? ParticleStatus.MINIMAL : ParticleStatus.ALL));
	}

	private <T> void set(OptionInstance<T> option, T value) {
		if (option.get().equals(value)) return;
		option.set(value);
		minecraft.options.save();
	}

	private void preset(int distance, CloudStatus clouds, ParticleStatus particles, boolean shadows, int fps) {
		Options o = minecraft.options;
		int oldDistance = o.renderDistance().get(), oldFps = o.framerateLimit().get();
		CloudStatus oldClouds = o.cloudStatus().get();
		ParticleStatus oldParticles = o.particles().get();
		boolean oldShadows = o.entityShadows().get();
		// Keep the player's own values when they click one preset after the other.
		if (undoPreset == null) undoPreset = () -> apply(oldDistance, oldClouds, oldParticles, oldShadows, oldFps);
		apply(distance, clouds, particles, shadows, fps);
	}

	private void apply(int distance, CloudStatus clouds, ParticleStatus particles, boolean shadows, int fps) {
		Options o = Minecraft.getInstance().options;
		set(o.renderDistance(), distance);
		set(o.cloudStatus(), clouds);
		set(o.particles(), particles);
		set(o.entityShadows(), shadows);
		set(o.framerateLimit(), fps);
	}

	private void settings() {
		Config c = Config.INSTANCE;
		toggle("Pixel font in the menu", "Off: a smooth, bold font.", () -> c.pixelFont, v -> c.pixelFont = v);
		section("Keys");
		key("Open this menu", Nocturne.menuKey.getTranslatedKeyMessage().getString());
		key("Next song", Nocturne.nextKey.getTranslatedKeyMessage().getString());
		key("Lyrics on/off", Nocturne.lyricsKey.getTranslatedKeyMessage().getString());
		note("Change them in Options > Controls > Key Binds.");
	}

	private void key(String title, String key) {
		Ui.glass(g, LEFT, y, WIDTH, 18, 4, 0);
		label(title, "", LEFT + 8, y, 18);
		float w = Math.max(18, Ui.width(key, Ui.menuFont(), 8) + 10);
		Ui.round(g, LEFT + WIDTH - 6 - w, y + 3, w, 12, 3, Ui.accent(0x90, 0.7F));
		Ui.text(g, key, LEFT + WIDTH - 6 - w / 2 - Ui.width(key, Ui.menuFont(), 8) / 2, y + 4.5F, 8, WHITE);
		y += 22;
	}

	private void information() {
		String[] rows = {
			"Nocturne " + version() + " for Minecraft 26.3 (Fabric)",
			"",
			"Inspired by ValenceMod. All code and skies here were made from scratch.",
			"",
			"Works with Spotify, browsers and other players that show up in the",
			"media controls of Windows, or in playerctl on Linux.",
			"",
			"Lyrics come from lrclib.net. The song's title, artist, album and length",
			"are sent there to find them. Covers load from your player's own link.",
			"",
			"Fonts: Poppins, Pixelify Sans, Pacifico, Kaushan Script, Bebas Neue,",
			"Comic Neue, Orbitron and Bangers, under the SIL Open Font License.",
		};
		for (String row : rows) {
			Ui.text(g, row, LEFT + 2, y, 7.5F, row.startsWith("Nocturne") ? WHITE : SOFT);
			y += row.isEmpty() ? 6 : 11;
		}
	}

	// ---- input ----

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) return super.mouseClicked(event, doubleClick);
		float x = toX(event.x()), yy = toY(event.y());
		for (Hot h : List.copyOf(hots).reversed()) {
			if (!h.has(x, yy) || inContent(h) && (yy < TOP || yy >= BOTTOM)) continue;
			if (h.drag != null) {
				dragging = h;
				h.drag.accept(x);
			} else {
				minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1.2F, 0.15F));
				h.click.run();
			}
			return true;
		}
		return false;
	}

	/** The close button is the only control in the panel that sits above the scrolled part. */
	private static boolean inContent(Hot h) {
		return h.x >= LEFT && h.x < 606 || h.x >= LEFT && h.y >= TOP - 10;
	}

	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (dragging == null) return false;
		dragging.drag.accept(toX(event.x()));
		return true;
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (dragging != null) Config.INSTANCE.save();
		dragging = null;
		return super.mouseReleased(event);
	}

	@Override
	public boolean mouseScrolled(double x, double yy, double scrollX, double scrollY) {
		scrollTarget -= (float) scrollY * 30;
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (Nocturne.menuKey.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		super.onClose();
		Styles.apply();
	}
}
