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

Drawing on a server or a windowless client needs Linux with Mesa EGL. A server also needs the game's client classes and LWJGL, which the Gradle server runs provide. A stock server install with the companion jar loads it and answers `GET /`, and fails `GET /picture` with `NoClassDefFoundError: org/lwjgl/...`.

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

- the server needs `-Dfabric.disableEnvironmentStrip=true`, so that the client classes load
- mods' assets are drawn
- unlike 1.21.1
  - the sun, moon and stars are drawn
  - no particles
- not drawn
  - players, on a server
  - display entities
  - structure and test block outlines
