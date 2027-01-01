import queue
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
        wait_for(lines, READY, start_timeout)
        server.stdin.write("network\nstop\n")
        server.stdin.flush()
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
    command = sys.argv[1:]
    if not command:
        version = (TARGET / "steorra-version.txt").read_text().strip()
        command = ["java", "-jar", str(TARGET / f"steorra-{version}.jar")]
    run(command, work)
    print("Smoke test passed")


if __name__ == "__main__":
    main()
