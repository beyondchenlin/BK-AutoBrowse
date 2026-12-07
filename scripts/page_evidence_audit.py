"""Review a user-supplied, redacted page-evidence manifest offline.

This program does not capture pages, open applications, interpret control coordinates,
or enable any runtime action. A complete manifest only makes a human review possible.
"""
import argparse
import json
import re
from pathlib import Path

PLATFORMS = {
    "douyin": {"chat", "payment", "login", "system_dialog", "live", "unknown"},
    "kuaishou": {"chat", "payment", "login", "system_dialog", "live", "unknown"},
    "xiaohongshu": {"chat", "payment", "login", "system_dialog", "non_video", "unknown"},
    "wechat_channels": {
        "chat", "group_chat", "payment", "login", "system_dialog", "moments",
        "article", "settings", "unknown",
    },
}
FIELDS = {"platform", "version", "kind", "fingerprint", "origin", "reviewed"}
KINDS = {"video"} | set().union(*PLATFORMS.values())
ORIGINS = {"synthetic", "user_attested"}
MIN_POSITIVE = 3
MAX_SAMPLES = 500
MAX_FILE_BYTES = 250000


def audit(samples, platform, version):
    """Return coverage for the exact version without authorizing any capability."""
    if platform not in PLATFORMS or not isinstance(version, str) or not version.strip():
        raise ValueError("Invalid requested platform or version")
    if not isinstance(samples, list) or len(samples) > MAX_SAMPLES:
        raise ValueError("Expected a bounded sample list")
    selected = {}
    conflicts = set()
    for sample in samples:
        if not isinstance(sample, dict) or set(sample) != FIELDS:
            raise ValueError("Only redacted manifest fields are allowed")
        if not isinstance(sample["platform"], str) or sample["platform"] not in PLATFORMS:
            raise ValueError("Unknown platform")
        if not isinstance(sample["version"], str) or not 1 <= len(sample["version"]) <= 80:
            raise ValueError("Invalid sample version")
        if not isinstance(sample["kind"], str) or sample["kind"] not in KINDS:
            raise ValueError("Unknown page kind")
        if not isinstance(sample["fingerprint"], str) or not re.fullmatch(
            r"[a-f0-9]{64}", sample["fingerprint"]
        ):
            raise ValueError("Expected a SHA-256 digest of redacted structural evidence")
        if not isinstance(sample["origin"], str) or sample["origin"] not in ORIGINS:
            raise ValueError("Invalid sample provenance")
        if type(sample["reviewed"]) is not bool:
            raise ValueError("Reviewed must be a boolean")
        if sample["platform"] != platform or sample["version"] != version:
            continue
        key = sample["fingerprint"]
        prior = selected.get(key)
        if prior and prior != sample:
            conflicts.add(key)
        selected[key] = sample
    accepted = [
        item for key, item in selected.items()
        if key not in conflicts and item["reviewed"] and item["origin"] == "user_attested"
    ]
    positive = sum(item["kind"] == "video" for item in accepted)
    negative = {item["kind"] for item in accepted if item["kind"] != "video"}
    missing = sorted(PLATFORMS[platform] - negative)
    synthetic = sum(item["origin"] == "synthetic" for item in selected.values())
    return {
        "platform": platform,
        "version": version,
        "user_attested_positive": positive,
        "covered_negative_kinds": sorted(negative),
        "missing_negative_kinds": missing,
        "synthetic_excluded": synthetic,
        "conflicts": len(conflicts),
        "ready_for_human_evidence_review": positive >= MIN_POSITIVE and not missing and not conflicts,
        "runtime_approved": False,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("manifest", type=Path)
    parser.add_argument("platform", choices=PLATFORMS)
    parser.add_argument("version")
    args = parser.parse_args()
    try:
        if args.manifest.stat().st_size > MAX_FILE_BYTES:
            raise ValueError("Manifest exceeds the size limit")
        samples = json.loads(args.manifest.read_text(encoding="utf-8"))
        result = audit(samples, args.platform, args.version)
    except (OSError, ValueError) as error:
        parser.exit(2, f"Evidence rejected: {error}\n")
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
