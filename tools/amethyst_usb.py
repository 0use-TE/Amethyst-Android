#!/usr/bin/env python3
"""Amethyst USB CLI and local MCP server. Requires Python 3 and Android platform-tools."""
import argparse
import contextlib
import hashlib
import json
import os
from pathlib import Path
import re
import socket
import struct
import subprocess
import sys

DEFAULT_PACKAGE = "io.github.ousete.amethyst"
default_adb = Path(os.environ.get("LOCALAPPDATA", "")) / "Android/Sdk/platform-tools/adb.exe"
ADB = os.environ.get("ADB", str(default_adb) if default_adb.is_file() else "adb")
PACKAGE = os.environ.get("AMETHYST_PACKAGE", DEFAULT_PACKAGE)
SERIAL = os.environ.get("ANDROID_SERIAL")
TOKEN_PATH = Path(os.environ.get("AMETHYST_TOKEN_FILE", str(Path.home() / ".amethyst-usb-token")))

def adb(*args):
    device = ["-s", SERIAL] if SERIAL else ["-d"]
    result = subprocess.run([ADB, *device, *map(str, args)], capture_output=True, timeout=25)
    if result.returncode:
        raise RuntimeError(result.stderr.decode(errors="replace").strip() or "ADB command failed")
    return result.stdout

def token():
    value = os.environ.get("AMETHYST_TOKEN")
    if not value and TOKEN_PATH.is_file():
        value = TOKEN_PATH.read_text(encoding="utf-8-sig").strip()
    if not value:
        raise ValueError("Enable USB automation and set AMETHYST_TOKEN or use the pair command")
    return value

def receive(sock, count):
    result = bytearray()
    while len(result) < count:
        chunk = sock.recv(min(count - len(result), 65536))
        if not chunk:
            raise EOFError("Amethyst closed the connection")
        result.extend(chunk)
    return bytes(result)

def request(action, profile="", jar=None, **fields):
    header = dict(token=token(), action=action, profile=profile, **fields)
    with contextlib.ExitStack() as resources:
        if jar:
            local = Path(jar)
            stream = resources.enter_context(local.open("rb"))
            length = os.fstat(stream.fileno()).st_size
            if not 0 < length <= 536870912:
                raise ValueError("JAR must be between 1 byte and 512 MB")
            sha = hashlib.sha512()
            for chunk in iter(lambda: stream.read(65536), b""):
                sha.update(chunk)
            stream.seek(0)
            header.update(name=local.name, bytes=length, sha512=sha.hexdigest())
        data = json.dumps(header).encode()
        port = adb("forward", "tcp:0", "localabstract:" + PACKAGE + ".usb").decode().strip()
        try:
            with socket.create_connection(("127.0.0.1", int(port)), timeout=5) as sock:
                sock.settimeout(120)
                sock.sendall(struct.pack(">I", len(data)) + data)
                if jar:
                    for chunk in iter(lambda: stream.read(65536), b""):
                        sock.sendall(chunk)
                size, = struct.unpack(">I", receive(sock, 4))
                if size > 8 * 1024 * 1024:
                    raise ValueError("Response too large")
                response = json.loads(receive(sock, size))
                if "error" in response:
                    raise RuntimeError(response["error"])
                return response["result"]
        finally:
            adb("forward", "--remove", "tcp:" + port)

def status():
    output = adb("shell", "dumpsys", "activity", "activities").decode(errors="replace")
    lines = [line.strip() for line in output.splitlines()
             if "topResumedActivity" in line and PACKAGE + "/" in line]
    game = any("net.kdt.pojavlaunch.MainActivity" in line for line in lines)
    return {"state": "game_foreground" if game else ("launcher_foreground" if lines else "background"), "activities": lines}

def screenshot(output):
    path = Path(output).resolve()
    data = adb("exec-out", "screencap", "-p")
    if not data.startswith(b"\x89PNG\r\n\x1a\n"):
        raise RuntimeError("Device did not return a PNG screenshot")
    with path.open("xb") as file:
        file.write(data)
    return {"path": str(path)}

def logs():
    if not re.fullmatch(r"[A-Za-z0-9_.]+", PACKAGE):
        raise ValueError("Invalid Android package")
    root = "/sdcard/Android/data/" + PACKAGE + "/files"
    data = adb("shell", "tail", "-n", "120", root + "/latestlog.txt")
    text = data.decode(errors="replace")
    text = re.sub(r'(?i)(--accessToken[=\s]+|Bearer\s+)\S+', r'\1[redacted]', text)
    return {"tail": text}

ACTIONS = {
    "profiles": ("List installed game profiles", {}, lambda: request("profiles")),
    "mods": ("List mods in the selected profile ID", {"profile": "Profile ID"}, lambda profile: request("mods", profile)),
    "create": ("Create an isolated profile using an installed version", {"name": "Profile name", "version": "Installed version ID"},
               lambda name, version: request("create", name=name, version=version)),
    "import": ("Import one local mod JAR", {"profile": "Profile ID", "jar": "Local JAR file"},
               lambda profile, jar: request("import", profile, jar)),
    "launch": ("Start a profile with the current launcher account", {"profile": "Profile ID"}, lambda profile: request("launch", profile)),
    "status": ("Read the current foreground game state via ADB", {}, status),
    "logs": ("Read the latest launcher log via ADB", {}, logs),
    "screenshot": ("Save the device screen to a new local PNG file", {"output": "New output PNG path"}, screenshot),
}

def mcp():
    for line in sys.stdin:
        call = None
        try:
            call = json.loads(line)
            method = call["method"]
            params = call.get("params") or {}
            if "id" not in call:
                continue
            if method == "initialize":
                result = {"protocolVersion": "2024-11-05", "capabilities": {"tools": {}},
                          "serverInfo": {"name": "amethyst-usb", "version": "1.0"}}
            elif method == "ping":
                result = {}
            elif method == "tools/list":
                result = {"tools": [{"name": name, "description": description, "inputSchema": {
                    "type": "object", "properties": {k: {"type": "string", "description": v} for k,v in args.items()},
                    "required": list(args), "additionalProperties": False}}
                    for name, (description, args, _) in ACTIONS.items()]}
            elif method == "tools/call":
                _, _, action = ACTIONS[params["name"]]
                try:
                    value = action(**params.get("arguments", {}))
                    result = {"content": [{"type": "text", "text": json.dumps(value, ensure_ascii=False)}]}
                except Exception as exc:
                    result = {"isError": True, "content": [{"type": "text", "text": str(exc)}]}
            else:
                print(json.dumps({"jsonrpc":"2.0", "id":call["id"], "error":{"code":-32601,"message":"Unknown method"}}), flush=True)
                continue
            print(json.dumps({"jsonrpc": "2.0", "id": call["id"], "result": result}), flush=True)
        except Exception as exc:
            print(json.dumps({"jsonrpc": "2.0", "id": call.get("id") if isinstance(call, dict) else None,
                              "error": {"code": -32602, "message": str(exc)}}), flush=True)

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    commands = parser.add_subparsers(dest="action", required=True)
    for name, (description, params, _) in ACTIONS.items():
        command = commands.add_parser(name, help=description)
        for param, help_text in params.items():
            command.add_argument(param, help=help_text)
    commands.add_parser("pair", help="Verify and save the token supplied through AMETHYST_TOKEN or hidden prompt")
    commands.add_parser("mcp", help="Run an MCP server over stdio")
    args = vars(parser.parse_args())
    action = args.pop("action")
    if action == "mcp":
        mcp()
    elif action == "pair":
        import getpass
        value = os.environ.get("AMETHYST_TOKEN") or getpass.getpass("Amethyst USB token: ").strip()
        os.environ["AMETHYST_TOKEN"] = value
        request("profiles")
        TOKEN_PATH.write_text(value, encoding="utf-8")
        if os.name != "nt":
            TOKEN_PATH.chmod(0o600)
        print(json.dumps({"paired": True}))
    else:
        print(json.dumps(ACTIONS[action][2](**args), ensure_ascii=True))

if __name__ == "__main__":
    try:
        main()
    except Exception as error:
        sys.exit(str(error))
