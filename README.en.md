# [CENSOR]

**Minecraft 26.3.x · Fabric · client-side** · [Русская версия](README.md)

[![CurseForge](https://img.shields.io/badge/CurseForge-Censor-f16436)](https://www.curseforge.com/minecraft/mc-mods/censor)
![Minecraft](https://img.shields.io/badge/Minecraft-26.3-62b47a)
![Loader](https://img.shields.io/badge/Loader-Fabric-e6bd5a)
![License](https://img.shields.io/badge/License-MIT-blue)

<img src="src/main/resources/assets/headpixelate/icon.png" width="128" alt="Censor">

Covers the heads of players and mobs with a flat square that always faces the camera — like Bodycam.

## Features

- **Mosaic** — real pixelation of what's already drawn on the screen: the square is built from pieces of the rendered frame, so shader packs are accounted for.
- **Solid colour** — a plain square in the colour you pick, black by default.
- **Image** — your own picture from `config/censor-mod/images`. One for everyone, or shuffled randomly.

Beyond the style you can configure: who gets censored (players, mobs), whether you cover yourself in third person, face-on or from any side, mosaic cell count, square scale and stretch, maximum distance, colour and image name.

## Controls

| Key | Action |
| --- | --- |
| **Y** | toggle censorship |
| **F6** | open settings |
| **F7** | cycle style: mosaic → solid → image |
| **F8** | shuffle random images |

All keys are rebindable in the vanilla controls screen. Settings also open from Mod Menu.

## Install

1. Install [Fabric Loader](https://fabricmc.net/use/) 0.19.0+ and [Fabric API](https://modrinth.com/mod/fabric-api).
2. Drop the jar into `mods`.
3. Java 25 is required. Mod Menu is optional.

Config: `config/headpixelate.json`. Images: `config/censor-mod/images`.

## If the square is misaligned

The settings offer two ways to project it: **EXACT** (default, more accurate) and **APPROX** (rougher, but independent of what happens inside the world renderer). With some shader packs APPROX can help.

## Supported versions
- [GitHub Releases](https://github.com/shishda0011-arch/censor/releases) — a jar for every version.


Built for: 1.20.1, 1.21.1, 1.21.10, 1.21.11, 26.1, 26.2, 26.3.

Current downloads are on [CurseForge](https://www.curseforge.com/minecraft/mc-mods/censor). The Modrinth page is awaiting review.

## Building from source

The source in this repository is the 26.3 version. You need JDK 25 and Gradle.

```
gradle build
```

Output: `build/libs/censor-mod-1.0.0.jar`. The archive ships without a Gradle wrapper — use your installed Gradle or run `gradle wrapper`.

## How this was made

Part of the code and text was written with an AI assistant. The author set the goals, defined the behaviour, tested the mod in game and made the decisions. Remaining bugs are the author's — if something misbehaves, open an issue.

## License

MIT — see [LICENSE](LICENSE).
