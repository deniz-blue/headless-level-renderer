<p align="center">
  <img src="docs/images/hero.webp" alt="A village on a river bank in Minecraft, drawn by Headless Level Renderer on a server with no window" width="100%">
</p>

<h1 align="center">Headless Level Renderer</h1>

<p align="center">
  Pictures of a Minecraft level from any camera, drawn on a server with no window and no player.
</p>

<p align="center">
  <a href="LICENSE"><img alt="MIT licence" src="https://img.shields.io/badge/licence-MIT-blue"></a>
  <img alt="NeoForge 1.21.1" src="https://img.shields.io/badge/NeoForge-1.21.1-orange">
  <img alt="Fabric 26.3" src="https://img.shields.io/badge/Fabric-26.3-blue">
  <img alt="Java 21 and 25" src="https://img.shields.io/badge/Java-21%20%7C%2025-red">
</p>

<p align="center">
  <a href="#gallery">Gallery</a> |
  <a href="#features">Features</a> |
  <a href="#install">Install</a> |
  <a href="#quick-start">Quick start</a> |
  <a href="docs/API.md">Java API</a> |
  <a href="docs/COMPANION.md">Companion protocol</a>
</p>

---

Headless Level Renderer (HLR) draws a loaded Minecraft level with the game's own renderer and hands back the pixels. It runs on a dedicated server, which has no renderer of its own, and on a client with no window. Mods use it as a library. Any other program on the machine can ask for a picture over HTTP through the companion mod, with `curl`.

Every picture on this page came out of `GET /picture` on a dedicated server.

## Gallery

<table>
  <tr>
    <td width="50%"><img src="docs/images/village-1.21.1.webp" alt="A village, NeoForge 1.21.1"></td>
    <td width="50%"><img src="docs/images/village-26.3.webp" alt="The same village, Fabric 26.3"></td>
  </tr>
  <tr>
    <td align="center">NeoForge 1.21.1</td>
    <td align="center">Fabric 26.3, same world and camera</td>
  </tr>
  <tr>
    <td><img src="docs/images/create.webp" alt="A Create machine: motor, shafts, cogwheels, a press over a depot"></td>
    <td><img src="docs/images/plateau-city.webp" alt="Buildings of a Japanese city as Minecraft blocks"></td>
  </tr>
  <tr>
    <td align="center">Create 6.0.10 on the 1.21.1 server</td>
    <td align="center">A city from <a href="#credits">Project PLATEAU</a></td>
  </tr>
</table>

<p align="center">
  <img src="docs/images/streaming.webp" alt="A camera flying over the village, streamed from the server" width="640">
  <br>
  A camera streaming from the server: 854x480 at 30 frames per second, about 5 ms to draw each frame.
</p>

## Features

- Draws chunks, entities, block entities and particles with the game's renderer, not a re-implementation
- A dedicated server draws any of its levels from any position, while it keeps running the game
- A client with no window joins a server and keeps its picture of the level current
- A camera renders one picture or streams frames at up to 240 per second
- Create, mod assets and Distant Horizons terrain are drawn on NeoForge 1.21.1
- Loads and generates no chunk. Chunks that were never generated are drawn empty
- The companion answers on a Unix socket in the game folder, so nothing listens on the network
- An opt-in localhost port with a bearer token, for tools that cannot open a socket
- A Java library with no socket in it, for mods that want the frames themselves

## Install

| | NeoForge 1.21.1 | Fabric 26.3 |
| --- | --- | --- |
| Java | 21 | 25 |
| companion jar | `hlr-companion-neoforge-1.21.1-0.1.0.jar` | `hlr-companion-fabric-26.3-0.1.0.jar` |

There are no published releases yet. Build from a checkout:

```sh
./gradlew build
```

The companion jar is in `neoforge-1.21.1/companion/build/libs` or `fabric-26.3/companion/build/libs`. It carries the library, so nothing else needs installing beside it.

A dedicated server draws with the game's client classes and LWJGL, which the Gradle server runs have and a stock server install does not. Today the way to run one is from the checkout:

```sh
./gradlew :neoforge-1.21.1:server:runServer    # game folder neoforge-1.21.1/server/run
./gradlew :fabric-26.3:companion:runServer     # game folder fabric-26.3/companion/run
```

A stock server with the companion jar in `mods` starts and answers `GET /`, but `GET /picture` fails with `NoClassDefFoundError: org/lwjgl/...`. Drawing on a server needs Linux with Mesa EGL. [docs/VERSIONS.md](docs/VERSIONS.md) lists what differs between the two versions.

## Quick start

### With curl

Start a server as above. A socket appears in its game folder:

```sh
curl --unix-socket hlr-companion.sock http://x/
```

```json
{"sessions":[{"name":"minecraft:overworld"},{"name":"minecraft:the_nether"},{"name":"minecraft:the_end"}]}
```

A picture of the overworld from a position:

```sh
curl --unix-socket hlr-companion.sock -G http://x/picture \
  -d session=minecraft:overworld \
  -d x=-428 -d y=84 -d z=285 -d yaw=195 -d pitch=14 \
  -d width=1280 -d height=720 -d fieldOfView=80 -d distanceInChunks=12 \
  -o village.png
```

The socket is owner-only (mode `0600`) and is deleted when the server stops. For a tool that cannot open one, set `port.enabled=true` in `config/hlr-companion.properties`. The port is on `127.0.0.1` and takes a bearer token:

```sh
curl -H "Authorization: Bearer $(cat hlr-companion-token)" \
  "http://127.0.0.1:$(cat hlr-companion-port)/picture?x=8&y=80&z=-260&yaw=0&pitch=20" -o picture.png
```

All parameters, status codes and the config file are in [docs/COMPANION.md](docs/COMPANION.md).

### From a mod

Depend on the mod `headless_level_renderer` and open a view on a level:

```java
LevelView view = LevelViews.open(level);
LevelCamera camera = view.createCamera(new CameraPose(8, 67, -260, 0, 20), 854, 480);
camera.render()
    .thenApply(frame -> PngEncoding.encode(frame.pixels()))
    .whenComplete((png, failure) -> view.close());
```

The library opens no socket and no port. [docs/API.md](docs/API.md) has the rest: cameras, streaming, options, and how to hand your own levels to the endpoint.

## Modules

| module | |
| --- | --- |
| `api` | the interfaces and values, no Minecraft code |
| `companion-http` | the HTTP server on a socket or port, depends on `api` only |
| `neoforge-1.21.1/render`, `fabric-26.3/render` | the library for each version |
| `neoforge-1.21.1/companion`, `fabric-26.3/companion` | the `hlr_companion` mod, which carries the library |
| `neoforge-1.21.1/windowless-client` | a client with no window, for serving the level of a server it has joined |

[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) covers the dev runs, the GameTests and the stream measurement.

## Credits

The city picture uses buildings from [Project PLATEAU](https://www.mlit.go.jp/plateau/), the 3D city models published by Japan's Ministry of Land, Infrastructure, Transport and Tourism, as Minecraft worlds from [codeforadachi/plateau2minecraft-dataset](https://github.com/codeforadachi/plateau2minecraft-dataset). PLATEAU data is licensed CC BY 4.0.

Headless Level Renderer is not made by or affiliated with Mojang or Microsoft. Minecraft is their trademark.

## Licence

[MIT](LICENSE)
