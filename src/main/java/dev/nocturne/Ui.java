package dev.nocturne;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import org.joml.Matrix3x2f;

import java.awt.image.BufferedImage;

/** Rounded shapes, fonts and icons shared by the menu and the HUD. */
public final class Ui {
	private static final RenderPipeline ROUND = shape("round", null);
	private static final RenderPipeline RING = shape("ring", "RING");
	private static final RenderPipeline GLOW = shape("glow", "GLOW");
	private static final RenderPipeline ROUND_TEX = RenderPipelines.register(base("round_tex")
		.withBindGroupLayout(BindGroupLayouts.SAMPLER0).withFragmentShader(Nocturne.id("core/round_tex")).build());

	static final Identifier ART = Nocturne.id("cover");

	private Ui() {}

	/** Pipelines have to exist before the shaders are loaded. */
	static void init() {}

	private static RenderPipeline.Builder base(String name) {
		return RenderPipeline.builder(RenderPipelines.GLOBALS_SNIPPET)
			.withLocation(Nocturne.id("pipeline/" + name))
			.withBindGroupLayout(BindGroupLayouts.PROJECTION)
			.withBindGroupLayout(BindGroupLayouts.DYNAMIC_TRANSFORMS)
			.withVertexShader("core/position_tex_color")
			.withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
			.withVertexBinding(0, DefaultVertexFormat.POSITION_TEX_COLOR)
			.withPrimitiveTopology(PrimitiveTopology.QUADS)
			.withCull(false);
	}

	private static RenderPipeline shape(String name, String define) {
		RenderPipeline.Builder b = base(name).withFragmentShader(Nocturne.id("core/round"));
		if (define != null) b.withShaderDefine(define);
		return RenderPipelines.register(b.build());
	}

	/** A box of four quads, one per corner. top and bottom are the colours of the vertical gradient. */
	private record Box(RenderPipeline pipeline, TextureSetup textureSetup, Matrix3x2f pose, float x, float y, float w, float h, float r,
		int top, int bottom, ScreenRectangle scissorArea, ScreenRectangle bounds) implements GuiElementRenderState {
		@Override
		public void buildVertices(VertexConsumer out) {
			float cx = x + w / 2, cy = y + h / 2, u = 1 - w / 2 / r, v = 1 - h / 2 / r;
			int middle = ARGB.linearLerp(0.5F, top, bottom);
			quad(out, x, y, cx, cy, 1, 1, u, v, top, middle);
			quad(out, cx, y, x + w, cy, u, 1, 1, v, top, middle);
			quad(out, x, cy, cx, y + h, 1, v, u, 1, middle, bottom);
			quad(out, cx, cy, x + w, y + h, u, v, 1, 1, middle, bottom);
		}

		private void quad(VertexConsumer out, float x0, float y0, float x1, float y1, float u0, float v0, float u1, float v1, int c0, int c1) {
			out.addVertexWith2DPose(pose, x0, y0).setUv(u0, v0).setColor(c0);
			out.addVertexWith2DPose(pose, x0, y1).setUv(u0, v1).setColor(c1);
			out.addVertexWith2DPose(pose, x1, y1).setUv(u1, v1).setColor(c1);
			out.addVertexWith2DPose(pose, x1, y0).setUv(u1, v0).setColor(c0);
		}
	}

	/** One textured quad with fractional coordinates. */
	private record Quad(RenderPipeline pipeline, TextureSetup textureSetup, Matrix3x2f pose, float x, float y, float w, float h,
		float u0, float v0, float u1, float v1, int color, ScreenRectangle scissorArea, ScreenRectangle bounds) implements GuiElementRenderState {
		@Override
		public void buildVertices(VertexConsumer out) {
			out.addVertexWith2DPose(pose, x, y).setUv(u0, v0).setColor(color);
			out.addVertexWith2DPose(pose, x, y + h).setUv(u0, v1).setColor(color);
			out.addVertexWith2DPose(pose, x + w, y + h).setUv(u1, v1).setColor(color);
			out.addVertexWith2DPose(pose, x + w, y).setUv(u1, v0).setColor(color);
		}
	}

	private static ScreenRectangle bounds(GuiGraphicsExtractor g, float x, float y, float w, float h) {
		int x0 = (int) Math.floor(x), y0 = (int) Math.floor(y);
		ScreenRectangle r = new ScreenRectangle(x0, y0, (int) Math.ceil(x + w) - x0, (int) Math.ceil(y + h) - y0).transformMaxBounds(g.pose());
		ScreenRectangle clip = g.scissorStack.peek();
		return clip == null ? r : clip.intersection(r);
	}

	private static void box(GuiGraphicsExtractor g, RenderPipeline p, float x, float y, float w, float h, float r, int top, int bottom) {
		ScreenRectangle b = bounds(g, x, y, w, h);
		if (b == null || w <= 0 || h <= 0) return;
		r = Math.min(r, Math.min(w, h) / 2);
		g.guiRenderState.addGuiElement(new Box(p, TextureSetup.noTexture(), new Matrix3x2f(g.pose()), x, y, w, h, r, top, bottom, g.scissorStack.peek(), b));
	}

	static void round(GuiGraphicsExtractor g, float x, float y, float w, float h, float r, int color) {
		box(g, ROUND, x, y, w, h, r, color, color);
	}

	static void round(GuiGraphicsExtractor g, float x, float y, float w, float h, float r, int top, int bottom) {
		box(g, ROUND, x, y, w, h, r, top, bottom);
	}

	static void ring(GuiGraphicsExtractor g, float x, float y, float w, float h, float r, int color) {
		box(g, RING, x, y, w, h, r, color, color);
	}

	/** Soft light around a box. */
	static void glow(GuiGraphicsExtractor g, float x, float y, float w, float h, float spread, int color) {
		box(g, GLOW, x - spread, y - spread, w + spread * 2, h + spread * 2, spread * 1.6F, color, color);
	}

	/** Translucent card with a light edge. */
	static void glass(GuiGraphicsExtractor g, float x, float y, float w, float h, float r, float hover) {
		round(g, x, y, w, h, r, ARGB.linearLerp(hover, 0x8C2C2836, 0xB0443A5C), ARGB.linearLerp(hover, 0x8C1C1924, 0xB02C2540));
		ring(g, x, y, w, h, r, ARGB.linearLerp(hover, 0x44B4A8D8, 0xAA000000 | Config.INSTANCE.accent & 0xFFFFFF));
	}

	static void sky(GuiGraphicsExtractor g, Sky sky, float x, float y, float w, float h, float r, float zoom) {
		ScreenRectangle b = bounds(g, x, y, w, h);
		if (b == null) return;
		int packed = ARGB.color(255, Math.round(255 * r / (w / 2)), Math.round(255 * r / (h / 2)), (int) (zoom * 255));
		g.guiRenderState.addGuiElement(new Quad(sky.preview, TextureSetup.noTexture(), new Matrix3x2f(g.pose()), x, y, w, h, -1, -1, 1, 1, packed, g.scissorStack.peek(), b));
	}

	/** Draws part of a texture. tint 0xFFFFFFFF keeps its colours. */
	static void texture(GuiGraphicsExtractor g, Identifier id, float x, float y, float w, float h, float u0, float v0, float u1, float v1, int tint) {
		ScreenRectangle b = bounds(g, x, y, w, h);
		if (b == null) return;
		AbstractTexture t = Minecraft.getInstance().getTextureManager().getTexture(id);
		g.guiRenderState.addGuiElement(new Quad(RenderPipelines.GUI_TEXTURED, TextureSetup.singleTexture(t.getTextureView(), t.getSampler()),
			new Matrix3x2f(g.pose()), x, y, w, h, u0, v0, u1, v1, tint, g.scissorStack.peek(), b));
	}

	/** The album cover, or a music note while there is none. */
	static void cover(GuiGraphicsExtractor g, float x, float y, float size, float r) {
		uploadArt();
		if (!Music.hasArt) {
			round(g, x, y, size, size, r, accent(0xFF, 0.75F), accent(0xFF, 0.4F));
			icon(g, Icon.LYRICS, x + size * 0.25F, y + size * 0.25F, size * 0.5F, 0xFFFFFFFF);
			return;
		}
		ScreenRectangle b = bounds(g, x, y, size, size);
		if (b == null) return;
		AbstractTexture t = Minecraft.getInstance().getTextureManager().getTexture(ART);
		TextureSetup setup = TextureSetup.singleTexture(t.getTextureView(), RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
		g.guiRenderState.addGuiElement(new Quad(ROUND_TEX, setup, new Matrix3x2f(g.pose()), x, y, size, size, 0, 0, 1, 1,
			ARGB.color(255, Math.min(255, Math.round(255 * r / (size / 2))), 255, 255), g.scissorStack.peek(), b));
	}

	private static void uploadArt() {
		BufferedImage img = Music.newArt;
		if (img == null) return;
		Music.newArt = null;
		register(ART, img);
		Music.hasArt = true;
	}

	static void register(Identifier id, BufferedImage img) {
		NativeImage pixels = new NativeImage(img.getWidth(), img.getHeight(), false);
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth(); x++) pixels.setPixel(x, y, img.getRGB(x, y));
		}
		DynamicTexture texture = new DynamicTexture(id::toString, pixels);
		texture.upload();
		Minecraft.getInstance().getTextureManager().register(id, texture);
	}

	static int accent(int alpha, float brightness) {
		return ARGB.color(alpha, ARGB.scaleRGB(Config.INSTANCE.accent | 0xFF000000, brightness));
	}

	static Component styled(String text, String font) {
		return Component.literal(text).withStyle(s -> s.withFont(new FontDescription.Resource(Nocturne.id(font))));
	}

	static String menuFont() {
		return Config.INSTANCE.pixelFont ? "pixel" : "poppins";
	}

	static float width(String text, String font, float size) {
		return Minecraft.getInstance().font.width(styled(text, font)) * size / 10;
	}

	/** y is the top of the text, size its height. */
	static void text(GuiGraphicsExtractor g, String text, String font, float x, float y, float size, int color) {
		g.pose().pushMatrix();
		g.pose().translate(x, y + size * 0.13F);
		g.pose().scale(size / 10);
		g.text(Minecraft.getInstance().font, styled(text, sharp(g, font)), 0, 0, color, false);
		g.pose().popMatrix();
	}

	/** The font files come in several resolutions, small text needs the one closest to its size on screen. */
	private static String sharp(GuiGraphicsExtractor g, String font) {
		if (!font.equals("pixel") && !font.equals("poppins")) return font;
		float pixels = (float) Math.hypot(g.pose().m00(), g.pose().m01()) * Minecraft.getInstance().getWindow().getGuiScale();
		return pixels < 2.3F ? font + "_2" : pixels < 3.4F ? font + "_3" : pixels < 4.8F ? font + "_4" : pixels < 6.8F ? font + "_6" : font;
	}

	static void text(GuiGraphicsExtractor g, String text, float x, float y, float size, int color) {
		text(g, text, menuFont(), x, y, size, color);
	}

	/** Cuts the text with an ellipsis when it is too wide. */
	static void fit(GuiGraphicsExtractor g, String text, float x, float y, float size, float maxWidth, int color) {
		String s = text;
		while (s.length() > 1 && width(s, menuFont(), size) > maxWidth) {
			s = text.substring(0, text.offsetByCodePoints(s.length() - (s.endsWith("…") ? 1 : 0), -1)).stripTrailing() + "…";
		}
		text(g, s, x, y, size, color);
	}

	static String clock(long ms) {
		return ms / 60000 + ":" + String.format("%02d", ms / 1000 % 60);
	}

	enum Icon {
		HOME("...##...", "..####..", ".######.", "########", ".######.", ".##..##.", ".##..##.", ".##..##."),
		SKIES("..###..#", ".###....", "###...#.", "###.....", "###.....", "####...#", ".######.", "..####.."),
		LYRICS("..######", "..######", "..#....#", "..#....#", "..#....#", "###..###", "###..###", "##...##."),
		STYLES("......##", ".....###", "....###.", "#..###..", "##.##...", ".###....", "..##....", "##..#..."),
		HUD("########", "#......#", "#.####.#", "#......#", "#.##...#", "########", "...##...", "..####.."),
		SPEED("....##..", "...##...", "..##....", ".######.", "...##...", "..##....", ".##.....", ".#......"),
		SETTINGS("...##...", ".######.", ".##..##.", "##....##", "##....##", ".##..##.", ".######.", "...##..."),
		INFO("..####..", ".###.##.", "########", "###.####", "###.####", "###.####", ".##.###.", "..####.."),
		PLAY(".##.....", ".####...", ".######.", ".#######", ".#######", ".######.", ".####...", ".##....."),
		PAUSE(".##..##.", ".##..##.", ".##..##.", ".##..##.", ".##..##.", ".##..##.", ".##..##.", ".##..##."),
		NEXT("#...#.##", "##..####", "###.####", "########", "########", "###.####", "##..####", "#...#.##"),
		PREVIOUS("##.#...#", "####..##", "####.###", "########", "########", "####.###", "####..##", "##.#...#"),
		CLOSE("#......#", "##....##", ".##..##.", "..####..", "..####..", ".##..##.", "##....##", "#......#"),
		MOON("..####..", ".###....", "###.....", "###.....", "###.....", "###....#", ".######.", "..####..");

		final String[] rows;

		Icon(String... rows) {
			this.rows = rows;
		}
	}

	static void icon(GuiGraphicsExtractor g, Icon icon, float x, float y, float size, int color) {
		g.pose().pushMatrix();
		g.pose().translate(x, y);
		g.pose().scale(size / 8);
		for (int r = 0; r < 8; r++) {
			String row = icon.rows[r];
			for (int c = 0; c < 8; c++) {
				if (row.charAt(c) != '#') continue;
				int end = c;
				while (end < 8 && row.charAt(end) == '#') end++;
				g.fill(c, r, end, r + 1, color);
				c = end;
			}
		}
		g.pose().popMatrix();
	}

	/** Little dancing bars. They are an animation, not measured from the sound. */
	static void bars(GuiGraphicsExtractor g, float x, float y, float w, float h, int count, int color) {
		double t = Music.playing ? Music.position() / 1000.0 : 0;
		float step = w / count;
		for (int i = 0; i < count; i++) {
			float v = Music.playing ? (float) (0.5 + 0.28 * Math.sin(t * (5 + i % 3) + i * 1.7) + 0.2 * Math.sin(t * 9.3 + i * 2.9)) : 0.18F;
			float bh = Math.max(step * 0.6F, h * Math.clamp(v, 0.1F, 1F));
			round(g, x + i * step, y + h - bh, step * 0.62F, bh, step * 0.31F, color);
		}
	}
}
