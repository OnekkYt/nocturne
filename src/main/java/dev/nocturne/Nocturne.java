package dev.nocturne;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Nocturne implements ClientModInitializer {
	public static final Logger LOG = LoggerFactory.getLogger("nocturne");
	static KeyMapping menuKey, nextKey, lyricsKey;

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath("nocturne", path);
	}

	@Override
	public void onInitializeClient() {
		Ui.init();
		Sky.values();
		Hud.register();

		KeyMapping.Category category = KeyMapping.Category.register(id("main"));
		menuKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.nocturne.menu", InputConstants.KEY_K, category));
		nextKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.nocturne.next", InputConstants.KEY_F6, category));
		lyricsKey = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.nocturne.lyrics", InputConstants.UNKNOWN.getValue(), category));

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (menuKey.consumeClick()) mc.gui.setScreen(new MenuScreen());
			while (nextKey.consumeClick()) Music.control("next");
			while (lyricsKey.consumeClick()) {
				Config.INSTANCE.lyricsOn = !Config.INSTANCE.lyricsOn;
				Config.INSTANCE.save();
			}
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(Lyrics3D::render);
		LevelExtractionEvents.END_EXTRACTION.register(ctx -> {
			if (Config.INSTANCE.hideClouds && Sky.current() != null) ctx.levelState().cloudColor = 0;
		});
		Music.start();
	}

	/** Returns false when the normal hotbar should be drawn. */
	public static boolean glassHotbar(GuiGraphicsExtractor g, Identifier sprite, int x, int y, int w, int h) {
		if (!Config.INSTANCE.glassHotbar) return false;
		switch (sprite.getPath()) {
			case "hud/hotbar" -> {
				Ui.round(g, x, y, w, h, 5, 0x9A1A1622, 0x9A0E0C14);
				Ui.ring(g, x, y, w, h, 5, 0x55B4A8D8);
			}
			case "hud/hotbar_selection" -> {
				Ui.round(g, x + 2, y + 2, w - 4, h - 3, 4, Ui.accent(0x70, 1));
				Ui.ring(g, x + 2, y + 2, w - 4, h - 3, 4, Ui.accent(0xFF, 1.2F));
			}
			case "hud/hotbar_offhand_left", "hud/hotbar_offhand_right" -> {
				float ox = sprite.getPath().endsWith("left") ? x : x + 7;
				Ui.round(g, ox, y + 1, 22, 22, 5, 0x9A1A1622, 0x9A0E0C14);
				Ui.ring(g, ox, y + 1, 22, 22, 5, 0x55B4A8D8);
			}
			default -> {
				return false;
			}
		}
		return true;
	}
}
