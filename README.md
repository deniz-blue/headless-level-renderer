# HeadlessMC

NeoForge 1.21.1. Sessions that render, send and receive packets, chat and run commands: bots inside a dedicated server, and a windowless client joined to a server.

## Modules

- `api`: interfaces and value records, no Minecraft imports
  - `Session`: `perform(Action<R>) -> CompletionStage<R>`, `read(Key<V>) -> V`, `subscribe(Class<E>, listener) -> Subscription`, `unwrap(Class<T>) -> Optional<T>`, `registered() -> Registered`
  - `Action<R>`, `Key<V>`, `Event`: open marker interfaces
  - `Registry`: `onAction`, `onRead`, `publishes`, each with the type a session must unwrap to support it
  - `Extension`: `register(Registry)`, found with `ServiceLoader`
  - `Image(width, height, rgba)`, `@Description` for tool text
- `session`: `HandledSession`, the base both adapters extend (thread rules, support checks, lazy event sources); `HandlerRegistry`; `Extensions.discover()`
- `packets`: `SendPacket(name, fields)`, `SendRawPacket(name, body)`, event `PacketReceived(name, fields)`
  - names are packet ids in the connection's current protocol and direction, `minecraft:` optional
  - fields are built and read by reflection over the version's packet classes, then normalised through the protocol codec
  - JSON forms: records and `net.minecraft` classes as objects of their fields; enums by name; `Component`, `ItemStack`, `BlockState`, particles and data components through their codecs; NBT as SNBT; holders, resource keys and registry entries as ids; `byte[]` as base64; `BitSet` as the indices that are set
- `chat`: `Chat(text)`, `Command(text)`, event `ChatReceived(text, sender)` (player chat, disguised chat, system chat outside the action bar)
- `render`: key `Picture(camera?, width, height, options?)` -> `Image`; `Camera(x, y, z, yaw, pitch)`; no camera means the session player's eyes
  - `LevelViewOptions(brightness, fieldOfView, distanceInChunks, smoothLighting)`, as Minecraft's video settings of those names; `LevelViewOptions.DEFAULT` is full brightness (Bright), 70 degrees, six chunks, smooth lighting on
  - entities and block entities drawn by Minecraft's own renderers from the live level
  - entities are tessellated on the level's thread (each frame on a client, each tick on a server) and drawn on the render thread
  - an entity or block entity type whose renderer throws is logged once and skipped by every view after that
  - particles: a client view draws the client's own particles, which Minecraft spawns only near the player
    - a server view runs vanilla block `animateTick` around its own camera and draws its own torch flames (also soul and small flames), smoke and campfire smoke; other particle types are not drawn; a block whose `animateTick` throws is logged once and skipped
    - some blocks' `animateTick` draws from the level's random, so an open server view shifts the server's random sequence
  - with Sable installed (optional): sublevels' plot chunks, and the block entities and entities in them, are drawn with their pose (`renderPose` on a client, `logicalPose` on a server); mobs and players riding a sublevel are drawn where Sable carries them
    - name tags on a sublevel face the camera, as vanilla's do
    - plot faces are shaded by the way they face in the world, as Sable shades them; on a server the shade is baked when a plot section is meshed, and the sublevel's sections are meshed again after it turns 2 degrees
  - on a server: Fancy graphics, as a client's default (leaves are see-through)
  - on a server: blocks and entities from mods use the mods' resource packs; mods' block entity renderers and model swaps are client setup that a server never runs
  - with Create on a server: shafts, cogwheels, large cogwheels, encased shafts, gantry shafts, the shafts of creative motors, bearings, pistons and gantry carriages, the carriage's cogs, gearboxes, clutches, gearshifts, chain drives, encased cogwheels, turntables, powered shafts, crushing wheels, fans with their propellers, millstones, pumps, drills, saws, hand cranks, valve handles, speed controllers and windmill and clockwork bearings turn, and press heads and mixer whisks move, drawn from Create's block models with its speed and angle offsets
  - with Create on a server: belts draw with their texture scrolling at the belt's speed, their pulleys turning and the items on them (no shadow under the items)
  - with Create on a server: the blaze inside a blaze burner draws in each heat state with its rods, flame, goggles and hat; an unfed blaze faces the picture's camera instead of the nearest player
  - with Create on a server: speedometers and stressometers draw their shaft, head and dial, the dial at the reading the gauge has
  - with Create on a server: belt tunnels draw their flaps, swinging as items pass; funnels and belt funnels draw theirs hanging still, because how far a funnel's flap swings is not public in Create
  - with Create on a server: Create blocks and Create's partial models with see-through texture pixels draw cutout or translucent, read from their textures
  - with Create on a server: contraptions (bearing, piston, gantry, minecart) draw their blocks from Create's block models, moved and turned as the contraption entity is, with ambient occlusion among their own blocks and each corner lit by the world block it sits in, and the bearing's top plate turns with them
  - with Create on a server: the turning parts and contraption blocks are shaded by Minecraft's two level light directions, as Create shades them, not by block face
  - with Create on a server: chests and other block entities inside a contraption draw with their own renderers, standing still; parts Create animates while moving (drills, saws, harvesters) and the Create block entity parts not listed above are missing
  - with Create on a client: Flywheel must be off (`backend = "flywheel:off"` in `flywheel-client.toml`, a default in `client/defaultconfigs`); with Flywheel on, Create draws its kinetic blocks only through Flywheel and they are missing from pictures
  - on a server: no players; state that only a client animates stays at rest (chest and shulker lids, enchanting table books, `AnimationState` mobs such as wardens, frogs and camels); entities move 20 times a second; no fishing lines
  - heights, biome colours (no blending between biomes), light, sky and fog come from the level as vanilla computes them; no sun, moon, stars or clouds
  - on a server level: the chunks it needs are loaded through the level's chunk source, generated if they never were, before the copy
  - on a joined client: only the chunks it has loaded
  - `LevelViews.open(level, camera, width, height, options?) -> LevelView` for a moving camera: `moveCamera(camera)` from any thread, `stream(framesPerSecond, frame -> ...) -> Subscription`, `takeStatistics() -> FrameStatistics`, `close()`
  - a view copies a section once when it comes into range and again when a block or its light changes; each game tick spends at most 3 ms copying new columns
  - sections are meshed on a worker pool and kept on the GPU between frames; a frame draws them and reads its pixels back without waiting for the GPU
  - frames reach the consumer in order on one delivery thread; a frame still waiting when the next is due is dropped
  - while a client view streams, the client's loop runs at up to four times the stream's frame rate
- `install`: Mojang version manifest -> client jar, libraries, asset index and objects, each checked against its SHA-1
  - `Installer.mojang(root).install("1.21.1") -> Installation(version, classpath, mainClass, assetsFolder, assetIndex)`
  - layout under root: `versions/V/V.json`, `versions/V/V.jar`, `libraries/...`, `assets/indexes`, `assets/objects`
  - vanilla only; library rules by OS, feature-gated libraries left out
- `client`: client adapter
  - no window: GLFW on its null platform, the window has no context, a surfaceless EGL context (Mesa) stands in; no buffer swap, no draw to the missing screen
  - needs `earlyWindowControl = false` in `config/fml.toml`, or it stops at start
  - `JoinedServerSession`: one per server this client joins (quick play or the connect screen), from login until it disconnects; offline-mode servers only
  - the world and GUI are not drawn while in a level; pictures still are
  - MCP endpoint when `-Dheadlessmc.mcp.port` is set; token in `mcp-token` in the game folder
  - `client` run: `-Pusername=NAME` and `-Pjoin=HOST:PORT` join at start through quick play
  - never loads the sound engine
- `server`: server adapter; bot sessions, level sessions, the MCP endpoint
- `tests`: every check that is not a unit test; loaded by the `serverBot` and `client` runs, part of no adapter
  - `ContractChecks`: seven checks any session runs through the API alone, on a `Stage` (one floor block with air above)
  - `tests.server`: GameTests, the contract checks against bots plus `BotGameTests`, in the `bot_arena` structure; `ServerGameTests` registers them on the dedicated server only
  - `tests.client`: `ContractChecksOnJoin`; the `client` run with `-PcontractChecksFloor=X,Y,Z` runs the contract checks once joined, after putting stone in the first hotbar slot with `set_creative_mode_slot`; results in the client log
- Each adapter ships one `META-INF/services/lt.tsx.headlessmc.api.Extension` listing the extensions it runs; library modules ship none (their source sets merge into one mod and the files would collide)

## Contract

- `perform`, `read`, `subscribe`, `unwrap` and `registered` may be called from any thread
- Handlers and event sources run on the session's game thread: the server thread for bots and levels, the client main thread on the client
- `perform` completes on the game thread or the network thread (the client's netty thread on the client)
  - `SendPacket`, `SendRawPacket`, `Chat`, `Command`: once the packet is written to the connection; effects show up later as events
  - a session that does not support the action, or is closed, fails the stage with `UnsupportedOperationException` or `IllegalStateException`
- `read` blocks until the value is ready
  - on the game thread it throws `IllegalStateException`
  - `Picture` is a view that draws one frame once every section in sight is copied, meshed and uploaded; copying starts at the end of the first game tick after `read` was called (server tick, or client tick on a client)
  - closing the session fails reads that are waiting
- `subscribe` starts the event's source on first use; a `perform` called after `subscribe` returns is seen by it
- Listeners run on the session's network thread, one at a time, in packet arrival order; they must not block or call `read`; a listener that throws is logged and the rest still run
- Objects from `unwrap` (`ServerPlayer`, `ServerLevel`, `Connection`, ...) are only safe to use on the game thread
- Sessions
  - bot: named after the bot; unwraps `ServerPlayer`, `ServerLevel`, `Connection`, `RegistryAccess`, `MinecraftServer`; supports everything above
  - level: named by dimension id (`minecraft:overworld`); unwraps `ServerLevel`, `MinecraftServer`, `RegistryAccess`; supports `Picture` with a camera
  - joined server (client): named after the player; unwraps `Connection`, `RegistryAccess`, `ClientLevel`, `LocalPlayer`, `Player`, `Minecraft`; supports everything above; closes when the client disconnects
- Bots log in over the server's in-memory connection, answer keep-alives, pings and configuration, confirm teleports; a spawn completes once the spawn teleport is confirmed

## MCP endpoint

- `http://127.0.0.1:PORT/mcp`, port from `-Dheadlessmc.mcp.port` (server default 25613; the client starts none without it)
- MCP 2025-11-25 over streamable HTTP, JSON answers only (no event stream); also answers clients asking for 2025-06-18 or 2025-03-26
- Every request needs `Authorization: Bearer TOKEN`; the token is in `mcp-token` in the server or client game folder, created with mode 0600 on first start
- POST only; GET gets 405, a wrong token 401, a non-local `Origin` 403
- A failed tool answers `isError: true` with one plain line; the stack trace goes to the server log
- Claude Code: `{"mcpServers": {"minecraft": {"type": "http", "url": "http://127.0.0.1:PORT/mcp", "headers": {"Authorization": "Bearer TOKEN"}}}}` in a file passed with `--mcp-config`

### Generated tools

- One tool per registered action and key, its arguments the record's components plus `session`
  - actions by snake case name: `send_packet`, `send_raw_packet`, `chat`, `command`; answer `done`
  - keys as `read_` plus the name: `read_picture` answers MCP image content
- `list_sessions {}`: each session's name with the actions, keys and events it supports
- `read_events {session, since?, limit?, types?}`: `{events, next, dropped}` from a ring of 2048 per session, recorded from the first tool call that names the session
  - events over 8192 characters keep their plain fields and an `omitted` note
- `{"session":"builder","name":"minecraft:use_item_on","fields":{"hand":"MAIN_HAND","sequence":1,"blockHit":{"location":{"x":0.5,"y":-60.0,"z":0.5},"direction":"UP","blockPos":{"x":0,"y":-61,"z":0},"miss":false,"inside":false}}}`

### Server tools

- `spawn_bot {name, x?, y?, z?}`, `remove_bot {name}`
- `run_console_command {command}`: `{command, success, result, output: [lines]}`

## Checks

- `./gradlew test`: unit tests (`-Poffline=true` skips the one real Mojang download)
- GameTests, contract checks included: start the `serverBot` run and run `/test runall`
- Contract checks on the client, offline mode on 127.0.0.1 only
  - server: copy a world into `server/run-bot/NAME`, set `level-name=NAME` in `server/run-bot/server.properties` (keep `online-mode=false`, `server-ip=127.0.0.1`), `./gradlew :server:runServerBot`
  - `serverBot` copies `server/defaultconfigs` (no LAN advertising, no Sable UDP) into `server/run-bot/defaultconfigs`; NeoForge takes a file from there only when `server/run-bot/config` has none
  - `client` copies `client/defaultconfigs` (Flywheel off) into `client/run/defaultconfigs` the same way
  - on its console: `setblock X Y Z stone`, `setblock X Y Z+2 stone`, `setworldspawn X Y+1 Z`, `gamerule spawnRadius 0`, `defaultgamemode creative` (with an empty `ops.json` there is no spawn protection)
  - client folder: `earlyWindowControl = false` in `client/run/config/fml.toml`, `soundCategory_master:0.0` in `client/run/options.txt`
  - client: `env -u DISPLAY -u WAYLAND_DISPLAY -u DBUS_SESSION_BUS_ADDRESS XDG_RUNTIME_DIR=$(mktemp -d) ALSOFT_DRIVERS=null ./gradlew --no-daemon :client:runClient -Pusername=NAME -Pjoin=127.0.0.1:PORT -PcontractChecksFloor=X,Y,Z+2`
  - `Contract checks finished` in `client/run/logs/latest.log`
