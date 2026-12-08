# HeadlessMC

Pictures and live frames of Minecraft worlds.

| | NeoForge 1.21.1 | Fabric 26.3 |
| --- | --- | --- |
| dedicated server: any of its levels | yes | yes |
| windowless client: the server it has joined | yes | no |
| companion jar: the server a normal client is on | yes | no |

## Modules

No Minecraft or loader class in the root modules. Everything that touches the game is under `neoforge-1.21.1/` or `fabric-26.3/`.

| root module | holds |
| --- | --- |
| `api` | `LevelView`, `LevelCamera`, `RenderedFrame`, `ViewableLevels` and their values |
| `http` | HTTP endpoint, on `api` only |
| `install` | vanilla Minecraft downloader |

## API

```java
LevelView view = LevelViews.open(level);
LevelCamera camera = view.createCamera(new CameraPose(8, 67, -260, 0, 20), 854, 480);
camera.render()
    .thenApply(frame -> PngEncoding.encode(frame.pixels()))
    .whenComplete((png, failure) -> view.close());
```

### LevelView

```
LevelViews.open(Level) -> LevelView
LevelView.createCamera(CameraPose, int width, int height) -> LevelCamera
LevelView.createCamera(CameraPose, int width, int height, LevelViewOptions) -> LevelCamera
LevelView.isClosed() -> boolean
LevelView.close()
```

- `LevelViews` is in each version's `render`; it takes a `ServerLevel`, on NeoForge 1.21.1 also a `ClientLevel`; open it on that level's thread
- its cameras share the copied chunk sections and their meshes
- on a server it loads and generates no chunk
  - chunks out of memory are read from disk
  - chunks never generated are drawn empty
- on a client it draws the chunks the client has loaded, and closes when the client leaves the level
- `close` closes its cameras

### LevelCamera

```
LevelCamera.render() -> CompletableFuture<RenderedFrame>
LevelCamera.moveTo(CameraPose)
LevelCamera.startStreaming(int framesPerSecond, Consumer<RenderedFrame>)
LevelCamera.stopStreaming()
LevelCamera.takeStatistics() -> FrameStatistics
LevelCamera.pose() -> CameraPose
LevelCamera.width() -> int
LevelCamera.height() -> int
LevelCamera.options() -> LevelViewOptions
LevelCamera.isClosed() -> boolean
LevelCamera.close()
```

- width and height 1..4096
- `moveTo` may be called from any thread
- `render` draws from the pose at the time of the call, once everything in sight is ready
- closing fails the renders still waiting
- streaming
  - 1..240 frames per second, one stream per camera
  - frames arrive in order on one delivery thread
  - a frame is dropped if the one before it is still waiting to be drawn
- `takeStatistics` counts since the last call

### Values

```
RenderedFrame.width() -> int
RenderedFrame.height() -> int
RenderedFrame.pixels() -> Image
Image(int width, int height, byte[] rgba)
Image.opaqueFromBottomUpRows(int width, int height, ByteBuffer rgba) -> Image
CameraPose(double x, double y, double z, float yaw, float pitch)
LevelViewOptions(float brightness, float fieldOfView, int distanceInChunks, boolean smoothLighting)
LevelViewOptions.DEFAULT -> LevelViewOptions
FrameStatistics(int framesDrawn, int framesDropped, double drawMillisAverage, double drawMillisMax,
    int gameTicks, double tickMillisAverage, double tickMillisMax,
    double tickCpuMillisAverage, double tickCpuMillisMax)
PngEncoding.encode(Image) -> byte[]
LevelViews.setClientLoopFollowsStreams(boolean)    // NeoForge 1.21.1
```

- `Image`: RGBA, top row first, opaque
- `CameraPose`: the eye; yaw 0 looks south, 90 west; pitch 90 looks down
- ranges and defaults of `LevelViewOptions` are those of [`GET /picture`](#get-picture)
- `PngEncoding` is in `http`, `LevelViews` in `render`, the rest in `api`
- `setClientLoopFollowsStreams(true)` lets a client's loop run faster while a camera streams; the windowless client turns it on

### ViewableLevels

What a version's modules hand to `HttpEndpoint.start(int port, Path folder, ViewableLevels)`.

```
ViewableLevels.ids() -> List<String>
ViewableLevels.find(String id) -> Optional<ViewableLevel>
ViewableLevel.id() -> String
ViewableLevel.levelThread() -> Executor
ViewableLevel.openView() -> LevelView
ViewableLevel.playerEyes() -> Optional<CameraPose>
HttpEndpoint.startOnDedicatedServer(Path folder, ViewableLevels) -> HttpEndpoint
HttpEndpoint.stopWhenProcessExits()
```

- `openView` and `playerEyes` are called on `levelThread`
- `ids` and `find` may be called from any thread

### Installer

```
Installer.mojang(Path root) -> Installer
Installer.install(String version) -> Installation
Installer.plan(String version) -> InstallPlan
Installer.download(List<RemoteFile>)
Installation(String version, List<Path> classpath, String mainClass, Path assetsFolder, String assetIndex)
```

- client jar, libraries and assets, each checked against its SHA-1
- a file already there with the right SHA-1 is kept

## HTTP

| runs in | port |
| --- | --- |
| server | 25613 |
| windowless client | none, no endpoint |
| companion | a free one |

- `-Dheadlessmc.http.port=N` sets the port
- listens on `127.0.0.1`
- every request needs `Authorization: Bearer TOKEN`
  - the token is in `http-token` in the game folder, written on first start, mode 0600
- the port in use is in `http-port` next to it
- an `Origin` header, if sent, must be `localhost`, `127.0.0.1` or `[::1]`
- errors are `{"error": "..."}`

| status | |
| --- | --- |
| 401 | missing or wrong token |
| 403 | other `Origin` |
| 404 | unknown path |
| 405 | method other than `GET` |

### GET /

```json
{"sessions": [{"name": "minecraft:overworld"}]}
```

- what can be pictured
- server: one per dimension
- client: the player's name while joined to a server

### GET /picture

Answers `image/png`, with `X-Image-Size: WIDTHxHEIGHT`.

| parameter | value | default |
| --- | --- | --- |
| `session` | a name from `GET /` | the only one |
| `x`, `y`, `z` | eye position in blocks | the player's eyes |
| `yaw` | degrees, 0 south, 90 west | the player's eyes |
| `pitch` | -90..90, 90 down | the player's eyes |
| `width` | 1..4096, whole | 854 |
| `height` | 1..4096, whole | 480 |
| `brightness` | 0..1, Moody to Bright | 1 |
| `fieldOfView` | 30..110, vertical degrees | 70 |
| `distanceInChunks` | 2..32, whole | 6 |
| `smoothLighting` | `true` or `false` | `true` |

- `session` may be left out while there is only one; a server also takes `overworld` for `minecraft:overworld`
- `x`, `y`, `z`, `yaw`, `pitch`: all five or none, and a server needs them

| status | |
| --- | --- |
| 400 | bad, unknown or repeated parameter; `session` needed; no camera on a server |
| 404 | no such session, or none yet |
| 500 | the picture failed, stack trace in the game log |

## NeoForge 1.21.1

- Java 21
- drawing on a server or a windowless client needs Linux with Mesa EGL

| module | holds |
| --- | --- |
| `render` | level views, cameras, frames |
| `client-levels` | the joined server as a `ViewableLevels` |
| `server` | dedicated server mod |
| `client` | windowless client mod |
| `client-companion` | mod jar for a windowed client |
| `tests` | GameTests, client checks, stream measurement |

### Server

- `./gradlew :neoforge-1.21.1:server:runServer`, game folder `neoforge-1.21.1/server/run`
- the run copies `server/defaultconfigs` into `server/run/defaultconfigs`, both in `neoforge-1.21.1`

### Windowless client

- set `earlyWindowControl = false` in `neoforge-1.21.1/client/run/config/fml.toml`
- `./gradlew :neoforge-1.21.1:client:runClient -Pusername=NAME -Pjoin=HOST:PORT`, offline-mode servers
- for the endpoint, put `-Dheadlessmc.http.port=N` in `JDK_JAVA_OPTIONS`
- the run copies `client/defaultconfigs` into `client/run/defaultconfigs`, both in `neoforge-1.21.1`

### Companion

- `./gradlew :neoforge-1.21.1:client-companion:jar`
- put `neoforge-1.21.1/client-companion/build/libs/headlessmc-companion-0.1.0.jar` in `mods`
- `config/headlessmc_companion-client.toml`

| key | default | |
| --- | --- | --- |
| `enabled` | `true` | serve the endpoint |
| `port` | `0` | 0 picks a free port |

- `./gradlew :neoforge-1.21.1:client-companion:runClient` for a development client

### Checks

- GameTests
  - `./gradlew build :neoforge-1.21.1:server:createServerLaunchScript :neoforge-1.21.1:server:prepareServerRun`
  - `neoforge-1.21.1/server/build/moddev/runServer.sh`, then `/test runall` on its console
  - only failures are logged
  - the Create test runs when Create is installed
- client checks
  - add `-PcontractChecks` to the windowless client run
  - `Contract checks finished` in `neoforge-1.21.1/client/run/logs/latest.log`
- stream measurement
  - `-Dheadlessmc.measureViewSeconds=N`, on a server or a windowless client
  - streams 854x480 at 30 frames per second, circling spawn, and logs `FrameStatistics` each second
  - frames at seconds 5, 15 and 30 go to `level-pictures/view-measurement`

## Fabric 26.3

- Java 25
- drawing on a server needs Linux with Mesa EGL, through SDL's offscreen video driver
- the server needs `-Dfabric.disableEnvironmentStrip=true`, so that the client classes load
- mods' assets are drawn
- unlike 1.21.1
  - the sun, moon and stars are drawn
  - no particles
- not drawn
  - players, on a server
  - display entities
  - structure and test block outlines

| module | holds |
| --- | --- |
| `render` | level views, cameras, frames |
| `server` | dedicated server mod |

### Server

- `./gradlew :fabric-26.3:server:runServer`, game folder `fabric-26.3/server/run`
- the run sets the property and adds the client's libraries

## Checks

- `./gradlew build`: both versions and the unit tests
  - `-Poffline=true` skips the one download from Mojang
