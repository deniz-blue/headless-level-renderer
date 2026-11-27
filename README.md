# HeadlessMC

NeoForge 1.21.1. Sessions that render, send and receive packets, chat and run commands; bots inside a dedicated server are the first kind of session.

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
- `render`: key `Picture(camera?, width, height)` -> `Image`; `Camera(x, y, z, yaw, pitch)`; no camera means the session player's eyes
  - six chunks out, 70 degree field of view, blocks only (no entities or block entities)
- `install`: Mojang version manifest -> client jar, libraries, asset index and objects, each checked against its SHA-1
  - `Installer.mojang(root).install("1.21.1") -> Installation(version, classpath, mainClass, assetsFolder, assetIndex)`
  - layout under root: `versions/V/V.json`, `versions/V/V.jar`, `libraries/...`, `assets/indexes`, `assets/objects`
  - vanilla only; library rules by OS, feature-gated libraries left out
- `client`: client adapter; `SaveFolderSession` reads `Picture` from a save folder; sound capture
- `server`: server adapter; bot sessions, level sessions, `/bot`, `/levelpicture`, the MCP endpoint
- `conformance`: checks any session runs through the API alone; run as GameTests against bots
- Each adapter ships one `META-INF/services/lt.tsx.headlessmc.api.Extension` listing the extensions it runs; library modules ship none (their source sets merge into one mod and the files would collide)

## Contract

- `perform`, `read`, `subscribe`, `unwrap` and `registered` may be called from any thread
- Handlers and event sources run on the session's game thread: the server thread for bots and levels, the client main thread on the client
- `perform` completes on the game thread or the network thread
  - `SendPacket`, `SendRawPacket`, `Chat`, `Command`: once the packet is written to the connection; effects show up later as events
  - a session that does not support the action, or is closed, fails the stage with `UnsupportedOperationException` or `IllegalStateException`
- `read` blocks until the value is ready
  - on the game thread it throws `IllegalStateException`
  - `Picture` shows the blocks as of the end of a game tick that ended after `read` was called
  - closing the session fails reads that are waiting
- `subscribe` starts the event's source on first use; a `perform` called after `subscribe` returns is seen by it
- Listeners run on the session's network thread, one at a time, in packet arrival order; they must not block or call `read`; a listener that throws is logged and the rest still run
- Objects from `unwrap` (`ServerPlayer`, `ServerLevel`, `Connection`, ...) are only safe to use on the game thread
- Sessions
  - bot: named after the bot; unwraps `ServerPlayer`, `ServerLevel`, `Connection`, `RegistryAccess`, `MinecraftServer`; supports everything above
  - level: named by dimension id (`minecraft:overworld`); unwraps `ServerLevel`, `MinecraftServer`, `RegistryAccess`; supports `Picture` with a camera
  - save folder (client): unwraps `SaveFolderLevel`; supports `Picture` with a camera
- Bots log in over the server's in-memory connection, answer keep-alives, pings and configuration, confirm teleports; a spawn completes once the spawn teleport is confirmed

## Launcher

- Python 3, no packages; runs the dev server in `server/run-bot`, one server at a time
- `launcher/launcher.py start WORLD [--name NAME]`: copy the world folder to `server/run-bot/NAME`, build, pick free ports for the server, RCON and MCP, start the server with `-Xmx3G` in the background and wait until MCP answers
  - prints the MCP URL and the token file's path
  - `server.properties` keeps the new `level-name` and ports after the server stops
  - the server's output goes to `server/run-bot/logs/launcher-NAME.log`
- `launcher/launcher.py stop NAME`: stop it (SIGTERM, the world is saved)
- `launcher/launcher.py list`: `NAME  URL  server port  pid  world folder`
- `launcher/launcher.py tools NAME`: each tool's name, description and arguments
- `launcher/launcher.py call NAME TOOL ['{"json": "arguments"}']`: call a tool
  - prints the result as JSON; a picture is written to `server/run-bot/level-pictures/launcher/` and printed as `{"image": PATH}`
  - a tool error goes to stderr with exit status 1

## MCP endpoint

- `http://127.0.0.1:PORT/mcp`, port from `-Dheadlessmc.mcp.port` (default 25613)
- MCP 2025-11-25 over streamable HTTP, JSON answers only (no event stream); also answers clients asking for 2025-06-18 or 2025-03-26
- Every request needs `Authorization: Bearer TOKEN`; the token is in `mcp-token` in the server folder, created with mode 0600 on first start
- POST only; GET gets 405, a wrong token 401, a non-local `Origin` 403
- A failed tool answers `isError: true` with one plain line; the stack trace goes to the server log
- Claude Code: `{"mcpServers": {"minecraft": {"type": "http", "url": "http://127.0.0.1:PORT/mcp", "headers": {"Authorization": "Bearer TOKEN"}}}}` in a file passed with `--mcp-config`

### Generated tools

- One tool per registered action and key, its arguments the record's components plus `session`
  - actions by snake case name: `send_packet`, `send_raw_packet`, `chat`, `command`; answer `done`
  - keys as `read_` plus the name: `read_picture` answers MCP image content and saves the PNG under `level-pictures/mcp/`
- `read_events {session, since?, limit?, types?}`: `{events, next, dropped}` from a ring of 2048 per session, recorded from the first tool call that names the session
  - events over 8192 characters keep their plain fields and an `omitted` note
- `{"session":"builder","name":"minecraft:use_item_on","fields":{"hand":"MAIN_HAND","sequence":1,"blockHit":{"location":{"x":0.5,"y":-60.0,"z":0.5},"direction":"UP","blockPos":{"x":0,"y":-61,"z":0},"miss":false,"inside":false}}}`

### Server tools

- `spawn_bot {name, x?, y?, z?}`, `remove_bot {name}`, `list_sessions {}`
- `run_console_command {command}`: `{command, success, result, output: [lines]}`
- `read_server_log {since, limit?, exceptions_only?}`: `{lines, next, dropped}` from a ring of 4096

## Commands (operators)

- `/levelpicture X Y Z YAW PITCH [WIDTH HEIGHT]`: one PNG into `level-pictures/`, 1280x720 by default
- `/levelpictures FILE`: one picture per line of `level-picture-cameras/FILE` (`x y z yaw pitch [width height]`) into a new folder
- `/bot spawn|spawnmany|remove|removeall|list|say|heap|stalllogins`

## Checks

- `./gradlew test`: unit tests (`-Poffline=true` skips the one real Mojang download)
- GameTests, conformance checks included: start the `serverBot` run (or the launcher) and run `/test runall`
  - the GameTest server run is not used: it allows one player and does not wait between ticks
