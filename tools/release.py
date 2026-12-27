"""Validate both Android outputs before generating the public release manifest."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess

REPO = "shahrear-dev/ViSave"
PACKAGE = "dev.shahrear.visave.preview7"
# Public SHA-256 of the signing certificate read from both distributed 0.7 APKs.
CERT = "e12206b669e32731dd966e086bd7d3abcee0a009a0fe2fe2d3e7545fdb60ada6"
ABIS = ("arm64-v8a", "armeabi-v7a")
BASE = "https://github.com/" + REPO + "/releases/download/"


def require(condition, message):
    if not condition:
        raise ValueError(message)


def run(*args):
    return subprocess.check_output(args, text=True)


def inspect(folder, abi):
    apk = folder / f"ViSave-{abi}.apk"
    tools = Path(os.environ["ANDROID_HOME"]) / "build-tools/35.0.0"
    report = run(tools / "apksigner", "verify", "--verbose", "--print-certs", apk)
    badging = run(tools / "aapt", "dump", "badging", apk)
    return validate(report, badging, abi)


def validate(report, badging, abi):
    certs = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]+)$", report, re.M)
    require([c.lower() for c in certs] == [CERT], "Signing certificate differs from distributed 0.7")
    require(re.search(r"^Verified using v2 scheme .*: true$", report, re.M), "APK v2 signature missing")
    m = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'", badging, re.M)
    require(m and m[1] == PACKAGE, "Unexpected package ID")
    require("application-debuggable" not in badging, "Debug builds are forbidden")
    require(re.findall(r"^native-code: (.+)$", badging, re.M) == ["'" + abi + "'"], "Wrong ABI")
    require(re.fullmatch(r"[0-9]+(?:[.][0-9]+){1,3}", m[3]), "Invalid version name")
    return int(m[2]), m[3]


def check_history(code, releases):
    require(7 < code <= 2100000000, "Version code must increase from 7")
    for item in releases:
        tag = item["tag_name"]
        match = re.fullmatch(r"visave-([1-9][0-9]*)", tag)
        require(match is not None, "Unrecognized release history. Review existing tags before proceeding.")
        require(code > int(match[1]), "Version has already been reserved or published")


def manifest(folder, versions, notes, critical):
    require(len(versions) == len(ABIS) and len(set(versions)) == 1, "ARM builds disagree")
    code, name = versions[0]
    tag = f"visave-{code}"
    require(0 < len(notes) <= 16 and sum(map(len, notes)) <= 3900, "Invalid changelog")
    require(all(0 < len(line) <= 300 and line.isprintable() for line in notes), "Invalid changelog line")
    assets = {}
    for abi in ABIS:
        apk = folder / f"ViSave-{abi}.apk"
        size = apk.stat().st_size
        require(0 < size <= 160 * 1024 * 1024, "Invalid APK size")
        with apk.open("rb") as source:
            sha = hashlib.file_digest(source, "sha256").hexdigest()
        assets[abi] = dict(downloadUrl=BASE + tag + "/" + apk.name, sha256=sha, bytes=size)
    return dict(applicationId=PACKAGE, version=name, versionCode=code, mandatory=critical,
                changelog=notes, assets=assets)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--tag", required=True)
    parser.add_argument("--critical", action="store_true")
    parser.add_argument("folder", type=Path)
    args = parser.parse_args()
    require(os.environ["GITHUB_REPOSITORY"] == REPO, "Unexpected repository")
    versions = [inspect(args.folder, abi) for abi in ABIS]
    notes = [s.strip() for s in Path("tools/release-notes.txt").read_text().splitlines() if s.strip()]
    result = manifest(args.folder, versions, notes, args.critical)
    require(args.tag == "visave-" + str(result["versionCode"]), "Tag must match verified APK versionCode")
    pages = json.loads(run("gh", "api", "--paginate", "--slurp", f"repos/{REPO}/releases?per_page=100"))
    check_history(result["versionCode"], [item for page in pages for item in page])
    tags = run("gh", "api", "--paginate", f"repos/{REPO}/tags?per_page=100", "--jq", ".[].name").splitlines()
    require(args.tag not in tags, "Tag already exists")
    with (args.folder / "version.json").open("x", encoding="utf-8") as f:
        json.dump(result, f, indent=2, ensure_ascii=False)
    print(json.dumps(result, ensure_ascii=False))


if __name__ == "__main__":
    main()
