# Companion

`hlr-companion` is the mod that lets other programs on the same machine ask for pictures. The [library](API.md) opens nothing; this mod is the only thing that starts an endpoint.

| runs on | NeoForge 1.21.1 | Fabric 26.3 |
| --- | --- | --- |
| dedicated server: any of its levels | yes | yes |
| client, windowed or [windowless](VERSIONS.md#windowless-client): the server it has joined | yes | no |

One jar per version carries the library with it. The mod id is `hlr_companion`.

## Transports

Both speak the same HTTP/1.1, `GET` only, one request per connection (`Connection: close`).

| | socket | port |
| --- | --- | --- |
| default | on | off |
| address | `hlr-companion.sock` in the game folder | `127.0.0.1`, the number in `hlr-companion-port` |
| who may ask | whoever may open the file: mode `0600` where the system has permissions | `Authorization: Bearer TOKEN`, token in `hlr-companion-token`, mode `0600` |
| `Origin` header | not checked | if sent, must be `localhost`, `127.0.0.1` or `[::1]` |

- the socket is a Unix domain socket: Linux, macOS, Windows 10 1803 and later
- a socket path is limited to about 100 bytes, so a deeply nested game folder may not bind
- a stale socket file is removed at start; a file another process is listening on stops the endpoint with an error in the log
- the socket file is deleted at stop
- the port and token files are created when the port is switched on

```sh
curl --unix-socket /path/to/game/hlr-companion.sock 'http://x/'
curl --unix-socket /path/to/game/hlr-companion.sock 'http://x/picture?x=8&y=80&z=-260&yaw=0&pitch=20' -o picture.png
curl -H "Authorization: Bearer $(cat hlr-companion-token)" "http://127.0.0.1:$(cat hlr-companion-port)/"
```

## Config

`config/hlr-companion.properties` in the game folder, the same file on both versions and on both sides, written with these values on first start.

| key | default | |
| --- | --- | --- |
| `socket.enabled` | `true` | serve `hlr-companion.sock` |
| `port.enabled` | `false` | serve a port on `127.0.0.1` |
| `port.number` | `0` | 0 picks a free port at each start |

- a server starts the endpoint when it has started, a client when the game has loaded
- errors are `{"error": "..."}`

| status | |
| --- | --- |
| 401 | port: missing or wrong token |
| 403 | port: other `Origin` |
| 404 | unknown path |
| 405 | method other than `GET` |
| 431 | request head over 16 KiB |
| 503 | 32 connections already open |

## GET /

```json
{"sessions": [{"name": "minecraft:overworld"}]}
```

- what can be pictured
- server: one per dimension
- client: the player's name while joined to a server

## GET /picture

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
- a server keeps the view of a picture for the next picture of the same level, which then draws again only what changed or came into range
  - it is closed after 60 seconds without a picture, or sooner when the heap after a collection is over 80 % full; `-Dhlr.keptViewSeconds=N` changes the 60, and 0 keeps none
  - it holds 20 to 70 MB of heap and the vertex data of its sections in video memory; measured on two test worlds, that was 24 to 43 MB at `distanceInChunks=6`, 47 to 149 MB at 12 and about 150 MB at 24

| status | |
| --- | --- |
| 400 | bad, unknown or repeated parameter; `session` needed; no camera on a server |
| 404 | no such session, or none yet |
| 500 | the picture failed, stack trace in the game log |
