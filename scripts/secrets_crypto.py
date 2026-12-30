#!/usr/bin/env python3
"""Encrypt/decrypt WeChat AppID and AppSecret for this repository.

No third-party packages required: PBKDF2-HMAC-SHA256 + HMAC-SHA256 CTR stream
with encrypt-then-MAC authentication. The passphrase is NEVER stored in Git.

Usage:
    python scripts/secrets_crypto.py encrypt
    python scripts/secrets_crypto.py decrypt
    python scripts/secrets_crypto.py decrypt --write
    python scripts/secrets_crypto.py verify

Pass the passphrase via XA_SECRETS_PASSWORD or interactively when prompted.
"""

import argparse
import base64
import hashlib
import hmac
import json
import os
import secrets
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LOCAL = ROOT / "config" / "local.properties"
ENC = ROOT / "config" / "secrets.enc.json"
SENSITIVE_KEYS = ("xiaofu.wechat-app-id", "xiaofu.wechat-app-secret")
ITERATIONS = 200_000
VERSION = 1


def _derive(password: str, salt: bytes) -> tuple[bytes, bytes]:
    master = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, ITERATIONS)
    return (
        hmac.new(master, b"enc", hashlib.sha256).digest(),
        hmac.new(master, b"mac", hashlib.sha256).digest(),
    )


def _xor_stream(key: bytes, nonce: bytes, data: bytes) -> bytes:
    out = bytearray()
    blocks = (len(data) + 31) // 32
    for counter in range(blocks):
        out.extend(hmac.new(key, nonce + counter.to_bytes(8, "big"), hashlib.sha256).digest())
    return bytes(a ^ b for a, b in zip(data, out[: len(data)]))


def _read_properties(path: Path) -> dict[str, str]:
    values = {}
    for raw in path.read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or "=" not in line:
            continue
        k, v = line.split("=", 1)
        values[k.strip()] = v.strip()
    return values


def _get_password() -> str:
    pw = os.environ.get("XA_SECRETS_PASSWORD")
    if not pw:
        import getpass

        pw = getpass.getpass("Secrets passphrase: ")
    if not pw:
        raise SystemExit("Passphrase must not be empty.")
    return pw


def encrypt(password: str, source: Path = LOCAL, target: Path = ENC) -> None:
    values = _read_properties(source)
    payload = {k: values[k] for k in SENSITIVE_KEYS if k in values}
    if not payload:
        raise SystemExit(f"No sensitive keys found in {source}")

    salt = secrets.token_bytes(16)
    nonce = secrets.token_bytes(16)
    enc_key, mac_key = _derive(password, salt)
    plaintext = json.dumps(payload, ensure_ascii=False, sort_keys=True).encode("utf-8")
    ciphertext = _xor_stream(enc_key, nonce, plaintext)
    mac = hmac.new(mac_key, nonce + ciphertext, hashlib.sha256).digest()

    bundle = {
        "version": VERSION,
        "kdf": "PBKDF2-HMAC-SHA256",
        "iterations": ITERATIONS,
        "cipher": "HMAC-SHA256-CTR+EtM",
        "keys": list(payload.keys()),
        "salt": base64.b64encode(salt).decode("ascii"),
        "nonce": base64.b64encode(nonce).decode("ascii"),
        "ciphertext": base64.b64encode(ciphertext).decode("ascii"),
        "mac": base64.b64encode(mac).decode("ascii"),
    }
    target.write_text(
        json.dumps(bundle, ensure_ascii=False, indent=2) + "\n", encoding="utf-8"
    )
    print(f"Encrypted {len(payload)} secret(s) -> {target}")


def decrypt(password: str, source: Path = ENC) -> dict[str, str]:
    bundle = json.loads(source.read_text(encoding="utf-8"))
    if bundle.get("version") != VERSION:
        raise SystemExit("Unsupported secrets file version.")
    salt = base64.b64decode(bundle["salt"])
    nonce = base64.b64decode(bundle["nonce"])
    ciphertext = base64.b64decode(bundle["ciphertext"])
    mac = base64.b64decode(bundle["mac"])
    iterations = int(bundle.get("iterations", ITERATIONS))

    master = hashlib.pbkdf2_hmac("sha256", password.encode("utf-8"), salt, iterations)
    enc_key = hmac.new(master, b"enc", hashlib.sha256).digest()
    mac_key = hmac.new(master, b"mac", hashlib.sha256).digest()
    expected = hmac.new(mac_key, nonce + ciphertext, hashlib.sha256).digest()
    if not hmac.compare_digest(expected, mac):
        raise SystemExit("Decryption failed: wrong passphrase or tampered file.")

    plaintext = _xor_stream(enc_key, nonce, ciphertext)
    return json.loads(plaintext.decode("utf-8"))


def write_local(values: dict[str, str], target: Path = LOCAL) -> None:
    lines = target.read_text(encoding="utf-8").splitlines() if target.exists() else []
    found = set()
    for i, line in enumerate(lines):
        if "=" in line and not line.strip().startswith("#"):
            key = line.split("=", 1)[0].strip()
            if key in values:
                lines[i] = f"{key}={values[key]}"
                found.add(key)
    for key, val in values.items():
        if key not in found:
            lines.append(f"{key}={val}")
    target.write_text("\n".join(lines) + "\n", encoding="utf-8")
    print(f"Updated {target} (git-ignored).")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("action", choices=("encrypt", "decrypt", "verify"))
    parser.add_argument("--write", action="store_true", help="write decrypted values into config/local.properties")
    args = parser.parse_args()

    password = _get_password()
    if args.action == "encrypt":
        encrypt(password)
    elif args.action == "decrypt":
        values = decrypt(password)
        if args.write:
            write_local(values)
        else:
            for k, v in values.items():
                print(f"{k}={v}")
    else:
        values = decrypt(password)
        missing = [k for k in SENSITIVE_KEYS if k not in values]
        if missing:
            raise SystemExit(f"Missing keys in encrypted bundle: {missing}")
        print(f"OK: {len(values)} secret(s) verified in {ENC}")


if __name__ == "__main__":
    main()
