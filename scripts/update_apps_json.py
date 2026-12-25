#!/usr/bin/env python3
"""Atomically update LDP Store apps.json metadata for LDP VPN using Python stdlib only."""

from __future__ import annotations

import argparse
import datetime as dt
import hashlib
import json
import os
import sys
import tempfile
import zipfile
from typing import Any

DEFAULT_PACKAGE_NAME = "com.aistudio.aegisguard.vxkptm"
DEFAULT_APP_NAME = "LDP VPN"


def compute_sha256(path: str) -> str:
    digest = hashlib.sha256()
    with open(path, "rb") as fh:
        for chunk in iter(lambda: fh.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def detect_supported_abis(apk_path: str) -> list[str]:
    abis: set[str] = set()
    with zipfile.ZipFile(apk_path, "r") as zf:
        for name in zf.namelist():
            if not name.startswith("lib/"):
                continue
            parts = name.split("/")
            if len(parts) >= 3 and parts[1]:
                abis.add(parts[1])
    return sorted(abis)


def normalize_version_name(raw: str) -> str:
    cleaned = raw.strip()
    while cleaned.lower().startswith("v") and len(cleaned) > 1 and cleaned[1].isdigit():
        cleaned = cleaned[1:]
    return cleaned


def build_entry(
    apk_path: str,
    version_name: str,
    version_code: int,
    download_url: str,
    package_name: str = DEFAULT_PACKAGE_NAME,
    app_name: str = DEFAULT_APP_NAME,
    min_sdk: int = 21,
) -> dict[str, Any]:
    clean_version = normalize_version_name(version_name)
    size_bytes = os.path.getsize(apk_path)
    sha256_hex = compute_sha256(apk_path)
    supported_abis = detect_supported_abis(apk_path)
    updated_at = dt.datetime.now(dt.timezone.utc).replace(microsecond=0).isoformat().replace("+00:00", "Z")
    return {
        "id": "ldp-vpn",
        "name": app_name,
        "packageName": package_name,
        "versionName": clean_version,
        "versionCode": int(version_code),
        "minSdk": int(min_sdk),
        "sizeBytes": int(size_bytes),
        "sha256": sha256_hex,
        "supportedAbis": supported_abis,
        "downloadUrl": download_url,
        "fileName": os.path.basename(apk_path),
        "updatedAt": updated_at,
    }


def write_json_atomic(target_path: str, payload: Any) -> None:
    parent = os.path.dirname(os.path.abspath(target_path))
    os.makedirs(parent, exist_ok=True)
    fd, tmp_path = tempfile.mkstemp(prefix=".apps_json_", suffix=".tmp", dir=parent)
    try:
        with os.fdopen(fd, "w", encoding="utf-8", newline="\n") as tmp_fh:
            json.dump(payload, tmp_fh, ensure_ascii=False, indent=2)
            tmp_fh.write("\n")
            tmp_fh.flush()
            os.fsync(tmp_fh.fileno())
        os.replace(tmp_path, target_path)
    except Exception:
        if os.path.exists(tmp_path):
            os.unlink(tmp_path)
        raise


def update_catalog(apps_json_path: str, entry: dict[str, Any]) -> Any:
    if os.path.exists(apps_json_path):
        with open(apps_json_path, "r", encoding="utf-8") as fh:
            data = json.load(fh)
    else:
        data = {"apps": []}

    def matches_target(item: Any) -> bool:
        if not isinstance(item, dict):
            return False
        pkg = item.get("packageName") or item.get("package") or ""
        name = item.get("name") or ""
        item_id = item.get("id") or ""
        return pkg == entry["packageName"] or item_id == entry["id"] or name == entry["name"]

    if isinstance(data, dict) and isinstance(data.get("apps"), list):
        items: list[Any] = data["apps"]
        updated = False
        for idx, existing in enumerate(items):
            if matches_target(existing):
                merged = dict(existing) if isinstance(existing, dict) else {}
                merged.update(entry)
                items[idx] = merged
                updated = True
                break
        if not updated:
            items.append(entry)
        data["updatedAt"] = entry["updatedAt"]
    elif isinstance(data, list):
        updated = False
        for idx, existing in enumerate(data):
            if matches_target(existing):
                merged = dict(existing) if isinstance(existing, dict) else {}
                merged.update(entry)
                data[idx] = merged
                updated = True
                break
        if not updated:
            data.append(entry)
    else:
        raise ValueError("Unsupported apps.json structure: expected JSON array or object with 'apps' array.")

    write_json_atomic(apps_json_path, data)
    return data


def parse_args(argv: list[str] | None = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Update LDP Store apps.json metadata for LDP VPN.")
    parser.add_argument("--apk", required=True, help="Path to signed APK file.")
    parser.add_argument("--version-name", required=True, help="Release versionName (e.g. 3.1).")
    parser.add_argument("--version-code", required=True, type=int, help="Release versionCode integer.")
    parser.add_argument("--download-url", required=True, help="Public HTTPS download URL for the APK.")
    parser.add_argument("--package-name", default=DEFAULT_PACKAGE_NAME, help="Android applicationId.")
    parser.add_argument("--app-name", default=DEFAULT_APP_NAME, help="Display app name.")
    parser.add_argument("--min-sdk", type=int, default=21, help="Minimum Android SDK.")
    parser.add_argument("--apps-json", help="Path to apps.json to update atomically.")
    parser.add_argument("--output-entry", help="Optional path to write standalone apps-entry.json.")
    return parser.parse_args(argv)


def main(argv: list[str] | None = None) -> int:
    args = parse_args(argv)
    if not os.path.isfile(args.apk):
        print(f"ERROR: APK file not found: {args.apk}", file=sys.stderr)
        return 1
    if not args.apps_json and not args.output_entry:
        print("ERROR: Provide at least one of --apps-json or --output-entry.", file=sys.stderr)
        return 1

    entry = build_entry(
        apk_path=args.apk,
        version_name=args.version_name,
        version_code=args.version_code,
        download_url=args.download_url,
        package_name=args.package_name,
        app_name=args.app_name,
        min_sdk=args.min_sdk,
    )

    if args.output_entry:
        write_json_atomic(args.output_entry, entry)
    if args.apps_json:
        update_catalog(args.apps_json, entry)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
