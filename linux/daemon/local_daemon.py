
import grp
import json
import os
import socket
import socketserver
import stat
import struct
import threading
from pathlib import Path


SOCKET_DIR = Path("/run/droidsudo")
SOCKET_PATH = SOCKET_DIR / "daemon.sock"

SOCKET_GROUP = "users"
ALLOWED_UID = 1000

MAX_REQUEST_SIZE = 4096
CLIENT_TIMEOUT = 5

shutdown_event = threading.Event()


def prepare_socket_directory():
    if not SOCKET_DIR.exists():
        SOCKET_DIR.mkdir(mode=0o755)

    info = SOCKET_DIR.lstat()

    if not stat.S_ISDIR(info.st_mode):
        raise RuntimeError("Socket path is not a directory.")

    if info.st_uid != 0:
        raise RuntimeError("Socket directory must be owned by root.")

    os.chmod(SOCKET_DIR, 0o755)


class DroidSudoHandler(socketserver.StreamRequestHandler):

    def handle(self):
        self.request.settimeout(CLIENT_TIMEOUT)

        try:
            # Linux SO_PEERCRED:
            # PID, UID, GID dari proses yang membuka socket.
            credentials = self.request.getsockopt(
                socket.SOL_SOCKET,
                socket.SO_PEERCRED,
                struct.calcsize("3i")
            )

            pid, uid, gid = struct.unpack("3i", credentials)

            if uid != ALLOWED_UID:
                self.send_response({
                    "ok": False,
                    "error": "Unauthorized local user."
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
                f"[LOCAL] UID={uid} PID={pid} Action={action}"
            )

        except (
            OSError,
            TimeoutError,
            ValueError,
            UnicodeDecodeError,
            json.JSONDecodeError
        ) as error:
            print(f"[LOCAL] Request rejected: {error}")

    def send_response(self, response):
        self.wfile.write(
            (json.dumps(response) + "\n").encode("utf-8")
        )
        self.wfile.flush()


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

    if SOCKET_PATH.exists() or SOCKET_PATH.is_symlink():
        raise RuntimeError(
            f"Socket already exists: {SOCKET_PATH}. "
            "Inspect it before removing anything."
        )

    group = grp.getgrnam(SOCKET_GROUP)

    server = DroidSudoUnixServer(
        str(SOCKET_PATH),
        DroidSudoHandler
    )

    try:
        os.chown(
            SOCKET_PATH,
            0,
            group.gr_gid
        )

        os.chmod(
            SOCKET_PATH,
            0o660
        )

        socket_info = SOCKET_PATH.lstat()

        print("=" * 50)
        print("DROID SUDO LOCAL DAEMON")
        print("=" * 50)
        print(f"Socket: {SOCKET_PATH}")
        print(f"Owner: root:{SOCKET_GROUP}")
        print("Permission: 0660")
        print(f"Allowed UID: {ALLOWED_UID}")
        print("Mode: SOCKET TEST ONLY")
        print("Sudo integration: DISABLED")
        print("Waiting for local connections...")
        print("=" * 50)

        server.serve_forever()

    except KeyboardInterrupt:
        print("\nStopping local daemon...")

    finally:
        server.server_close()

        try:
            current_info = SOCKET_PATH.lstat()

            if (
                stat.S_ISSOCK(current_info.st_mode)
                and current_info.st_ino == socket_info.st_ino
            ):
                SOCKET_PATH.unlink()

        except (FileNotFoundError, UnboundLocalError):
            pass

        print("Local daemon stopped.")


if __name__ == "__main__":
    main()

