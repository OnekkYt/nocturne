package dev.nocturne;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;

public class Config {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("nocturne.json");
	public static Config INSTANCE = load();

	public boolean skyOn = true;
	public String sky = "Nebula";
	public boolean hideClouds = true;

	public boolean lyricsOn = true;
	/** false = floating in front of you, true = big text up in the sky */
	public boolean inSky = false;
	public boolean wordByWord = true;
	public boolean followView = true;
	public boolean glow = true;
	public boolean songIntro = true;
	public int look = 0;
	public float size = 1;
	public int offsetMs = 0;

	public boolean topBar = true;
	public boolean glassHotbar = true;
	public int accent = 0x8B5CF6;
	public boolean pixelFont = true;

	public String crystal = "Default";
	public String totem = "Default";
	public String obsidian = "Default";
	public String anchor = "Default";

	private static Config load() {
		try {
			Config c = GSON.fromJson(Files.readString(FILE), Config.class);
			if (c != null) {
				c.look = Math.clamp(c.look, 0, Lyrics3D.LOOKS.length - 1);
				return c;
			}
		} catch (java.nio.file.NoSuchFileException e) {
			// first launch
		} catch (Exception e) {
			Nocturne.LOG.warn("Could not read {}, using defaults", FILE, e);
		}
		return new Config();
	}

	public void save() {
		try {
			Files.writeString(FILE, GSON.toJson(this));
		} catch (Exception e) {
			Nocturne.LOG.warn("Could not save {}", FILE, e);
		}
	}
}
