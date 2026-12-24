import json
import os
import socket
import socketserver
import stat
import struct
from pathlib import Path


SOCKET_DIR = Path("/run/droidsudo")
SOCKET_PATH = SOCKET_DIR / "daemon.sock"

ALLOWED_UID = 0

MAX_REQUEST_SIZE = 4096
CLIENT_TIMEOUT = 5


def prepare_socket_directory():
    try:
        info = SOCKET_DIR.lstat()
    except FileNotFoundError:
        SOCKET_DIR.mkdir(mode=0o755)
        info = SOCKET_DIR.lstat()

    if not stat.S_ISDIR(info.st_mode):
        raise RuntimeError("Socket path is not a real directory.")

    if info.st_uid != 0:
        raise RuntimeError("Socket directory must be owned by root.")

    if info.st_mode & 0o022:
        raise RuntimeError(
            "Socket directory must not be group/world writable."
        )

    os.chmod(SOCKET_DIR, 0o755)


def get_peer_executable(pid):
    try:
        return os.readlink(f"/proc/{pid}/exe")
    except OSError:
        return "unknown"


class DroidSudoHandler(socketserver.StreamRequestHandler):

    def send_response(self, response):
        data = (
            json.dumps(response, separators=(",", ":")) + "\n"
        ).encode("utf-8")

        self.wfile.write(data)
        self.wfile.flush()

    def handle(self):
        self.request.settimeout(CLIENT_TIMEOUT)

        try:
            credentials = self.request.getsockopt(
                socket.SOL_SOCKET,
                socket.SO_PEERCRED,
                struct.calcsize("3i")
            )

            pid, uid, gid = struct.unpack("3i", credentials)
            executable = get_peer_executable(pid)

            # The PAM IPC socket is root-only.
            if uid != ALLOWED_UID:
                self.send_response({
                    "ok": False,
                    "error": "Unauthorized peer credentials."
                })
                return

            raw = self.rfile.readline(MAX_REQUEST_SIZE + 1)

            if not raw or len(raw) > MAX_REQUEST_SIZE:
                self.send_response({
                    "ok": False,
                    "error": "Invalid request size."
                })
                return

            request = json.loads(raw.decode("utf-8"))

            if not isinstance(request, dict):
                self.send_response({
                    "ok": False,
                    "error": "Request must be a JSON object."
                })
                return

            action = request.get("action")

            if action == "ping":
                response = {
                    "ok": True,
                    "service": "DroidSudo Local Daemon",
                    "mode": "socket_test_only",
                    "peer_uid": uid,
                    "peer_gid": gid,
                    "peer_pid": pid,
                    "peer_executable": executable,
                    "sudo_integration": False
                }

            elif action == "auth_request":
                response = {
                    "ok": False,
                    "error": "Sudo authentication is not implemented yet."
                }

            else:
                response = {
                    "ok": False,
                    "error": "Unsupported action."
                }

            self.send_response(response)

            print(
                f"[LOCAL] UID={uid} GID={gid} "
                f"PID={pid} EXE={executable} ACTION={action}",
                flush=True
            )

        except (
            OSError,
            TimeoutError,
            ValueError,
            UnicodeDecodeError,
            json.JSONDecodeError
        ) as error:
            print(
                f"[LOCAL] Request rejected: {error}",
                flush=True
            )


class DroidSudoUnixServer(
    socketserver.ThreadingMixIn,
    socketserver.UnixStreamServer
):
    daemon_threads = True
    allow_reuse_address = False


def main():
    if os.geteuid() != 0:
        raise SystemExit(
            "This daemon must be started with sudo."
        )

    prepare_socket_directory()

    # Never silently replace an existing socket.
    if SOCKET_PATH.exists() or SOCKET_PATH.is_symlink():
        raise RuntimeError(
            f"Socket already exists: {SOCKET_PATH}. "
            "Inspect it before removing anything."
        )

    # Create the socket with restrictive permissions from the start.
    previous_umask = os.umask(0o177)

    try:
        server = DroidSudoUnixServer(
            str(SOCKET_PATH),
            DroidSudoHandler
        )
    finally:
        os.umask(previous_umask)

    socket_info = None

    try:
        os.chown(SOCKET_PATH, 0, 0)
        os.chmod(SOCKET_PATH, 0o600)

        socket_info = SOCKET_PATH.lstat()

        if (
            not stat.S_ISSOCK(socket_info.st_mode)
            or socket_info.st_uid != 0
            or socket_info.st_gid != 0
            or stat.S_IMODE(socket_info.st_mode) != 0o600
        ):
            raise RuntimeError("Socket permissions verification failed.")

        print("=" * 50)
        print("DROID SUDO LOCAL DAEMON")
        print("=" * 50)
        print(f"Socket: {SOCKET_PATH}")
        print("Owner: root:root")
        print("Permission: 0600")
        print(f"Allowed peer UID: {ALLOWED_UID}")
        print("Mode: SOCKET TEST ONLY")
        print("Sudo integration: DISABLED")
        print("Authentication approval: DISABLED")
        print("Waiting for local connections...")
        print("=" * 50, flush=True)

        server.serve_forever()

    except KeyboardInterrupt:
        print("\nStopping local daemon...")

    finally:
        server.server_close()

        try:
            current_info = SOCKET_PATH.lstat()

            if (
                socket_info is not None
                and stat.S_ISSOCK(current_info.st_mode)
                and current_info.st_ino == socket_info.st_ino
                and current_info.st_dev == socket_info.st_dev
            ):
                SOCKET_PATH.unlink()

        except FileNotFoundError:
            pass

        print("Local daemon stopped.", flush=True)


if __name__ == "__main__":
    main()
