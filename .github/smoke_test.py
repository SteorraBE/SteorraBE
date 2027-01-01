import queue
import os
import socket
import shutil
import subprocess
import sys
import threading
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
TARGET = ROOT / "steorra/target"
READY = "Steorra Server started!"
STOPPED = "Steorra Server stopped."


def wait_for(lines, marker, timeout):
    deadline = time.monotonic() + timeout
    while True:
        try:
            line = lines.get(timeout=max(0, deadline - time.monotonic()))
        except queue.Empty:
            raise RuntimeError(f"Timed out waiting for {marker!r}") from None
        if line is None:
            raise RuntimeError(f"Server exited before printing {marker!r}")
        print(line, end="", flush=True)
        if marker in line:
            return


def run(command, work, start_timeout=90, stop_timeout=60):
    server = subprocess.Popen(command, cwd=work, stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                              stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace")
    lines = queue.Queue()

    def read():
        for line in server.stdout:
            lines.put(line)
        lines.put(None)

    threading.Thread(target=read, daemon=True).start()
    try:
        if os.getenv("STEORRA_TEST_NETHERNET") == "1":
            wait_for(lines, "active  /  TCP", start_timeout)
        wait_for(lines, READY, start_timeout)
        server.stdin.write("greet\nnetwork\nstop\n")
        server.stdin.flush()
        wait_for(lines, "Hello from Steorra 2", stop_timeout)
        wait_for(lines, " | Slots ", stop_timeout)
        wait_for(lines, STOPPED, stop_timeout)
        code = server.wait(timeout=stop_timeout)
        if code:
            raise RuntimeError(f"Server exited with code {code}")
    finally:
        if server.poll() is None:
            server.kill()
            server.wait()


def main():
    work = TARGET / "smoke"
    shutil.rmtree(work, ignore_errors=True)
    work.mkdir(parents=True)
    plugins = work / "plugins"
    plugins.mkdir()
    shutil.copy(ROOT / "extension-starter/target/extension-starter-1.0.0.jar", plugins)
    config = (ROOT / "steorra/src/main/resources/steorra.yml").read_text()
    with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as udp:
        udp.bind(("", 0))
        port = udp.getsockname()[1]
    config = config.replace("raknet-port: 19132", f"raknet-port: {port}")
    if os.getenv("STEORRA_TEST_NETHERNET") == "1":
        config = config.replace("enabled: false", "enabled: true", 1)
        config = config.replace("webrtc-port: 19133", f"webrtc-port: {port - 1}")
    overworld = os.getenv("STEORRA_TEST_OVERWORLD") == "1"
    if overworld:
        config = config.replace("generator: flat", "generator: overworld")
    (work / "steorra.yml").write_text(config)
    command = sys.argv[1:]
    if not command:
        version = (TARGET / "steorra-version.txt").read_text().strip()
        command = ["java", "-jar", str(TARGET / f"steorra-{version}.jar")]
    run(command, work)
    if "last-start" not in (plugins / "Welcome/metadata.properties").read_text():
        raise RuntimeError("Extension storage was not flushed")
    if overworld:
        profile, = work.rglob("terrain-profile.txt")
        saved = profile.read_text()
        if saved.splitlines()[:2] != ["steorra-terrain-14", "overworld"]:
            raise RuntimeError(f"Unexpected terrain profile {saved!r}")
        run(command, work)
        if profile.read_text() != saved:
            raise RuntimeError("Overworld profile changed after restart")
    print("Smoke test passed")


if __name__ == "__main__":
    main()
