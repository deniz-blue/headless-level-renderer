# Java API

The library: the `api` module and each version's `render` module, which together make the mod `headless_level_renderer`. It opens no socket and no port; [the companion](COMPANION.md) does that.

## Using it

- there is no Maven coordinate; `./gradlew build`, then put the jar from `neoforge-1.21.1/render/build/libs` or `fabric-26.3/render/build/libs` on your compile classpath
- at run time the mod `headless_level_renderer` has to be loaded: the library jar, or [the companion jar](COMPANION.md), which carries it
- declare it in your `neoforge.mods.toml` or `fabric.mod.json` as a dependency
- on a Fabric 26.3 dedicated server the library fetches the game's client classes on first start, see [VERSIONS.md](VERSIONS.md#dedicated-servers)

```java
LevelView view = LevelViews.open(level);
LevelCamera camera = view.createCamera(new CameraPose(8, 67, -260, 0, 20), 854, 480);
camera.render()
    .thenApply(frame -> PngEncoding.encode(frame.pixels()))
    .whenComplete((png, failure) -> view.close());
```

## LevelView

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

## LevelCamera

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

## Values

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
- ranges and defaults of `LevelViewOptions` are those of [`GET /picture`](COMPANION.md#get-picture)
- `LevelViews` is in `render`, the rest in `api`
- `setClientLoopFollowsStreams(true)` lets a client's loop run faster while a camera streams; the windowless client turns it on

## ViewableLevels

What the companion hands to `CompanionEndpoint.start(Path gameFolder, CompanionSettings, ViewableLevels)`.

```
ViewableLevels.ids() -> List<String>
ViewableLevels.find(String id) -> Optional<ViewableLevel>
ViewableLevel.id() -> String
ViewableLevel.levelThread() -> Executor
ViewableLevel.openView() -> LevelView
ViewableLevel.playerEyes() -> Optional<CameraPose>
```

- `openView` and `playerEyes` are called on `levelThread`
- `ids` and `find` may be called from any thread

## Installer

```
Installer.mojang(Path root) -> Installer
Installer.install(String version) -> Installation
Installer.plan(String version) -> InstallPlan
Installer.download(List<RemoteFile>)
Installation(String version, List<Path> classpath, String mainClass, Path assetsFolder, String assetIndex)
```

- client jar, libraries and assets, each checked against its SHA-1
- a file already there with the right SHA-1 is kept
