<p align="center">
  <img src="docs/images/hero.webp" alt="A village on a river bank" width="100%">
</p>

<h1 align="center">Headless Level Renderer</h1>

<p align="center">
  A library mods use to draw a Minecraft level from any camera, on a dedicated server or on a client with no window.
  Minecraft world rendering on dedicated servers or headless clients

<p align="center">
  <a href="LICENSE"><img alt="MIT licence" src="https://img.shields.io/badge/licence-MIT-blue"></a>
  <img alt="NeoForge 1.21.1" src="https://img.shields.io/badge/NeoForge-1.21.1-orange">
  <img alt="Fabric 26.3" src="https://img.shields.io/badge/Fabric-26.3-blue">
  <img alt="Java 21 and 25" src="https://img.shields.io/badge/Java-21%20%7C%2025-red">
  <img alt="Linux with Mesa EGL" src="https://img.shields.io/badge/Linux-Mesa%20EGL-lightgrey">
</p>

> [!WARNING]
> **AI Slop Notice:** This project, while designed by a human, was mostly implemented using AI agents. The code is most likely cursed. Use at your own risk!

## Gallery

<table>
  <tr>
    <td width="50%"><img src="docs/images/village-1.21.1.webp" alt="A village"></td>
    <td width="50%"><img src="docs/images/village-26.3.webp" alt="The same village"></td>
  </tr>
  <tr>
    <td align="center">NeoForge 1.21.1</td>
    <td align="center">Fabric 26.3, same world and camera</td>
  </tr>
  <tr>
    <td><img src="docs/images/create.webp" alt="A Create machine"></td>
    <td><img src="docs/images/nether-26.3.webp" alt="The Nether"></td>
  </tr>
  <tr>
    <td align="center">Create 6.0.10, NeoForge 1.21.1</td>
    <td align="center">The Nether, Fabric 26.3 stock server</td>
  </tr>
  <tr>
    <td><img src="docs/images/night-1.21.1.webp" alt="The village at night"></td>
    <td><img src="docs/images/night-26.3.webp" alt="The village at night"></td>
  </tr>
  <tr>
    <td align="center">Night, NeoForge 1.21.1</td>
    <td align="center">Night, Fabric 26.3: stars, same camera</td>
  </tr>
</table>

<p align="center">
  <img src="docs/images/streaming.webp" alt="A camera flying over the village" width="640">
  <br>
  A streaming camera: 854x480, 30 frames per second, about 5 ms to draw a frame
</p>

## Using the library

- There is no Maven coordinate yet. Run `./gradlew build` and put the jar from `neoforge-1.21.1/render/build/libs` or `fabric-26.3/render/build/libs` on your compile classpath
- Depend on the mod `headless_level_renderer` in your `neoforge.mods.toml` or `fabric.mod.json`
- Drawing on a dedicated server needs Linux with Mesa EGL
- Fabric 26.3 server: a stock install with Fabric API and the jar in `mods` draws. The first start downloads the client jar and LWJGL, 78 MB, from Mojang into `hlr-minecraft-client` in the game folder. Later starts need no network
- NeoForge 1.21.1 server: a stock install with the companion jar and `hlr-stock-server` in `mods` draws. The first start downloads about 85 MB from Mojang and NeoForged (the NeoForge installer, the client libraries and LWJGL) into `hlr-minecraft-client` in the game folder, 54 s on the test machine. Later starts need no network

### Versions

| | NeoForge 1.21.1 | Fabric 26.3 |
| --- | --- | --- |
| Java | 21 | 25 |
| Stock dedicated server | yes | yes |
| Windowless client | yes | - |
| Players on a server | yes | - |
| Particles | yes | - |
| Sun, moon and stars | - | yes |
| Create | yes | - |
| Distant Horizons | yes | - |

`-` is not supported. [docs/VERSIONS.md](docs/VERSIONS.md) has the rest.

### Example

```java
LevelView view = LevelViews.open(level);
LevelCamera camera = view.createCamera(new CameraPose(8, 67, -260, 0, 20), 854, 480);
camera.render()
    .thenApply(frame -> PngEncoding.encode(frame.pixels()))
    .whenComplete((png, failure) -> view.close());
```

- The library opens no socket and no port
- It loads and generates no chunk. Chunks never generated are drawn empty
- [docs/API.md](docs/API.md): cameras, streaming, options

## The companion

`hlr_companion` is a mod that serves the library to programs that are not mods. It is the only part that opens a socket.

- Build with `./gradlew build` and put the jar from `neoforge-1.21.1/companion/build/libs` or `fabric-26.3/companion/build/libs` in `mods`. It carries the library. A stock NeoForge server also needs the jar from `neoforge-1.21.1/stock-server/build/libs`
- The socket `hlr-companion.sock` appears in the game folder. It is owner-only (mode `0600`) and is deleted when the server stops

```sh
curl --unix-socket hlr-companion.sock http://x/
```

```json
{"sessions":[{"name":"minecraft:overworld"},{"name":"minecraft:the_nether"},{"name":"minecraft:the_end"}]}
```

```sh
curl --unix-socket hlr-companion.sock -G http://x/picture \
  -d session=minecraft:overworld \
  -d x=-428 -d y=84 -d z=285 -d yaw=195 -d pitch=14 \
  -d width=1280 -d height=720 -d fieldOfView=80 -d distanceInChunks=12 \
  -o village.png
```

- For a tool that cannot open a socket, set `port.enabled=true` in `config/hlr-companion.properties`. The port is on `127.0.0.1` and takes a bearer token:

```sh
curl -H "Authorization: Bearer $(cat hlr-companion-token)" \
  "http://127.0.0.1:$(cat hlr-companion-port)/picture?session=minecraft:overworld&x=8&y=80&z=-260&yaw=0&pitch=20" -o picture.png
```

[docs/COMPANION.md](docs/COMPANION.md) has all parameters, status codes and the config file.

## Modules

| module | |
| --- | --- |
| `api` | interfaces and values, no Minecraft code |
| `install` | Mojang downloader, used by the Fabric 26.3 library and the NeoForge 1.21.1 stock server jar to fetch client classes |
| `companion-http` | HTTP server on a socket or port, depends on `api` only |
| `neoforge-1.21.1/render`, `fabric-26.3/render` | the library |
| `neoforge-1.21.1/companion`, `fabric-26.3/companion` | the `hlr_companion` mod, which carries the library |
| `neoforge-1.21.1/stock-server` | `hlr-stock-server`, a jar that lets a stock NeoForge server draw |
| `neoforge-1.21.1/windowless-client` | a client with no window that serves the level of a server it has joined |

[docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) covers dev runs, GameTests and the stream measurement.

## Known issues

- Sodium: on a NeoForge 1.21.1 server with Sodium 0.8.13, 0.6–2.6% of pixels differ from one without it (the server loads Sodium's block models, leaf textures and cloud shader)
- Sodium 0.8.15 needs NeoForge 21.1.262 or newer; this builds against 21.1.249
- a client with Sodium is untested
- at night, block light is weak on 26.3 (lit houses come out grey) and 1.21.1 has no stars
- the shader light direction is global, so views of two dimensions drawn at the same time may race
- the first picture takes about 7 s (class loading and JIT)
- client-side animations (chest lids, the enchanting table book, mob animations) don't run on server views
- players on a server are not drawn in server views
- player heads with real skins are untested with no network
- biome blending past the loaded area uses the first camera's biome

## Credits

The Create picture shows [Create](https://github.com/Creators-of-Create/Create).

Headless Level Renderer is not made by or affiliated with Mojang or Microsoft. Minecraft is their trademark.

## Licence

[MIT](LICENSE)
