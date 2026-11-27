# headless-level-renderer

A NeoForge 1.21.1 dev server that renders pictures of its world, runs bot players inside the server, and serves both to agents over MCP.

- `library`: the renderer, a world and a camera in, a picture out (blocks only, no entities or block entities yet)
- `bot`: bot players that log in over the server's in-memory connection and act by sending a client's packets
- `server-mod`: the commands, the picture queue and the MCP endpoint
- `launcher/launcher.py`: copies a world, starts the server on it, calls its tools from the shell

## Launcher

- Python 3, no packages; runs the dev server in `server-mod/run-bot`, one server at a time
- `launcher/launcher.py start WORLD [--name NAME]`: copy the world folder to `server-mod/run-bot/NAME` (NAME defaults to the folder's name), build, pick free ports for the server, RCON and MCP, start the server with `-Xmx3G` in the background and wait until MCP answers
  - prints the MCP URL and the token file's path
  - `server.properties` keeps the new `level-name` and ports after the server stops
  - the server's output goes to `server-mod/run-bot/logs/launcher-NAME.log`
- `launcher/launcher.py stop NAME`: stop it (SIGTERM, the world is saved)
- `launcher/launcher.py list`: `NAME  URL  server port  pid  world folder`
- `launcher/launcher.py tools NAME`: each tool's name, description and arguments
- `launcher/launcher.py call NAME TOOL ['{"json": "arguments"}']`: call a tool
  - prints the result as JSON; a picture is written to `server-mod/run-bot/level-pictures/launcher/` and printed as `{"image": PATH}`
  - a tool error goes to stderr with exit status 1

## MCP endpoint

- `http://127.0.0.1:PORT/mcp`, port from `-Dheadlessrenderer.mcp.port` (default 25613)
- MCP 2025-11-25 over streamable HTTP, JSON answers only (no event stream); also answers clients asking for 2025-06-18 or 2025-03-26
- Every request needs `Authorization: Bearer TOKEN`; the token is in `mcp-token` in the server folder, created with mode 0600 on first start
- POST only; GET gets 405, a wrong token 401, a non-local `Origin` 403
- Methods: `initialize`, `notifications/initialized`, `ping`, `tools/list`, `tools/call`
- A failed tool answers `isError: true` with one plain line; the stack trace goes to the server log
- Claude Code: `{"mcpServers": {"minecraft": {"type": "http", "url": "http://127.0.0.1:PORT/mcp", "headers": {"Authorization": "Bearer TOKEN"}}}}` in a file passed with `--mcp-config`

### Bots

- `spawn_bot {name, x?, y?, z?}`: logs a bot in and places it; returns once it stands there
  - `{"name":"builder","x":220.5,"y":-60.0,"z":-3.5}`
- `remove_bot {bot}`, `list_bots {}` (a bot still logging in shows `loggingIn: true`)
- `set_bot_movement {bot, forward?, strafe_left?, jump?, sneak?, sprint?, yaw?, pitch?}`: the input the bot holds every tick; fields left out keep their value
- `act_as_bot {bot, actions: [...]}`: actions sent in order as the bot's packets, all checked before any is sent; returns two tick ends later
  - `use_item_on_block {x, y, z, face?, off_hand?}`, `use_item`, `attack {entity_id}`, `swing`, `select_slot {slot}`, `click_slot {slot, button?, click?}`, `close_container`, `drop {whole_stack?}`, `chat {text}`, `command {text}`, `respawn`
- `read_bot_state {bot, fields}`: only the named fields of `position`, `look`, `health`, `food`, `experience`, `effects`, `inventory`, `selected_slot`, `open_container`, `looked_at`, `nearby_entities`
  - `{"position":{"x":200.5,"y":-60.0,"z":0.5,"onGround":true,"dimension":"minecraft:overworld"},"health":20.0}`
- `read_bot_events {bot, since, limit?, types?}`: one event per packet the bot received, `{events, next, dropped}`; pass `next` as `since`

### Server

- `run_console_command {command}`: runs as the console; `{command, success, result, output: [lines]}`
- `control_time {action, ticks?}`: `freeze`, `unfreeze`, `step` (returns when the ticks have run), `sprint` (returns when the sprint ends)
- `read_tick_times {}`: the `/tick query` numbers, `{tickRate, frozen, sprinting, averageMs, targetMs, p50Ms, p95Ms, p99Ms}`
- `read_server_log {since, limit?, exceptions_only?}`: log lines with stack traces, `{lines, next, dropped}`, from a ring of 4096

### World

- `take_picture {bot | x, y, z, yaw, pitch; width?, height?}`: one picture as MCP image content, 640x360 by default, plus its file path
- `take_pictures_to_folder {name, cameras: [...], wait?}`: `{folder, paths, finished, failed}`
- `read_blocks {x1, y1, z1, x2, y2, z2, include_air?}`: at most 32768 blocks, `{palette: [states], blocks: [[x, y, z, palette index]]}`
- `read_nbt {entity}` or `{x, y, z}`: SNBT of an entity (id, UUID or player name) or a block entity

## Differences from vanilla

- Bots stop moving under `/tick freeze` and move only in stepped ticks; vanilla players keep moving while frozen
- Bots send no move packets: the server runs their physics, so its "moved wrongly" and "moved too quickly" checks never run for them

## Commands (operators)

- `/levelpicture X Y Z YAW PITCH [WIDTH HEIGHT]`: one PNG into `level-pictures/`, 1280x720 by default
- `/levelpictures FILE`: one picture per line of `level-picture-cameras/FILE` (`x y z yaw pitch [width height]`) into a new folder
- `/bot spawn|spawnmany|remove|removeall|list|state|events|say|hotbar|place|move|look|walkto|timeticks|heap`: dev commands for bots

## Checks

- `./gradlew :bot:test`: unit tests for the bot's packet handling
- GameTests run on the `serverBot` run: `/test runall`
