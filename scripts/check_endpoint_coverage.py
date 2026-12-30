#!/usr/bin/env python3
"""Verify every OpenAPI operation is implemented by a resource method or deliberately omitted."""

from __future__ import annotations

import argparse
import json
import pathlib
import re
import sys

HTTP_METHODS = {"get", "post", "put", "patch", "delete"}

DELIBERATE_OMISSIONS: dict[tuple[str, str], str] = {
    (
        "GET",
        "/communities/{}/icon",
    ): "Binary WebP image read; resolve iconUrl against baseUrl and fetch with client.request(\"GET\", ...).",
    (
        "GET",
        "/communities/{}/banner",
    ): "Binary WebP image read; resolve bannerUrl against baseUrl and fetch with client.request(\"GET\", ...).",
}

# Served by utoipa outside the OpenAPI `paths` map.
ALLOWED_EXTRA_SDK_OPS: set[tuple[str, str]] = {
    ("GET", "/openapi.json"),
}

TRANSPORT_CALL_RE = re.compile(
    r'transport\.(get|post|put|patch|delete)\(\s*(?:path\s*=\s*)?"([^"]+)"',
    re.DOTALL,
)


def normalize_openapi_path(path: str) -> str:
    return re.sub(r"\{[^}]+\}", "{}", path)


def normalize_kotlin_path(path: str) -> str:
    return re.sub(r"\$\{[^}]+\}|\$[A-Za-z_][A-Za-z0-9_]*", "{}", path)


def load_openapi_ops(spec_path: pathlib.Path) -> set[tuple[str, str]]:
    spec = json.loads(spec_path.read_text(encoding="utf-8"))
    ops: set[tuple[str, str]] = set()
    for path, methods in spec.get("paths", {}).items():
        if not isinstance(methods, dict):
            continue
        for method in methods:
            if method.lower() in HTTP_METHODS:
                ops.add((method.upper(), normalize_openapi_path(path)))
    return ops


def load_sdk_ops(resources_dir: pathlib.Path) -> set[tuple[str, str]]:
    ops: set[tuple[str, str]] = set()
    for kt_file in sorted(resources_dir.glob("*.kt")):
        text = kt_file.read_text(encoding="utf-8")
        for method, path in TRANSPORT_CALL_RE.findall(text):
            ops.add((method.upper(), normalize_kotlin_path(path)))
    return ops


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument(
        "--spec",
        type=pathlib.Path,
        default=pathlib.Path("gradle/openapi.json"),
        help="Path to OpenAPI JSON document",
    )
    parser.add_argument(
        "--resources",
        type=pathlib.Path,
        default=pathlib.Path("src/main/kotlin/dev/actos/resources"),
        help="Directory containing resource Kotlin source files",
    )
    args = parser.parse_args()

    spec_ops = load_openapi_ops(args.spec)
    sdk_ops = load_sdk_ops(args.resources)
    omitted_ops = set(DELIBERATE_OMISSIONS)

    missing = sorted(spec_ops - sdk_ops - omitted_ops)
    stale_omissions = sorted(omitted_ops - (spec_ops - sdk_ops))
    unknown_sdk = sorted(sdk_ops - spec_ops - ALLOWED_EXTRA_SDK_OPS)

    if not missing and not stale_omissions and not unknown_sdk:
        print(
            f"Endpoint coverage OK: {len(spec_ops)} OpenAPI operations "
            f"({len(spec_ops - omitted_ops)} implemented, {len(omitted_ops)} deliberately omitted)."
        )
        return 0

    if missing:
        print("ERROR: OpenAPI operations missing from SDK (and not in DELIBERATE_OMISSIONS):")
        for method, path in missing:
            print(f"  - {method:6s} {path}")

    if stale_omissions:
        print("ERROR: Stale DELIBERATE_OMISSIONS entries (implemented or removed from OpenAPI):")
        for method, path in stale_omissions:
            print(f"  - {method:6s} {path}")

    if unknown_sdk:
        print("ERROR: SDK transport calls not present in OpenAPI document:")
        for method, path in unknown_sdk:
            print(f"  - {method:6s} {path}")

    return 1


if __name__ == "__main__":
    sys.exit(main())
