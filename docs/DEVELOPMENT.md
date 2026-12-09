# Development

`./gradlew build` builds both versions and runs the unit tests. `-Poffline=true` skips the one download from Mojang.

## Modules

No Minecraft or loader class in the root modules. Everything that touches the game is under `neoforge-1.21.1/` or `fabric-26.3/`.

| root module | holds |
| --- | --- |
| `api` | `LevelView`, `LevelCamera`, `RenderedFrame`, `ViewableLevels`, `PngEncoding` and their values |
| `companion-http` | the socket and port server, its routes and its settings, on `api` only |
| `install` | Mojang downloader: client jar, libraries and assets into a game-style folder; the Fabric 26.3 server uses it to fetch what drawing needs |

| module | NeoForge 1.21.1 | Fabric 26.3 |
| --- | --- | --- |
| `render` | the library: level views, cameras, frames | the library |
| `companion` | server and client entry points of `hlr_companion` | server entry point |
| `windowless-client` | the windowless client mod | |
| `stock-server` | the jar that lets a stock server draw | |
| `server` | run of a dedicated server with the tests | |
| `tests` | GameTests, client checks, stream measurement | |

## Runs

- NeoForge 1.21.1 server
  - `./gradlew :neoforge-1.21.1:server:runServer`, game folder `neoforge-1.21.1/server/run`
  - the run copies `server/defaultconfigs` into `server/run/defaultconfigs`
- windowless client
  - `./gradlew :neoforge-1.21.1:windowless-client:runClient -Pusername=NAME -Pjoin=HOST:PORT`, offline-mode servers
  - game folder `neoforge-1.21.1/windowless-client/run`
- windowed client with the companion: `./gradlew :neoforge-1.21.1:companion:runClient`
- Fabric 26.3 server: `./gradlew :fabric-26.3:companion:runServer`, game folder `fabric-26.3/companion/run`

## Checks

- GameTests
  - `./gradlew build :neoforge-1.21.1:server:createServerLaunchScript :neoforge-1.21.1:server:prepareServerRun`
  - `neoforge-1.21.1/server/build/moddev/runServer.sh`, then `/test runall` on its console
  - only failures are logged
  - the Create test runs when Create is installed
- client checks
  - add `-PcontractChecks` to the windowless client run
  - `Contract checks finished` in `neoforge-1.21.1/windowless-client/run/logs/latest.log`
- stream measurement
  - `-Dhlr.measureViewSeconds=N`, on a server or a windowless client
  - streams 854x480 at 30 frames per second, circling spawn, and logs `FrameStatistics` each second
  - frames at seconds 5, 15 and 30 go to `level-pictures/view-measurement`
  - `-Dhlr.measureViewKeepFrames=true` also writes every frame between seconds 3 and 7 to `level-pictures/view-measurement/SIDE-frames`
