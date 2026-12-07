# ToxissRegen

Regenerates arenas from FastAsyncWorldEdit schematics on a timer. Part of the Toxiss suite; ported from
[Blossom](https://github.com/Darkxx14/Blossom) by Darkxx14 onto ToxissCore (Blossom ships no licence; the
owner accepted that when choosing to port it).

**Needs:** ToxissCore 1.8+, FastAsyncWorldEdit. PlaceholderAPI is optional.

## Use
- Select the arena with `//wand`, then `/regen create <name>`: saves its schematic and starts the timer (10 minutes by default).
- `/regen resave <region>` after rebuilding an arena; `/regen manage <region>` (rename, update the area from a new selection, start/stop, delete), `/regen regenerate <region>`, `/regen interval <region> <n> <ms|s|m|h>`, `/regen reload`.
- Permission `toxissregen.admin` (was `blossom.admin`; renamed by ToxissCore).
- Placeholder `%toxissregen_interval_<region>%`: time to the next regeneration.

On the first start, an existing `plugins/Blossom` folder (config, regions, schematics) is copied in.
Menu layouts are in `menus.yml`.

## Build
With the ToxissCore repo checked out next to this one, `./gradlew build` builds against it; otherwise run
`./gradlew :api:publishToMavenLocal` in ToxissCore first. The JAR is `build/libs/ToxissRegen-<version>.jar`.
