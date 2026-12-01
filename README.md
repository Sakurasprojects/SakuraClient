# Sakura Client

A Lunar-style Minecraft client in two parts:

- **launcher/**: a standalone Windows launcher (Java 25, Swing, pink glass UI).
  - Microsoft login (RaphiMC MinecraftAuth) and Discord login.
  - Instances for every release from 1.8 on, with Vanilla, Fabric, Quilt, Forge or NeoForge.
  - Prism-style "Edit instance" window (Mods, Resource Packs, Shader Packs) with a download window for
    Modrinth and CurseForge: details, version picker, queue, "Review and confirm" with dependencies;
    enable/disable, update checks, drag and drop.
  - The Sakura mod is not pre-installed: download it from the Releases page and add it like any mod.
  - Modpacks: browse Modrinth/CurseForge packs or import `.mrpack` / CurseForge zips as new instances.
  - Animations, accent colors, backgrounds, a window transparency slider and a glass mode.
- **client/**: the Fabric 26.3 mod with the in-game menu (Right Shift).
  - Modules: combat, movement, player, visuals, base finding.
  - Accessories: cape, ninja headband, top hat, wings, halo. Only you see them.
  - Profiles shared by every instance, config share codes, a movable HUD and Discord Rich Presence.
  - Combat modules only run in singleplayer, LAN worlds and servers on your own machine or home network.

## Install (Windows)

Download `SakuraClient-<version>-win64.zip` from [Releases](../../releases), unzip it and double-click
`Install.cmd`. No admin rights or Java install are needed.

## Build

```powershell
$env:JAVA_HOME = "<path to a JDK 25>"
.\gradlew build
```

Release builds can carry a CurseForge API key: put it in a file named `curseforge.key` in the project
root (git-ignored) or set `CURSEFORGE_API_KEY`. Without one, players enter their own key in Settings.

Output: `launcher/build/libs/SakuraLauncher-<version>.jar`. It is self-contained: the libraries and the mod jar are bundled.

## Windows app

```powershell
.\gradlew :launcher:windowsDist
```

This produces `launcher/build/dist/SakuraClient-<ver>-win64.zip` (about 29 MB) and an unpacked copy beside it:

- **`Sakura Client/Sakura Client.exe`**: the native app. It bundles a trimmed Java 25 runtime from
  jlink, so the PC needs no Java. It has its own icon and version info.
- **`Install.cmd`**: double-click to install for the current user. No admin rights are needed. It:
  - copies the app to `%LOCALAPPDATA%\Programs\Sakura Client`
  - adds Start menu and desktop shortcuts
  - registers the app in Settings → Apps, where it can be uninstalled
  - starts the app

  Use `install.ps1 -NoDesktopShortcut -NoLaunch` to skip the desktop shortcut or the launch.
- **`uninstall.ps1`**: also runs from Settings → Apps. It keeps `%USERPROFILE%\.sakuraclient`
  unless given `-RemoveData`.

To update, run the installer from a newer zip. It replaces the app files and keeps all data.
Only one launcher instance runs at a time.

## Run from source

```powershell
& "<JDK 25>\bin\javaw.exe" -jar launcher\build\libs\SakuraLauncher-<version>.jar
```

You need Java 25+ to start the launcher itself. The game then runs on the Java runtime the launcher
downloads from Mojang.

CLI modes for testing:

| Command | What it does |
|---|---|
| `--install-only` | Download/verify everything, no launch |
| `--install-only --repair` | Same, but re-hash every asset and runtime file |
| `--launch-offline <name>` | Install, then launch with an offline profile and pipe the game log to stdout |

## Data layout (`%USERPROFILE%\.sakuraclient`)

| Folder | Contents |
|---|---|
| `versions/26.3/` | version JSON, client jar, `natives/` (LWJGL extract dir) |
| `versions/fabric-loader-0.20.1-26.3/` | cached Fabric profile JSON |
| `libraries/` | Maven-layout libraries (vanilla and Fabric) |
| `assets/` | asset index, hashed objects, log4j config |
| `runtime/java-runtime-epsilon/` | Mojang Java runtime (25.0.1) |
| `game/` | the game directory: `mods/`, `config/`, saves, options |
| `launcher-settings.json`, `accounts.json`, `launcher.log` | launcher state |

How files are checked:
- Libraries and the client jar are SHA-1 checked on every launch.
- Assets and runtime files are size-checked on the normal path. "Verify & repair" re-hashes them.
- Fabric libraries that have no hash in the profile are checked against the Maven `.sha1` file.

## Accounts

- **Offline**: any 3-16 character name. Works in singleplayer and on offline-mode servers.
- **Microsoft**: uses [RaphiMC/MinecraftAuth](https://github.com/RaphiMC/MinecraftAuth) 5.0.2 with the
  device-code flow (Microsoft → Xbox Live → XSTS → Minecraft services).
  - The launcher opens `microsoft.com/link` with the code already filled in.
  - It uses the library's predefined Java Edition application config, so no Azure app registration
    is needed.
  - Each account keeps MinecraftAuth's serialized token chain. Before every launch the chain is
    refreshed, and the token is renewed early if it has less than 30 minutes left.

  Tokens are stored in plain text in `accounts.json`.

## In-game (client mod)

| Key | Action |
|---|---|
| Right Shift | Sakura menu: mods, profiles, settings, HUD layout editor, share codes |

Module keys can be bound in the menu (open a module, then Keybind) or in Options → Controls.
Profiles live in `%USERPROFILE%\.sakuraclient\profiles` and share codes in `%USERPROFILE%\.sakuraclient\shared`.

## Changing the game version

All four versions live in `gradle.properties` (`minecraft_version`, `loader_version`,
`fabric_api_version`). They reach the launcher through `launcher.properties`. The mod code uses
26.3 names (`GuiGraphicsExtractor`, `MouseButtonInfo`, `Camera#calculateFov`), so another
version needs those references checked against that version's jar.

## Branding

`branding/logo.png` (512 px) is the single source for the app icon, the `.exe`/`.ico`, the launcher
sidebar and home page, and the mod icon (`assets/sakuraclient/icon.png`). It is generated from the
flower artwork in `branding/logo-source.jpg`:

```powershell
& "<JDK 25>\bin\java.exe" branding\LogoGen.java branding\logo-source.jpg branding\logo.png
```

The generator removes the centre mark and draws an original pixel-art grass block. It does not use
Mojang's Minecraft logo, which third-party products may not use.
