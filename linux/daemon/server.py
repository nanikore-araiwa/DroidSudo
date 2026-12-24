
import base64
import hashlib
import json
import os
import secrets
import socketserver
import ssl
import threading
import time

from datetime import datetime, timezone
from pathlib import Path

from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec


HOST = "0.0.0.0"
PORT = 47832

BASE_DIR = Path(__file__).resolve().parents[2]
CERT_FILE = BASE_DIR / "linux/config/server.crt"
KEY_FILE = BASE_DIR / "linux/config/server.key"
PUBLIC_KEY_FILE = BASE_DIR / "linux/config/phone_public_key.b64"

MAX_REQUEST_SIZE = 8192
CHALLENGE_TTL = 60
MAX_PENDING_CHALLENGES = 256

pairing_lock = threading.Lock()
challenge_lock = threading.Lock()
pending_challenges = {}


def get_fingerprint(public_key_der):
    digest = hashlib.sha256(public_key_der).hexdigest().upper()
    return ":".join(
        digest[i:i + 2] for i in range(0, len(digest), 2)
    )


def load_paired_public_key():
    if not PUBLIC_KEY_FILE.is_file():
        raise ValueError("No phone is paired.")

    encoded = PUBLIC_KEY_FILE.read_text(
        encoding="ascii"
    ).strip()

    public_key_der = base64.b64decode(
        encoded,
        validate=True
    )

    public_key = serialization.load_der_public_key(
        public_key_der
    )

    if not isinstance(public_key, ec.EllipticCurvePublicKey):
        raise ValueError("Paired key is not an EC public key.")

    if not isinstance(public_key.curve, ec.SECP256R1):
        raise ValueError("Paired key is not P-256.")

    return public_key, public_key_der


def process_pair_request(request):
    if PUBLIC_KEY_FILE.exists():
        return {
            "ok": False,
            "error": "A phone is already paired. Re-pairing requires manual removal."
        }

    encoded_key = request.get("public_key")

    if not isinstance(encoded_key, str) or len(encoded_key) > 2048:
        return {
            "ok": False,
            "error": "Invalid public key."
        }

    try:
        public_key_der = base64.b64decode(
            encoded_key,
            validate=True
        )

        public_key = serialization.load_der_public_key(
            public_key_der
        )

        if not isinstance(public_key, ec.EllipticCurvePublicKey):
            raise ValueError("Not an EC public key.")

        if not isinstance(public_key.curve, ec.SECP256R1):
            raise ValueError("Only P-256 keys are accepted.")

    except Exception:
        return {
            "ok": False,
            "error": "Public key is invalid or unsupported."
        }

    fingerprint = get_fingerprint(public_key_der)
    confirmation = fingerprint.replace(":", "")[:12]

    print("\n" + "=" * 55)
    print("DROID SUDO - PAIRING REQUEST")
    print("=" * 55)
    print("Public key fingerprint:")
    print(fingerprint)
    print()
    print("Compare this fingerprint with the one displayed")
    print("on your Android phone.")
    print()
    print(f"To approve, type exactly: PAIR {confirmation}")
    print("=" * 55)

    try:
        answer = input("Approval: ").strip()
    except (EOFError, OSError):
        return {
            "ok": False,
            "error": "PC console approval unavailable."
        }

    if answer != f"PAIR {confirmation}":
        print("Pairing rejected.")
        return {
            "ok": False,
            "error": "Pairing rejected by PC user."
        }

    temporary_file = PUBLIC_KEY_FILE.with_suffix(".tmp")

    try:
        temporary_file.write_text(
            base64.b64encode(public_key_der).decode("ascii") + "\n",
            encoding="ascii"
        )
        os.chmod(temporary_file, 0o600)
        os.replace(temporary_file, PUBLIC_KEY_FILE)
    finally:
        if temporary_file.exists():
            temporary_file.unlink()

    print("Pairing approved. Public key saved.")

    return {
        "ok": True,
        "paired": True,
        "fingerprint": fingerprint
    }


def remove_expired_challenges(current_time):
    expired_ids = [
        challenge_id
        for challenge_id, challenge in pending_challenges.items()
        if current_time >= challenge["expires_at"]
    ]

    for challenge_id in expired_ids:
        pending_challenges.pop(challenge_id, None)


def create_test_challenge():
    public_key, public_key_der = load_paired_public_key()

    now = int(time.time())
    expires_at = now + CHALLENGE_TTL

    challenge_id = secrets.token_urlsafe(24)
    request_id = secrets.token_urlsafe(24)
    nonce = secrets.token_bytes(32)

    payload = {
        "protocol": "DroidSudo-Challenge-v1",
        "challenge_id": challenge_id,
        "request_id": request_id,
        "nonce": base64.b64encode(nonce).decode("ascii"),
        "issued_at": now,
        "expires_at": expires_at,
        "request_type": "protocol_test",
        "summary": "Pengujian tanda tangan digital DroidSudo"
    }

    payload_bytes = json.dumps(
        payload,
        sort_keys=True,
        separators=(",", ":"),
        ensure_ascii=True
    ).encode("utf-8")

    fingerprint = get_fingerprint(public_key_der)

    with challenge_lock:
        current_time = time.time()
        remove_expired_challenges(current_time)

        if len(pending_challenges) >= MAX_PENDING_CHALLENGES:
            raise ValueError("Too many pending challenges.")

        pending_challenges[challenge_id] = {
            "payload": payload_bytes,
            "expires_at": expires_at,
            "request_id": request_id,
            "public_key": public_key,
            "public_key_der": public_key_der,
            "fingerprint": fingerprint
        }

    print(
        f"[CHALLENGE] Created {challenge_id[:12]} "
        f"expires in {CHALLENGE_TTL}s"
    )

    return {
        "ok": True,
        "challenge_id": challenge_id,
        "request_id": request_id,
        "expires_at": expires_at,
        "request_type": payload["request_type"],
        "summary": payload["summary"],
        "payload": base64.b64encode(
            payload_bytes
        ).decode("ascii")
    }


def verify_test_signature(request):
    challenge_id = request.get("challenge_id")
    encoded_signature = request.get("signature")

    if (
        not isinstance(challenge_id, str)
        or not challenge_id
        or len(challenge_id) > 128
    ):
        return {
            "ok": False,
            "error": "Invalid challenge ID."
        }

    if (
        not isinstance(encoded_signature, str)
        or len(encoded_signature) > 1024
    ):
        return {
            "ok": False,
            "error": "Invalid signature."
        }

    # Seluruh proses verifikasi dilindungi lock:
    # challenge tidak dapat diverifikasi secara bersamaan.
    with challenge_lock:
        challenge = pending_challenges.get(challenge_id)

        if challenge is None:
            return {
                "ok": False,
                "error": "Challenge not found, expired, or already used."
            }

        if time.time() >= challenge["expires_at"]:
            pending_challenges.pop(challenge_id, None)
            return {
                "ok": False,
                "error": "Challenge expired."
            }

        try:
            signature = base64.b64decode(
                encoded_signature,
                validate=True
            )

            # Pastikan public key yang terpasang masih sama.
            current_public_key, current_public_key_der = (
                load_paired_public_key()
            )

            if not secrets.compare_digest(
                current_public_key_der,
                challenge["public_key_der"]
            ):
                pending_challenges.pop(challenge_id, None)
                print("[VERIFY] Paired public key changed.")
                return {
                    "ok": False,
                    "error": "Paired public key changed. Create a new challenge."
                }

            challenge["public_key"].verify(
                signature,
                challenge["payload"],
                ec.ECDSA(hashes.SHA256())
            )

        except InvalidSignature:
            challenge["failed_attempts"] = (
                challenge.get("failed_attempts", 0) + 1
            )

            remaining = max(
                0,
                3 - challenge["failed_attempts"]
            )

            print(
                f"[VERIFY] Invalid signature. "
                f"Attempts remaining: {remaining}"
            )

            if remaining == 0:
                pending_challenges.pop(challenge_id, None)

            return {
                "ok": False,
                "error": "Signature verification failed.",
                "attempts_remaining": remaining
            }

        except Exception as error:
            print(f"[VERIFY] Rejected: {error}")
            return {
                "ok": False,
                "error": "Signature verification could not be completed."
            }

        # Challenge hanya dikonsumsi setelah verifikasi berhasil.
        pending_challenges.pop(challenge_id, None)

    fingerprint = challenge["fingerprint"]

    print("\n" + "=" * 55)
    print("DROID SUDO - SIGNATURE VERIFIED")
    print("=" * 55)
    print("Challenge:", challenge_id)
    print("Request ID:", challenge["request_id"])
    print("Public key fingerprint:", fingerprint)
    print("Result: VALID")
    print("Mode: PROTOCOL TEST ONLY")
    print("=" * 55)

    return {
        "ok": True,
        "verified": True,
        "challenge_id": challenge_id,
        "request_id": challenge["request_id"],
        "fingerprint": fingerprint,
        "mode": "protocol_test",
        "message": "Signature successfully verified by PC."
    }


class DroidSudoHandler(socketserver.StreamRequestHandler):

    def handle(self):
        self.request.settimeout(10)

        try:
            raw = self.rfile.readline(MAX_REQUEST_SIZE + 1)

            if not raw or len(raw) > MAX_REQUEST_SIZE:
                return

            request = json.loads(raw.decode("utf-8"))

            if not isinstance(request, dict):
                raise ValueError("JSON request must be an object.")

            action = request.get("action")

            if action == "status":
                response = {
                    "ok": True,
                    "service": "DroidSudo",
                    "protocol": 1,
                    "paired": PUBLIC_KEY_FILE.exists(),
                    "server_time": datetime.now(
                        timezone.utc
                    ).isoformat()
                }

            elif action == "pair":
                with pairing_lock:
                    response = process_pair_request(request)

            elif action == "challenge_test":
                response = create_test_challenge()

            elif action == "verify_test":
                response = verify_test_signature(request)

            else:
                response = {
                    "ok": False,
                    "error": "Unsupported action."
                }

            self.wfile.write(
                (json.dumps(response) + "\n").encode("utf-8")
            )
            self.wfile.flush()

            print(
                f"[{self.client_address[0]}] "
                f"Action: {action}"
            )

        except (
            TimeoutError,
            OSError,
            ValueError,
            UnicodeDecodeError,
            json.JSONDecodeError
        ) as error:
            print(
                f"[{self.client_address[0]}] "
                f"Request rejected: {error}"
            )


class DroidSudoServer(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


def main():
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2

    context.load_cert_chain(
        str(CERT_FILE),
        str(KEY_FILE)
    )

    with DroidSudoServer(
        (HOST, PORT),
        DroidSudoHandler
    ) as server:

        server.socket = context.wrap_socket(
            server.socket,
            server_side=True
        )

        print("DroidSudo TLS server started")
        print(f"Listening on {HOST}:{PORT}")
        print("Paired phone:", PUBLIC_KEY_FILE.exists())
        print("Challenge-response test enabled.")
        print("This server does NOT execute sudo commands.")
        print("Waiting for connections...")

        try:
            server.serve_forever()
        except KeyboardInterrupt:
            print("\nDroidSudo server stopped")


if __name__ == "__main__":
    main()

