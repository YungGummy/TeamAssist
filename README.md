# TeamAssist (Minecraft Java 1.21.11)

A client-side Fabric mod intended for Lunar Client's Fabric add-on.

## Commands

- `/teamassist add <username>` — add a player to your locally saved list.
- `/teamassist remove <username>` — remove a player.
- `/teamassist list` — show the saved list.
- `/teamassist cords` — privately sends each listed player your current integer X/Y/Z coordinates using `/msg`.

The list is stored in `.minecraft/config/teamassist.json`. Teammates do not need this mod. The arrow is drawn only for teammates whose player entities are currently present in your client world; it cannot locate offline players or players the server has not sent to your client. The marker uses normal depth testing, so blocks can obscure it.

## Build

Requirements: Java 21 and Gradle 8.14 or newer.

From this folder, run:

```bash
gradle build
```

The mod JAR will be created in `build/libs/`.

## Install in Lunar Client

1. Select Minecraft **1.21.11** in Lunar Client.
2. Enable/select the **Fabric** add-on/loader for that version.
3. Open that version's **Mods** area and its mods folder.
4. Put `teamassist-1.0.0.jar` from `build/libs/` into that folder (or drag the JAR into Lunar's Mods window).
5. Launch the game and test `/teamassist list`.

Lunar's own documentation says custom Fabric mods are supported on 1.16.5+ through its Fabric add-on, but notes that not every Fabric mod is guaranteed to work. This project is targeted at 1.21.11; it has not been run inside your Lunar installation here.
