package dev.nocturne;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.util.ARGB;
import org.jspecify.annotations.Nullable;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Recolours crystals, totems, obsidian and anchors. The new textures are made from whatever
 * texture the game (or the player's own resource pack) already uses, so none are shipped here.
 */
public final class Styles {
	public enum Kind {
		CRYSTAL("End Crystal", "entity/end_crystal/end_crystal"),
		TOTEM("Totem", "item/totem_of_undying"),
		OBSIDIAN("Obsidian", "block/obsidian"),
		ANCHOR("Respawn Anchor", "block/respawn_anchor_top", "block/respawn_anchor_top_off", "block/respawn_anchor_bottom", "block/respawn_anchor_side0",
			"block/respawn_anchor_side1", "block/respawn_anchor_side2", "block/respawn_anchor_side3", "block/respawn_anchor_side4");

		public final String label;
		final String[] textures;

		Kind(String label, String... textures) {
			this.label = label;
			this.textures = textures;
		}

		public String chosen() {
			Config c = Config.INSTANCE;
			return switch (this) {
				case CRYSTAL -> c.crystal;
				case TOTEM -> c.totem;
				case OBSIDIAN -> c.obsidian;
				case ANCHOR -> c.anchor;
			};
		}

		public void choose(String style) {
			Config c = Config.INSTANCE;
			switch (this) {
				case CRYSTAL -> c.crystal = style;
				case TOTEM -> c.totem = style;
				case OBSIDIAN -> c.obsidian = style;
				case ANCHOR -> c.anchor = style;
			}
			c.save();
		}

		public List<String> styles() {
			List<String> all = new ArrayList<>();
			all.add("Default");
			for (Palette p : PALETTES) all.add(p.name);
			if (this == TOTEM) all.add("Mini");
			if (this == OBSIDIAN) all.addAll(List.of("Outline White", "Outline Neon"));
			return all;
		}
	}

	private record Palette(String name, int dark, int mid, int light, boolean stars) {
		Palette(String name, int dark, int mid, int light) {
			this(name, dark, mid, light, false);
		}

		int at(float v) {
			return v < 0.5F ? ARGB.linearLerp(v * 2, 0xFF000000 | dark, 0xFF000000 | mid) : ARGB.linearLerp(v * 2 - 1, 0xFF000000 | mid, 0xFF000000 | light);
		}
	}

	private static final Palette[] PALETTES = {
		new Palette("Amethyst", 0x2A0E4F, 0x9B5CFF, 0xE3CCFF), new Palette("Aqua", 0x06333F, 0x29C7E6, 0xCFF8FF),
		new Palette("Inferno", 0x4A1003, 0xFF6A1F, 0xFFD9A8), new Palette("Toxic", 0x0B3A0E, 0x4DEB4A, 0xD9FFC4),
		new Palette("Galaxy", 0x120630, 0x5A2FB8, 0xD8C4FF, true), new Palette("Frost", 0x2B4C66, 0xA9D4F2, 0xFFFFFF),
		new Palette("Gold", 0x4D3200, 0xF4BC2C, 0xFFF2B0), new Palette("Crimson", 0x33040A, 0xC8152D, 0xFF9C9C),
		new Palette("Midnight", 0x060A2B, 0x2743B8, 0xA9BEFF), new Palette("Sakura", 0x5A1B3A, 0xFF8FBF, 0xFFE6F1),
		new Palette("Void", 0x000000, 0x3C3C46, 0xC9C9D6), new Palette("Neon", 0x14052E, 0xFF2FD0, 0x3DFFF0),
		new Palette("Royal", 0x1B0B52, 0x6A3BEF, 0xFFD86B), new Palette("Ocean", 0x041E3A, 0x1979D6, 0x9CF0E8),
		new Palette("Lava", 0x1A0603, 0xE0420C, 0xFFD23D),
	};

	/** The packs of the last reload, without ours. */
	private static List<PackResources> basePacks = List.of();
	private static Set<Identifier> previews = new HashSet<>();
	private static String loaded = "";

	private Styles() {}

	private static String wanted() {
		StringBuilder s = new StringBuilder();
		for (Kind k : Kind.values()) s.append(k.chosen()).append(',');
		return s.toString();
	}

	/** Reloads the textures if another style was picked since the last load. */
	public static void apply() {
		if (!wanted().equals(loaded)) Minecraft.getInstance().reloadResourcePacks();
	}

	/** Called on every client resource reload: puts our textures on top of all packs. */
	public static List<PackResources> addPack(List<PackResources> packs) {
		basePacks = List.copyOf(packs);
		previews = new HashSet<>();
		loaded = wanted();
		Map<Identifier, byte[]> files = new HashMap<>();
		for (Kind kind : Kind.values()) {
			if (!kind.styles().contains(kind.chosen()) || kind.chosen().equals("Default")) continue;
			for (String name : kind.textures) {
				try {
					BufferedImage img = recolor(kind, kind.chosen(), name);
					if (img == null) continue;
					ByteArrayOutputStream png = new ByteArrayOutputStream();
					ImageIO.write(img, "png", png);
					files.put(path(name), png.toByteArray());
					byte[] animation = read(path(name).withSuffix(".mcmeta"));
					if (animation != null) files.put(path(name).withSuffix(".mcmeta"), animation);
				} catch (Exception e) {
					Nocturne.LOG.warn("Could not restyle {}", name, e);
				}
			}
		}
		if (files.isEmpty()) return packs;
		List<PackResources> all = new ArrayList<>(packs);
		all.add(new StylePack(files));
		return all;
	}

	private static Identifier path(String name) {
		return Identifier.withDefaultNamespace("textures/" + name + ".png");
	}

	private static byte @Nullable [] read(Identifier id) throws IOException {
		for (int i = basePacks.size() - 1; i >= 0; i--) {
			IoSupplier<InputStream> file = basePacks.get(i).getResource(PackType.CLIENT_RESOURCES, id);
			if (file != null) {
				try (InputStream in = file.get()) {
					return in.readAllBytes();
				}
			}
		}
		return null;
	}

	/** A texture for the menu. index picks one of the kind's textures. */
	public static Identifier preview(Kind kind, String style, int index) {
		Identifier id = Nocturne.id("preview/" + kind.name().toLowerCase(java.util.Locale.ROOT) + "/" + style.toLowerCase(java.util.Locale.ROOT).replace(' ', '_') + index);
		if (previews.add(id)) {
			BufferedImage img = null;
			try {
				img = recolor(kind, style, kind.textures[index]);
			} catch (Exception e) {
				Nocturne.LOG.warn("No preview for {} {}", kind, style, e);
			}
			Ui.register(id, img != null ? img : new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB));
		}
		return id;
	}

	private static @Nullable BufferedImage recolor(Kind kind, String style, String name) throws IOException {
		byte[] bytes = read(path(name));
		BufferedImage src = bytes == null ? null : ImageIO.read(new ByteArrayInputStream(bytes));
		if (src == null) return null;
		int w = src.getWidth(), h = src.getHeight();
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
		if (style.equals("Mini")) {
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					int sx = Math.floorDiv((x - w / 4) * 8, 5) + w / 16, sy = Math.floorDiv((y - h * 3 / 8) * 8, 5);
					if (sx >= 0 && sy >= 0 && sx < w && sy < h) out.setRGB(x, y, src.getRGB(sx, sy));
				}
			}
			return out;
		}
		Palette palette = null;
		for (Palette p : PALETTES) if (p.name.equals(style)) palette = p;

		float low = 1, high = 0;
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int c = src.getRGB(x, y);
				if (ARGB.alpha(c) == 0) continue;
				low = Math.min(low, light(c));
				high = Math.max(high, light(c));
			}
		}
		float range = Math.max(high - low, 0.01F);
		int unit = Math.max(1, w / (kind == Kind.CRYSTAL ? 64 : 16));
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int c = src.getRGB(x, y);
				float v = (light(c) - low) / range;
				int tx = x / unit, ty = y / unit;
				if (style.startsWith("Outline")) {
					boolean edge = tx == 0 || ty == 0 || tx == 15 || ty == 15;
					c = edge ? style.endsWith("Neon") ? 0xFF3DFFE4 : 0xFFF4F2FF : ARGB.scaleRGB(c, 0.45F);
				} else if (palette != null && ARGB.alpha(c) > 0) {
					int rgb;
					if (kind == Kind.CRYSTAL) {
						if (ty >= 16) rgb = c; // the bedrock base
						else if (tx < 32) rgb = palette.at(0.72F + 0.28F * v);
						else rgb = palette.at(0.2F + 0.55F * v);
					} else if (kind == Kind.OBSIDIAN) {
						rgb = ARGB.scaleRGB(palette.at(0.05F + 0.45F * v), 0.75F);
					} else {
						rgb = palette.at(v);
					}
					boolean star = palette.stars && (tx * 7919 + ty * 104729 + tx * ty * 31) % 23 == 0 && !(kind == Kind.CRYSTAL && ty >= 16);
					c = ARGB.color(ARGB.alpha(c), star ? 0xFFFFFF : rgb);
				}
				out.setRGB(x, y, c);
			}
		}
		return out;
	}

	private static float light(int c) {
		return (ARGB.red(c) * 0.3F + ARGB.green(c) * 0.59F + ARGB.blue(c) * 0.11F) / 255F;
	}

	private record StylePack(Map<Identifier, byte[]> files) implements PackResources {
		@Override
		public @Nullable IoSupplier<InputStream> getResource(PackType type, Identifier id) {
			byte[] bytes = type == PackType.CLIENT_RESOURCES ? files.get(id) : null;
			return bytes == null ? null : () -> new ByteArrayInputStream(bytes);
		}

		@Override
		public void listResources(PackType type, String namespace, String directory, ResourceOutput output) {
			if (type != PackType.CLIENT_RESOURCES) return;
			files.forEach((id, bytes) -> {
				if (id.getNamespace().equals(namespace) && id.getPath().startsWith(directory + "/")) output.accept(id, () -> new ByteArrayInputStream(bytes));
			});
		}

		@Override
		public Set<String> getNamespaces(PackType type) {
			return type == PackType.CLIENT_RESOURCES ? Set.of("minecraft") : Set.of();
		}

		@Override
		public PackLocationInfo location() {
			return new PackLocationInfo("nocturne_styles", Component.literal("Nocturne styles"), PackSource.BUILT_IN, Optional.empty());
		}

		@Override
		public @Nullable IoSupplier<InputStream> getRootResource(String... path) {
			return null;
		}

		@Override
		public <T> @Nullable T getMetadataSection(MetadataSectionType<T> type) {
			return null;
		}

		@Override
		public void close() {}
	}
}
