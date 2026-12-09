# Versions

| | NeoForge 1.21.1 | Fabric 26.3 |
| --- | --- | --- |
| Java | 21 | 25 |
| dedicated server: any of its levels | yes | yes |
| client: the server it has joined | yes | no |
| windowless client | yes | no |
| companion jar | `hlr-companion-neoforge-1.21.1-0.1.0.jar` | `hlr-companion-fabric-26.3-0.1.0.jar` |
| library jar | `headless-level-renderer-neoforge-1.21.1-0.1.0.jar` | `headless-level-renderer-fabric-26.3-0.1.0.jar` |

The companion jar carries the library jar, so nothing else needs installing beside it.

## Dedicated servers

Drawing needs Linux with Mesa EGL.

- Fabric 26.3: a stock server draws
  - put Fabric API and the companion jar or the library jar in `mods`
  - the first start downloads the game's client jar and LWJGL from Mojang into `hlr-minecraft-client` in the game folder, 78 MB
  - later starts read that folder and need no network
  - delete `hlr-minecraft-client` to fetch again
- NeoForge 1.21.1: a stock server loads the jar and answers `GET /`, and `GET /picture` fails with `NoClassDefFoundError: org/lwjgl/...`
  - FML builds the server's `minecraft` module before mods load, from the server jars only, so the client classes cannot be added afterwards
  - the Gradle server run has them: `./gradlew :neoforge-1.21.1:server:runServer`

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

## Fabric 26.3

- mods' assets are drawn
- unlike 1.21.1
  - the sun, moon and stars are drawn
  - no particles
- not drawn
  - players, on a server
  - display entities
  - structure and test block outlines
