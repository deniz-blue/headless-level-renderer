# HeadlessMC

NeoForge 1.21.1. Sessions that render, send and receive packets, chat and run commands: bots inside a dedicated server, and a windowless client joined to a server.

## Modules

- `api`: interfaces and value records, no Minecraft imports
  - `Session`: `name()`, `perform(Action<R>) -> CompletionStage<R>`, `read(Key<V>) -> V`, `subscribe(Class<E>, listener) -> Subscription`, `unwrap(Class<T>) -> Optional<T>`, `registered() -> Registered`
  - `Action<R>`, `Key<V>`, `Event`: open marker interfaces
  - `Registered(actions, keys, events)`; `Subscription.close()`
  - `Registry`: `onAction`, `onRead`, `publishes`, each with the type a session must unwrap to support it
  - `Extension`: `register(Registry)`, found with `ServiceLoader`
  - `Image(width, height, rgba)`; `@Description` on records and record components for tool text
- `session`: `HandledSession`, the base of both adapters' sessions; `HandlerRegistry`; `Extensions.discover()`
- `packets`: `SendPacket(name, fields)`, `SendRawPacket(name, body)`, event `PacketReceived(name, fields)`
  - names are packet ids in the connection's current protocol and direction; the `minecraft:` namespace may be left out
  - fields are built and read by reflection over the version's packet classes, then normalised through the protocol codec
  - JSON forms: records and `net.minecraft` classes as objects of their fields; enums by name; `Component`, `ItemStack`, `BlockState`, particles and data components through their codecs; NBT as SNBT; holders, resource keys and registry entries as ids; `byte[]` as base64; `BitSet` as the indices that are set
- `chat`: `Chat(text)`, sent unsigned; `Command(text)`, the leading slash may be left out; event `ChatReceived(text, sender?)` for player chat, disguised chat and system chat outside the action bar
- `mcp`: the MCP endpoint and the tools generated from registered actions, keys and events
- `render`: key `Picture(camera?, width, height, options?)` -> `Image`; no camera means the session player's eyes
  - width and height 1..4096
  - `Camera(x, y, z, yaw, pitch)`: eye position; yaw 0 looks south along +z, 90 west along -x; pitch -90 looks straight up, 90 straight down
  - `LevelViewOptions(brightness, fieldOfView, distanceInChunks, smoothLighting)`, as Minecraft's video settings of those names: brightness 0..1 from Moody to Bright, field of view 30..110, distance 2..32 chunks
  - `LevelViewOptions.DEFAULT`: Bright, 70 degrees, six chunks, smooth lighting on
  - `LevelViews.open(level, camera, width, height, options?) -> LevelView` for a moving camera: `camera()`, `moveCamera(camera)` from any thread, `stream(framesPerSecond, frame -> ...) -> Subscription`, `takeStatistics() -> FrameStatistics`, `isClosed()`, `close()`
    - `stream`: 1..240 frames per second, one stream per view at a time
    - frames reach the consumer in order on one delivery thread; a frame still waiting when the next is due is dropped
    - `FrameStatistics(framesDrawn, framesDropped, drawMillisAverage, drawMillisMax, gameTicks, tickMillisAverage, tickMillisMax, tickCpuMillisAverage, tickCpuMillisMax)`, counted since the last `takeStatistics`
    - a client view closes when the client leaves its level
    - while a client view streams, the client's loop runs at up to four times the stream's frame rate
  - a view copies a section once when it comes into range and again when a block or its light changes; each game tick spends at most 3 ms copying new columns
  - sections are meshed on a worker pool and kept on the GPU between frames; a frame draws them and reads its pixels back without waiting for the GPU
  - on a server level: the chunks a view needs are loaded through the level's chunk source, generated if they never were, and a chunk ticket keeps them loaded while the view is open
  - on a joined client: only the chunks the client has loaded
  - heights, biome colours without blending between biomes, light, sky and fog come from the level as vanilla computes them; no sun, moon, stars or clouds
  - entities and block entities: Minecraft's own renderers, from the live level, tessellated on the level's thread and drawn on the render thread
    - on a client: tessellated each frame
    - on a server: a stream tessellates them on the game thread between ticks, once per frame, placed by the time since the last tick; a picture draws them as they stand after the tick
    - an entity or block entity type whose renderer throws is logged once and skipped by every view after that
  - lines, such as fishing lines, are as wide as on a window the size of the view
  - particles on a client: the client's own, which Minecraft spawns only near the player
  - particles on a server: each view runs blocks' `animateTick` around its own camera and draws the torch flames, soul fire flames, small flames, smoke and campfire smoke it spawns; no other particle types
    - a view's first frame shows particles as after 100 ticks
    - a block whose `animateTick` throws is logged once and skipped by every server view after that
    - some blocks' `animateTick` draws from the level's random, which an open server view advances
  - on a server:
    - graphics mode from `options.txt` in the server folder, Fancy without one
    - mods' blocks are drawn from the mods' resource packs; mods' entities and block entity renderers are not drawn and mods' model events do not run, except Create's
    - maps in item frames, from the server's map data
    - player heads: skins through Minecraft's skin manager and the server's session service, downloaded from Mojang as on a client
    - no players
    - state that only a client animates stays at rest: chest and shulker lids, enchanting table books, `AnimationState` mobs such as wardens, frogs and camels
  - with Create on a server: Create's client setup and Registrate's client registrations for Create run on the server; Create's own renderers draw its blocks, block entities, belts, items on belts and depots, and contraptions, as on a client with Flywheel off
  - with Create on a client: Flywheel must be off, `backend = "flywheel:off"` in `flywheel-client.toml`; `client/defaultconfigs` sets it for the `client` run; with Flywheel on, Create's kinetic blocks are missing from pictures
  - with Sable: sublevels' plot chunks, and the block entities and entities in them, are drawn with their pose, `renderPose` on a client and `logicalPose` on a server; mobs and players riding a sublevel are drawn where Sable carries them
    - name tags on a sublevel face the camera
    - plot faces are shaded by the way they face in the world; on a server the shade is baked when a plot section is meshed, and a sublevel's sections are meshed again after it turns 2 degrees
- `install`: Mojang version manifest -> client jar, libraries, asset index and objects, each checked against its SHA-1
  - `Installer.mojang(root).install("1.21.1") -> Installation(version, classpath, mainClass, assetsFolder, assetIndex)`
  - `plan(version) -> InstallPlan(installation, files)` and `download(files)` as separate steps; a file already on disk with the right SHA-1 is kept
  - layout under root: `versions/V/V.json`, `versions/V/V.jar`, `libraries/...`, `assets/indexes`, `assets/objects`
  - vanilla only; library rules by OS, feature-gated libraries left out
- `client`: client adapter
  - no window: GLFW on its null platform, the window has no context, a surfaceless Mesa EGL context stands in; no buffer swap, no draw to the missing screen
  - needs `earlyWindowControl = false` in `config/fml.toml`, or it stops at start
  - `JoinedServerSession`: one per server this client joins, through quick play or the connect screen, from login until it disconnects
  - the world and GUI are not drawn while in a level; pictures still are
  - MCP endpoint when `-Dheadlessmc.mcp.port` is set; token in `mcp-token` in the game folder
  - `client` run: `-Pusername=NAME` and `-Pjoin=HOST:PORT` join at start through quick play; offline-mode servers only
  - never loads the sound engine
- `server`: server adapter; bot sessions, level sessions, the MCP endpoint
- `tests`: every check that is not a unit test; loaded by the `serverBot` and `client` runs, part of no adapter
  - `ContractChecks`: seven checks any session runs through the API alone, on a `Stage`, one floor block with air above
  - `tests.server`: GameTests in the `bot_arena` structure: the contract checks against bots, `BotGameTests`, and `CreateGameTests` when Create is loaded; `ServerGameTests` registers them on the dedicated server only
  - `tests.client`: `ContractChecksOnJoin`; the `client` run with `-PcontractChecksFloor=X,Y,Z` runs the contract checks once joined, after putting stone in the first hotbar slot with `set_creative_mode_slot`; results in the client log
  - `ViewMeasurement`: with `-Dheadlessmc.measureViewSeconds=N` in the game's JVM options, the server at its first tick and the client once in a level stream an 854x480 view at 30 frames per second, circling spawn, for N seconds
    - logs `FrameStatistics` every second; saves the frames at seconds 5, 15 and 30 to `level-pictures/view-measurement`
    - `-Dheadlessmc.placeBlocksAroundSpawn=true` on the server places a block within 20 blocks of spawn every 7 ticks
- Each adapter ships one `META-INF/services/lt.tsx.headlessmc.api.Extension` listing the extensions it runs; library modules ship none

## Contract

- `perform`, `read`, `subscribe`, `unwrap` and `registered` may be called from any thread
- Handlers and event sources run on the session's game thread: the server thread for bots and levels, the client main thread on the client
- `perform` completes on the game thread or the network thread; on the client, its netty thread
  - `SendPacket`, `SendRawPacket`, `Chat`, `Command`: once the packet is written to the connection; effects show up later as events
  - a session that does not support the action, or is closed, fails the stage with `UnsupportedOperationException` or `IllegalStateException`; `read` and `subscribe` throw them
- `read` blocks until the value is ready
  - on the game thread it throws `IllegalStateException`
  - `Picture` is a view that draws one frame once every section in sight is copied, meshed and uploaded; copying starts at the end of the first server tick, or client tick on a client, after `read` was called
  - closing the session fails reads that are waiting
- `subscribe` starts the event's source on first use; a `perform` called after `subscribe` returns is seen by it
- Listeners run on the session's network thread, one at a time, in packet arrival order; they must not block or call `read`; a listener that throws is logged and the rest still run
- Objects from `unwrap`, such as `ServerPlayer`, `ServerLevel` and `Connection`, are only safe to use on the game thread
- Sessions
  - bot: named after the bot; unwraps `ServerPlayer`, `Player`, `ServerLevel`, `Connection`, `RegistryAccess`, `MinecraftServer`; supports everything above
  - level: named by dimension id, such as `minecraft:overworld`; unwraps `ServerLevel`, `MinecraftServer`, `RegistryAccess`; supports `Picture` with a camera
  - joined server, on the client: named after the player; unwraps `Connection`, `RegistryAccess`, `ClientLevel`, `LocalPlayer`, `Player`, `Minecraft`; supports everything above; closes when the client disconnects
- Bots log in over the server's in-memory connection, answer keep-alives, pings and configuration, confirm teleports; a spawn completes once the spawn teleport is confirmed

## MCP endpoint

- `http://127.0.0.1:PORT/mcp`, port from `-Dheadlessmc.mcp.port`; the server defaults to 25613, the client starts no endpoint without it
- MCP 2025-11-25 over streamable HTTP, JSON answers only, no event stream; also answers clients asking for 2025-06-18 or 2025-03-26
- Every request needs `Authorization: Bearer TOKEN`; the token is in `mcp-token` in the server or client game folder, created with mode 0600 on first start
- A non-local `Origin` gets 403, a missing or wrong token 401, any method but POST 405; a body over 1 MiB or not one JSON-RPC object 400
- A failed tool answers `isError: true` with one plain line; failures other than bad arguments log their stack trace in the game log
- Claude Code: `{"mcpServers": {"minecraft": {"type": "http", "url": "http://127.0.0.1:PORT/mcp", "headers": {"Authorization": "Bearer TOKEN"}}}}` in a file passed with `--mcp-config`

### Generated tools

- One tool per registered action and key, its arguments the record's components plus `session`
  - actions by snake case name: `send_packet`, `send_raw_packet`, `chat`, `command`; answer `done`
  - keys as `read_` plus the name: `read_picture` answers a PNG image and its size
- `list_sessions {}`: each session's name with the actions, keys and events it supports
- `read_events {session, since?, limit?, types?}`: `{events, next, dropped}` from a ring of 2048 per session, recorded from the first tool call that names the session
  - `limit` 1..500, default 100; `types` filters the page after it is read
  - events over 8192 characters keep their plain fields and an `omitted` note
- `send_packet` arguments: `{"session":"builder","name":"minecraft:use_item_on","fields":{"hand":"MAIN_HAND","sequence":1,"blockHit":{"location":{"x":0.5,"y":-60.0,"z":0.5},"direction":"UP","blockPos":{"x":0,"y":-61,"z":0},"miss":false,"inside":false}}}`

### Server tools

- `spawn_bot {name, x?, y?, z?}`: position defaults to the world spawn
- `remove_bot {name}`
- `run_console_command {command}`: runs as the console at permission level 4; `{command, success, result, output: [lines]}`

## Checks

- `./gradlew test`: unit tests; `-Poffline=true` skips the one real Mojang download
- GameTests, contract checks included: start the `serverBot` run and run `/test runall`
- Contract checks on the client, offline mode on 127.0.0.1 only
  - server: copy a world into `server/run-bot/NAME`, set `level-name=NAME` in `server/run-bot/server.properties` with `online-mode=false` and `server-ip=127.0.0.1`, `./gradlew :server:runServerBot`
  - `serverBot` copies `server/defaultconfigs` into `server/run-bot/defaultconfigs`: no LAN advertising, no Sable UDP pipeline; NeoForge takes a file from there only when `server/run-bot/config` has none
  - `client` copies `client/defaultconfigs` into `client/run/defaultconfigs` the same way: Flywheel off
  - on its console: `setblock X Y Z stone`, `setblock X Y Z+2 stone`, `setworldspawn X Y+1 Z`, `gamerule spawnRadius 0`, `defaultgamemode creative`
  - client folder: `earlyWindowControl = false` in `client/run/config/fml.toml`, `soundCategory_master:0.0` in `client/run/options.txt`
  - client: `env -u DISPLAY -u WAYLAND_DISPLAY -u DBUS_SESSION_BUS_ADDRESS XDG_RUNTIME_DIR=$(mktemp -d) ALSOFT_DRIVERS=null ./gradlew --no-daemon :client:runClient -Pusername=NAME -Pjoin=127.0.0.1:PORT -PcontractChecksFloor=X,Y,Z+2`
  - `Contract checks finished` in `client/run/logs/latest.log`
