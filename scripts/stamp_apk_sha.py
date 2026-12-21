"""Write the SHA-256 of a release APK into version.json.

Usage: python scripts/stamp_apk_sha.py path/to/TVGuide.apk
The app verifies the downloaded update against this hash before installing it.
"""
import hashlib
import json
import sys
from pathlib import Path


def main() -> None:
    if len(sys.argv) != 2:
        sys.exit("usage: stamp_apk_sha.py <apk>")
    apk = Path(sys.argv[1])
    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    version_path = Path("version.json")
    data = json.loads(version_path.read_text(encoding="utf-8"))
    data["sha256"] = digest
    version_path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"version.json sha256 = {digest}")


if __name__ == "__main__":
    main()
