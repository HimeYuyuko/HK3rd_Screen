#!/usr/bin/env python3
"""Cross-platform (Windows & Linux CI) standalone builder for HK3rd Lockscreen Public Edition.

Looks for build tools in:
  - Android SDK: ./tools/android-sdk, ../tools/android-sdk, $ANDROID_HOME, or $ANDROID_SDK_ROOT
  - Signer & libs: ./tools or ../tools
"""

from __future__ import annotations

import json
import os
import re
import shutil
import subprocess
import sys
import tempfile
import zipfile
from pathlib import Path

REPO_DIR = Path(__file__).resolve().parent
TOOLS_DIR = (REPO_DIR / "tools") if (REPO_DIR / "tools").exists() else (REPO_DIR.parent / "tools")


def find_sdk_dir() -> Path:
    candidates = [
        TOOLS_DIR / "android-sdk",
        REPO_DIR / "tools" / "android-sdk",
        REPO_DIR.parent / "tools" / "android-sdk",
    ]
    for env_key in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        val = os.environ.get(env_key)
        if val:
            candidates.append(Path(val))
    for c in candidates:
        if (c / "platforms" / "android-35" / "android.jar").exists():
            return c
    return candidates[0]


def find_build_tools(sdk_dir: Path) -> Path:
    bt_root = sdk_dir / "build-tools"
    preferred = bt_root / "35.0.0"
    if preferred.exists():
        return preferred
    if bt_root.exists():
        versions = sorted((p for p in bt_root.iterdir() if p.is_dir()), reverse=True)
        if versions:
            return versions[0]
    return preferred


SDK_DIR = find_sdk_dir()
ANDROID_JAR = SDK_DIR / "platforms" / "android-35" / "android.jar"
BUILD_TOOLS = find_build_tools(SDK_DIR)
AAPT2 = BUILD_TOOLS / ("aapt2.exe" if os.name == "nt" else "aapt2")
D8_JAR = BUILD_TOOLS / "lib" / "d8.jar"
SIGNER_JAR = TOOLS_DIR / "apk" / "uber-apk-signer.jar"
ORT_AAR = TOOLS_DIR / "android-libs" / "onnxruntime-android.aar"
ISNET_INT8 = TOOLS_DIR / "android-libs" / "isnet-anime-int8.onnx"

SHARED_DIR = REPO_DIR / "shared"
ED_DIR = REPO_DIR / "public_edition"
BUILD_DIR = Path(tempfile.gettempdir()) / "hk3rd_screen_build"
OUT_DIR = REPO_DIR / "output"


def run(cmd: list, label: str) -> None:
    print(f"[{label}] ...", flush=True)
    res = subprocess.run([str(c) for c in cmd], capture_output=True, text=True)
    if res.returncode != 0:
        if res.stdout:
            print(res.stdout, file=sys.stderr)
        if res.stderr:
            print(res.stderr, file=sys.stderr)
        sys.exit(f"{label} failed (exit {res.returncode})")


def copy_tree_contents(src: Path, dst: Path) -> None:
    if not src.exists():
        return
    for item in src.rglob("*"):
        if item.is_file():
            target = dst / item.relative_to(src)
            target.parent.mkdir(parents=True, exist_ok=True)
            shutil.copy2(item, target)


def load_version(repo_dir: Path) -> tuple[int, str]:
    vf = repo_dir / "version.json"
    if vf.exists():
        data = json.loads(vf.read_text(encoding="utf-8"))
        return int(data["versionCode"]), str(data["versionName"])
    return 1, "1.0"


def sync_manifest_version(manifest_path: Path, ver_code: int, ver_name: str) -> None:
    text = manifest_path.read_text(encoding="utf-8")
    updated = re.sub(r'android:versionCode="[^"]*"', f'android:versionCode="{ver_code}"', text)
    updated = re.sub(r'android:versionName="[^"]*"', f'android:versionName="{ver_name}"', updated)
    if updated != text:
        manifest_path.write_text(updated, encoding="utf-8")


def main() -> int:
    for req in (ANDROID_JAR, AAPT2, D8_JAR, SIGNER_JAR, ORT_AAR, ISNET_INT8):
        if not req.exists():
            sys.exit(f"Missing required build dependency: {req}")

    ver_code, ver_name = load_version(REPO_DIR)
    sync_manifest_version(ED_DIR / "AndroidManifest.xml", ver_code, ver_name)
    apk_base = f"HK3rd_Lockscreen_v{ver_name}"

    if BUILD_DIR.exists():
        shutil.rmtree(BUILD_DIR, ignore_errors=True)
    merged_res = BUILD_DIR / "res"
    merged_assets = BUILD_DIR / "assets"
    gen_java = BUILD_DIR / "gen"
    classes_dir = BUILD_DIR / "classes"
    dex_dir = BUILD_DIR / "dex"
    ort_dir = BUILD_DIR / "ort"
    for d in (merged_res, merged_assets, gen_java, classes_dir, dex_dir, ort_dir, OUT_DIR):
        d.mkdir(parents=True, exist_ok=True)

    copy_tree_contents(SHARED_DIR / "res", merged_res)
    copy_tree_contents(ED_DIR / "res", merged_res)
    copy_tree_contents(SHARED_DIR / "assets", merged_assets)
    copy_tree_contents(ED_DIR / "assets", merged_assets)

    model_dst = merged_assets / "models" / "isnet-anime-int8.onnx"
    model_dst.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(ISNET_INT8, model_dst)

    native_libs: list[tuple[str, bytes]] = []
    with zipfile.ZipFile(ORT_AAR, "r") as z:
        ort_jar = ort_dir / "onnxruntime.jar"
        ort_jar.write_bytes(z.read("classes.jar"))
        for name in z.namelist():
            if name.startswith("jni/arm64-v8a/") and name.endswith(".so"):
                native_libs.append((f"lib/arm64-v8a/{name.split('/')[-1]}", z.read(name)))

    res_zip = BUILD_DIR / "resources.zip"
    run([AAPT2, "compile", "--dir", merged_res, "-o", res_zip], "1/5 aapt2 compile")

    base_apk = BUILD_DIR / "base.apk"
    run(
        [
            AAPT2, "link",
            "-o", base_apk,
            "-I", ANDROID_JAR,
            "--manifest", ED_DIR / "AndroidManifest.xml",
            "-A", merged_assets,
            "--java", gen_java,
            "--auto-add-overlay",
            "-0", ".onnx",
            res_zip,
        ],
        "2/5 aapt2 link",
    )

    java_files = sorted(
        list((SHARED_DIR / "java").rglob("*.java"))
        + list((ED_DIR / "java").rglob("*.java"))
        + list(gen_java.rglob("*.java"))
    )
    cp = os.pathsep.join([str(ANDROID_JAR), str(ort_jar)])
    run(
        [
            "javac",
            "--release", "11",
            "-encoding", "UTF-8",
            "-cp", cp,
            "-d", classes_dir,
            *java_files,
        ],
        "3/5 javac",
    )

    class_files = sorted(classes_dir.rglob("*.class"))
    run(
        [
            "java", "-cp", D8_JAR, "com.android.tools.r8.D8",
            "--release",
            "--min-api", "26",
            "--lib", ANDROID_JAR,
            "--output", dex_dir,
            *class_files,
            ort_jar,
        ],
        "4/5 d8",
    )

    unsigned_apk = BUILD_DIR / f"{apk_base}-unsigned.apk"
    shutil.copy2(base_apk, unsigned_apk)
    with zipfile.ZipFile(unsigned_apk, "a") as zf:
        for dex in sorted(dex_dir.glob("*.dex")):
            zf.write(dex, dex.name, compress_type=zipfile.ZIP_DEFLATED)
        for arc_name, raw_bytes in native_libs:
            zi = zipfile.ZipInfo(arc_name)
            zi.compress_type = zipfile.ZIP_STORED
            zf.writestr(zi, raw_bytes)

    run(
        [
            "java", "-jar", SIGNER_JAR,
            "--apks", unsigned_apk,
            "--out", OUT_DIR,
        ],
        "5/5 sign & align",
    )

    signed = sorted(OUT_DIR.glob(f"{apk_base}*-aligned-*Signed.apk"))
    if not signed:
        sys.exit("Signed APK was not generated.")
    final_apk = OUT_DIR / f"{apk_base}.apk"
    shutil.move(str(signed[0]), str(final_apk))
    for idsig in OUT_DIR.glob(f"{apk_base}*.idsig"):
        idsig.unlink(missing_ok=True)
    print(f"\nBUILD SUCCESS: {final_apk} ({final_apk.stat().st_size / 1024 / 1024:.2f} MB) [v{ver_name} / code {ver_code}]")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
