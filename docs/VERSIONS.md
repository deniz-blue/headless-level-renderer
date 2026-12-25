# Versions

| | NeoForge 1.21.1 | Fabric 26.3 |
| --- | --- | --- |
| Java | 21 | 25 |
| dedicated server: any of its levels | yes | yes |
| client: the server it has joined | yes | no |
| windowless client | yes | no |
| companion jar | `hlr-companion-neoforge-1.21.1-0.1.0.jar` | `hlr-companion-fabric-26.3-0.1.0.jar` |
| library jar | `headless-level-renderer-neoforge-1.21.1-0.1.0.jar` | `headless-level-renderer-fabric-26.3-0.1.0.jar` |
| stock server jar | `hlr-stock-server-neoforge-1.21.1-0.1.0.jar` | not needed |

The companion jar carries the library jar, so nothing else needs installing beside it.

## Dedicated servers

Drawing needs Linux with Mesa EGL.

LWJGL's native libraries are extracted into `hlr-minecraft-client/lwjgl-natives` in the game folder, so a `/tmp` mounted `noexec` does not matter. `-Dorg.lwjgl.system.SharedLibraryExtractPath=FOLDER` puts them elsewhere.

- Fabric 26.3: a stock server draws
  - put Fabric API and the companion jar or the library jar in `mods`
  - the first start downloads the game's client jar and LWJGL from Mojang into `hlr-minecraft-client` in the game folder, 78 MB
  - later starts read that folder and need no network
  - delete `hlr-minecraft-client` to fetch again
- NeoForge 1.21.1: a stock server draws
  - put the companion jar and the stock server jar in `mods`; the stock server jar is a second file because FML does not load a mod from a jar that also provides a mod locator
  - the first start runs the NeoForge installer for the client, which fetches the client libraries, and fetches LWJGL, about 85 MB in all from NeoForged and Mojang, into `hlr-minecraft-client` in the game folder, which ends up 31 MB; it took 54 s on the test machine against 18 s for a start with the folder in place
  - later starts read that folder and need no network
  - a first start with no network logs the error and goes on, and every picture answers 500
  - delete `hlr-minecraft-client` to fetch again
  - the jar writes a copy of the NeoForge server jar with the client classes added and points FML's `libraryDirectory` property at a folder holding it while the Minecraft module is built; the server's own files are not touched

## NeoForge 1.21.1

- mod ids `headless_level_renderer`, `hlr_companion`, `hlr_windowless_client`
- draws entities, block entities and particles
- Create is drawn when it is installed, and Flywheel's visuals are left to the vanilla renderers
- Distant Horizons terrain is drawn when it is installed

### Windowless client

`hlr_windowless_client` is a client with no window. It joins an offline-mode server, keeps its level current, and the companion serves it.

- needs `hlr_companion` next to it
- set `earlyWindowControl = false` in `config/fml.toml`
- the picture is the joined server's level as the client has it, so a camera sees only the chunks the client has received
- the sounds are off and the loop runs faster while a camera streams

## Sodium

Level views are drawn by the library's own renderer with or without Sodium. Tested with Sodium 0.8.13 on NeoForge 1.21.1 and with 0.9.2 and 0.9.4 on Fabric 26.3.

- Fabric 26.3 server: Sodium is a client-only mod there, and pictures are byte-equal
- NeoForge 1.21.1 server: the Sodium jar replaces some of the game's block models, leaf textures and the cloud shader, and the server loads them. 0.6–2.6% of pixels differ, on leaves and stair roofs
- NeoForge 1.21.1 client: Sodium also builds texture mipmaps differently, so 21–55% of pixels differ, most of them very slightly. With mipmaps off it is 2–6%
- Sodium only animates textures that are on screen. The library marks the block textures as in use while a view is open, so water and other animated textures keep moving in views

## Fabric 26.3

- mods' assets are drawn
- not drawn
  - particles
  - display entities
  - structure and test block outlines
