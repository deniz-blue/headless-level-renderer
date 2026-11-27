#!/usr/bin/env python3
"""Start, stop and call the dev server (server/run-bot). One server at a time."""
import argparse, base64, json, os, re, shutil, signal, socket, subprocess, sys, time, urllib.error, urllib.request
from pathlib import Path

REPO = Path(__file__).resolve().parent.parent
RUN = REPO / "server" / "run-bot"
LAUNCH_SCRIPT = REPO / "server" / "build" / "moddev" / "runServerBot.sh"
STATE = RUN / "launcher.json"
TOKEN = RUN / "mcp-token"
PICTURES = RUN / "level-pictures" / "launcher"
GRADLE_TASKS = [":server:classes", ":server:gametestClasses", *(f":{module}:jar" for module in ("api", "session", "mcp", "packets", "chat", "render", "conformance")),
                ":server:prepareServerBotRun", ":server:createServerBotLaunchScript"]
PROTOCOL_VERSION = "2025-11-25"
START_TIMEOUT_SECONDS = 300
STOP_TIMEOUT_SECONDS = 60


def free_port():
    with socket.socket() as probe:
        probe.bind(("127.0.0.1", 0))
        return probe.getsockname()[1]


def alive(pid):
    return Path(f"/proc/{pid}").exists()


def running():
    if not STATE.exists():
        return None
    state = json.loads(STATE.read_text())
    return state if alive(state["pid"]) else None


def server_named(name):
    state = running()
    if state is None or state["name"] != name:
        sys.exit(f"no running server named {name}")
    return state


def set_properties(values):
    path = RUN / "server.properties"
    lines = path.read_text().splitlines()
    for key, value in values.items():
        lines = [line for line in lines if not line.startswith(key + "=")] + [f"{key}={value}"]
    path.write_text("\n".join(lines) + "\n")


def post(state, message):
    request = urllib.request.Request(
        f"http://127.0.0.1:{state['mcp_port']}/mcp", data=json.dumps(message).encode(), method="POST",
        headers={"Content-Type": "application/json", "Accept": "application/json, text/event-stream",
                 "Authorization": "Bearer " + TOKEN.read_text().strip(), "MCP-Protocol-Version": PROTOCOL_VERSION})
    try:
        with urllib.request.urlopen(request, timeout=900) as response:
            return json.loads(response.read())
    except urllib.error.HTTPError as error:
        raise ConnectionRefusedError(f"HTTP {error.code}: {error.read().decode(errors='replace')}") from None


def answers(state):
    try:
        return "result" in post(state, {"jsonrpc": "2.0", "id": 0, "method": "ping"})
    except (OSError, urllib.error.URLError, ValueError):
        return False


def start(world, name):
    if running():
        sys.exit(f"a server is already running ({running()['name']}); this launcher runs one at a time")
    source = Path(world).resolve()
    if not (source / "level.dat").exists():
        sys.exit(f"{source} is not a world folder (no level.dat)")
    name = name or source.name
    if not re.fullmatch(r"[A-Za-z0-9_-]+", name):
        sys.exit("a name is letters, digits, - and _")
    target = RUN / name
    shutil.rmtree(target, ignore_errors=True)
    shutil.copytree(source, target, ignore=shutil.ignore_patterns("session.lock"))
    subprocess.run([str(REPO / "gradlew"), "--offline", "-q", *GRADLE_TASKS], cwd=REPO, check=True)
    state = {"name": name, "world": str(target), "server_port": free_port(), "rcon_port": free_port(), "mcp_port": free_port()}
    set_properties({"level-name": name, "server-port": state["server_port"], "rcon.port": state["rcon_port"], "server-ip": "127.0.0.1"})
    log = RUN / "logs" / f"launcher-{name}.log"
    log.parent.mkdir(exist_ok=True)
    environment = dict(os.environ, JDK_JAVA_OPTIONS=f"-Dheadlessmc.mcp.port={state['mcp_port']}")
    with open(log, "w") as output:
        process = subprocess.Popen(["bash", str(LAUNCH_SCRIPT)], stdout=output, stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL,
                                   env=environment, start_new_session=True)
    state.update(pid=process.pid, log=str(log))
    STATE.write_text(json.dumps(state, indent=1))
    deadline = time.time() + START_TIMEOUT_SECONDS
    while not (TOKEN.exists() and answers(state)):
        if process.poll() is not None or time.time() > deadline:
            if process.poll() is None:
                os.killpg(process.pid, signal.SIGTERM)
            STATE.unlink()
            sys.exit(f"the server did not come up; its log is {log}")
        time.sleep(1)
    print(f"http://127.0.0.1:{state['mcp_port']}/mcp")
    print(f"token file: {TOKEN}")


def stop(name):
    state = server_named(name)
    os.killpg(state["pid"], signal.SIGTERM)
    deadline = time.time() + STOP_TIMEOUT_SECONDS
    while alive(state["pid"]):
        if time.time() > deadline:
            sys.exit(f"{name} is still running after {STOP_TIMEOUT_SECONDS} s (pid {state['pid']})")
        time.sleep(0.5)
    STATE.unlink()
    print(f"stopped {name}")


def list_servers():
    state = running()
    if state:
        print(f"{state['name']}\thttp://127.0.0.1:{state['mcp_port']}/mcp\tserver port {state['server_port']}\tpid {state['pid']}\t{state['world']}")


def call(name, tool, arguments):
    try:
        parsed = json.loads(arguments) if arguments else {}
    except ValueError as error:
        sys.exit(f"arguments are not JSON: {error}")
    try:
        answer = post(server_named(name), {"jsonrpc": "2.0", "id": 1, "method": "tools/call", "params": {"name": tool, "arguments": parsed}})
    except OSError as error:
        sys.exit(str(error))
    if "error" in answer:
        sys.exit(answer["error"]["message"])
    result = answer["result"]
    if result.get("isError"):
        sys.exit(" ".join(item.get("text", "") for item in result["content"]))
    items = [readable(item) for item in result["content"]]
    print(json.dumps(items[0] if len(items) == 1 else items, indent=1))


def readable(item):
    if item["type"] == "image":
        PICTURES.mkdir(parents=True, exist_ok=True)
        path = PICTURES / (time.strftime("%Y%m%d-%H%M%S-") + f"{time.time_ns() % 10**9:09d}.png")
        path.write_bytes(base64.b64decode(item["data"]))
        return {"image": str(path)}
    try:
        return json.loads(item["text"])
    except ValueError:
        return item["text"]


def describe(properties, required, indent):
    for key, schema in properties.items():
        kind = schema.get("type", "")
        allowed = f" one of {', '.join(schema['enum'])}" if "enum" in schema else ""
        need = ", required" if key in required else ""
        print(f"{indent}{key} ({kind}{need}){allowed}: {schema.get('description', '')}")
        items = schema.get("items", {})
        if "properties" in schema:
            describe(schema["properties"], schema.get("required", []), indent + "    ")
        elif "properties" in items:
            describe(items["properties"], items.get("required", []), indent + "    ")
        elif "enum" in items:
            print(f"{indent}    each one of {', '.join(items['enum'])}")


def tools(name):
    for tool in post(server_named(name), {"jsonrpc": "2.0", "id": 1, "method": "tools/list"})["result"]["tools"]:
        print(tool["name"])
        print("  " + tool["description"])
        schema = tool["inputSchema"]
        describe(schema.get("properties", {}), schema.get("required", []), "    ")
        print()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(required=True)
    starting = commands.add_parser("start", help="copy a world into run-bot and start a server on it")
    starting.add_argument("world")
    starting.add_argument("--name")
    starting.set_defaults(run=lambda args: start(args.world, args.name))
    stopping = commands.add_parser("stop")
    stopping.add_argument("name")
    stopping.set_defaults(run=lambda args: stop(args.name))
    commands.add_parser("list").set_defaults(run=lambda args: list_servers())
    calling = commands.add_parser("call", help="call a tool; prints its result as JSON, images as PNG paths")
    calling.add_argument("name")
    calling.add_argument("tool")
    calling.add_argument("arguments", nargs="?", help="JSON object")
    calling.set_defaults(run=lambda args: call(args.name, args.tool, args.arguments))
    listing = commands.add_parser("tools", help="print each tool's name, description and arguments")
    listing.add_argument("name")
    listing.set_defaults(run=lambda args: tools(args.name))
    args = parser.parse_args()
    args.run(args)


main()
