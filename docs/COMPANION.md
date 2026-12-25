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
| `warmUp.enabled` | `false` | a dedicated server draws one picture of its spawn as it starts |

- a server starts the endpoint when it has started, a client when the game has loaded
- the warm-up picture takes the first picture after a start from about 6 s to 1.5 s on NeoForge 1.21.1 and from 11 s to 2.3 s on Fabric 26.3. Off, which is the default, the renderer takes no memory until a picture is asked for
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
  - the server process does not give that memory back to the system when the view closes (see below for when it does), and this is not a leak: 20 pictures in a row at `distanceInChunks=12`, each after the last view closed and a full collection, stayed flat after the third (1.21.1: 1416 MB resident with 242 MB of live heap; 26.3: 1899 MB with 333 MB)
  - what stays is heap the collector has not returned to the system (G1 keeps what it has committed), free memory glibc keeps in its arenas, and driver buffers
  - starting the server with `-XX:G1PeriodicGCInterval=5000 -XX:MaxHeapFreeRatio=30 -XX:MinHeapFreeRatio=10` gave back about a third of it (1.21.1: 1641 to 1025 MB after 8 pictures, 26.3: 2125 to 1311 MB), and adding `-XX:+UnlockExperimentalVMOptions -XX:TrimNativeHeapInterval=5000` (Java 21 and later) another 200 MB on 1.21.1; repeat pictures ran at 0.8 to 0.9 per second with the flags and 0.8 without, and the images were byte for byte the same
  - the periodic collection costs idle CPU: about 100 to 140 ms per second with the 5000 ms interval, 70 with 10000 and 54 with 30000, against 30 to 55 without; 10000 gave back nearly as much as 5000
- a NeoForge 1.21.1 server loads the client's models and textures for its first picture, and drops them after 5 minutes without one
  - `-Dhlr.releaseAfterSeconds=N` changes the 300, and 0 keeps them
  - a load ends with a trim of glibc's arenas; once no view is open and nobody is online, one full collection shrinks the heap, which stops the server for about a second
  - dropping them does the same collection and trim; with a pack of 85 mods that took 0.25 s and left the process as small as before the first picture
  - the picture after that loads them again, 5 to 7 s with that pack, and is byte for byte what it was
  - with a pack of 87 mods, four cores and `-Xmx4G`, the first picture made the process about 1 GB larger while it was made; a minute later, with nobody online, it was within 0.3 GB of its size before the picture
  - of that 1 GB about 0.6 GB is Java heap, less than half of it live, and the rest is native memory of the software renderer: its textures, its compiler and freed memory glibc had not returned
  - `-XX:MinHeapFreeRatio=10 -XX:MaxHeapFreeRatio=30` on the server lowered the peak with that pack from 4.1 to 3.5 GB, with about 60 % more collections, none of them longer

| status | |
| --- | --- |
| 400 | bad, unknown or repeated parameter; `session` needed; no camera on a server |
| 404 | no such session, or none yet |
| 500 | the picture failed, stack trace in the game log |
