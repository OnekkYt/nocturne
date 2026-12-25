# Nocturne

Fabric mod for Minecraft 26.3: synced lyrics in 3D (in front of you or in the sky), 20 animated skies,
recolored end crystals, totems, obsidian and respawn anchors, a glass top bar, hotbar and menu.

![Lyrics floating in front of the player under a purple nebula sky](docs/lyrics.webp)

| Menu | Skies | Styles |
|---|---|---|
| ![Overview page with the current song](docs/menu.webp) | ![Skies page with previews](docs/skies.webp) | ![End crystal styles](docs/styles.webp) |

- Needs Fabric Loader 0.19.5+, Fabric API and Java 25.
- Windows 10 (1809) or newer: music works without installing anything else. Linux: install `playerctl`.
- Lyrics come from lrclib.net, which receives title, artist, album and length.
- **K** opens the menu, **F6** skips the song.

**Download:** get the jar from [Releases](https://github.com/OnekkYt/nocturne/releases/latest) and put it in your mods folder with Fabric API.

Build: `./gradlew build` (Java 25), the jar lands in `build/libs`.
In-game test: see the top of `test/fake_player.py`.

Fonts are under the SIL Open Font License (`FONTS-OFL.txt` in the jar).
