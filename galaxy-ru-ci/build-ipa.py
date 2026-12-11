#!/usr/bin/env python3
# SPDX-License-Identifier: GPL-2.0-or-later

"""Build the Galaxy RU variant for an iOS device and package it for re-signing."""

import argparse
import hashlib
import os
import platform
import plistlib
import shutil
import subprocess
import tarfile
import tempfile
import zipfile
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / ".build/galaxy-ru"
CACHE = BUILD / "assets"
UPSTREAM = "bed988d66df0b767f0b508db6bada10fbda86707"
RELEASE = "https://github.com/imxieyi/Kernarium/releases/download/andarium-1.2/"
APK_SHA256 = "753c438fcd64624a2b7fb0c06fce2afc2fe90da822e5409d5e6f09d126ed32ab"
APK_NAME = "GalaxyRU.apk"
APK_LOOKUP = 'Bundle.main.url(forResource: "GalaxyRU", withExtension: "apk")'
KERNEL = "android-6.18-arm64-4k-order3-fix-d1"
ANDROID = "lineage24-mainline6.18-4k-20261201-los24-r33"
ASSETS = {
    KERNEL: "4c193d43493822c6d263e8d5683bb1783b3ae761a9d0660d35c55117f67dd8a4",
    ANDROID: "16213c57d17ddaeb0831e20f444428ea8ccb7e48ed7957f21c9b4057bdccc237",
    ANDROID + "-aot": "ea0d65feaf759e12eb488c12e4a0516bc9ba9dea5395040331741607b0ae2856",
}
MAIN_PROJECT = "Andarium/Andarium.xcodeproj"
ENTITLEMENTS = ROOT / "Andarium/Config/Andarium.entitlements"
BUNDLE_ID = "local.galaxyru.andarium"
APP_PATH = "Payload/Andarium.app"


def sha256(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def verify_hash(path, expected):
    actual = sha256(path)
    if actual != expected:
        raise ValueError(f"SHA-256 mismatch for {path}\nExpected {expected}\nActual   {actual}")


def run(*arguments, timeout=3600, capture=False):
    command = [str(argument) for argument in arguments]
    print("+", subprocess.list2cmdline(command), flush=True)
    result = subprocess.run(
        command, cwd=ROOT, timeout=timeout, check=True, text=True,
        stdout=subprocess.PIPE if capture else None,
    )
    return result.stdout.strip() if capture else None


def check_apk(apk):
    verify_hash(apk, APK_SHA256)
    with zipfile.ZipFile(apk) as archive:
        if "AndroidManifest.xml" not in archive.namelist():
            raise ValueError("The APK does not contain AndroidManifest.xml")


def check_sources():
    run("git", "merge-base", "--is-ancestor", UPSTREAM, "HEAD", timeout=30)
    support = ROOT / "Andarium/Andarium/Shared/AppModel+AndroidApps.swift"
    if APK_LOOKUP not in support.read_text(encoding="utf-8"):
        raise ValueError("The Galaxy RU first-launch integration is missing from this checkout")


def unpack_asset(name, destination):
    archive_path = CACHE / (name + ".tar.gz")
    if not archive_path.exists():
        with tempfile.TemporaryDirectory(prefix="download-", dir=CACHE) as temporary:
            download = Path(temporary) / archive_path.name
            run("curl", "--fail", "--location", "--connect-timeout", "30", "--max-time", "1800",
                "--output", download, RELEASE + archive_path.name, timeout=1820)
            verify_hash(download, ASSETS[name])
            download.replace(archive_path)
    verify_hash(archive_path, ASSETS[name])
    if destination.exists():
        return
    destination.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="extract-", dir=destination.parent) as temporary:
        scratch = Path(temporary)
        with tarfile.open(archive_path, "r:gz") as archive:
            archive.extractall(scratch, filter="data")
        unpacked = scratch / name
        if not unpacked.is_dir():
            raise ValueError(f"The release archive has no {name} directory")
        unpacked.rename(destination)


def prepare_inputs():
    # Finish the publishers' scratch-heavy work before extracting Android.
    prefixes = ROOT / ".build/dependencies"
    if not (prefixes / "apple-gpu-vulkan-experiment/ios-device-arm64").is_dir():
        run("bash", "dependencies/prepare.sh", "--product", "apple-gpu-vulkan-experiment")
    if not (prefixes / "ios-device-arm64/network").is_dir():
        run("bash", "dependencies/prepare.sh", "--product", "ios-network")
    # Each upstream builder verifies an existing prefix before reusing it.
    run("bash", "dependencies/build-apple-gpu.sh", "--platform", "ios")
    run("bash", "dependencies/build-ios-network.sh", "--platform", "ios")
    run("df", "-h", ROOT, timeout=30)


def prepare_android_inputs():
    CACHE.mkdir(parents=True, exist_ok=True)
    kernel = ROOT / ".build/kernel/artifacts" / KERNEL
    if not kernel.exists():
        unpack_asset(KERNEL, kernel)
        (CACHE / f"{KERNEL}.tar.gz").unlink(missing_ok=True)
    installed = ROOT / ".build/android/releases" / ANDROID
    installed_aot = ROOT / ".build/android/aot" / ANDROID
    if not installed.exists():
        with tempfile.TemporaryDirectory(prefix="android-inputs-", dir=BUILD) as temporary:
            android = Path(temporary) / ANDROID
            aot = Path(temporary) / (ANDROID + "-aot")
            unpack_asset(ANDROID, android)
            (CACHE / f"{ANDROID}.tar.gz").unlink(missing_ok=True)
            unpack_asset(ANDROID + "-aot", aot)
            (CACHE / f"{ANDROID}-aot.tar.gz").unlink(missing_ok=True)
            run("python3", "android/lineage-24/tools/install-release.py", "--source", android,
                "--aot-artifact", aot)
    if not installed_aot.is_dir():
        raise ValueError(f"The accepted AOT companion is missing: {installed_aot}")
    run("df", "-h", ROOT, timeout=30)


def build_app():
    prepare_android_inputs()
    prepare_inputs()
    run("cmake", "--preset", "kernarium-ios-device-android", "-DUML_AOT_MODE=ON", "-DUML_AOT_ARTIFACT=")
    run("cmake", "--build", "--preset", "kernarium-ios-device-android")
    run("bash", "Kernarium/scripts/package-ios-frameworks.sh", "--runtimes", "android")
    run("python3", "Andarium/scripts/stage-system-image.py")
    derived = BUILD / "DerivedData"
    app_xcode = os.environ.get("GALAXY_RU_APP_XCODE")
    app_builder = ["env", f"DEVELOPER_DIR={app_xcode}", "xcodebuild"] if app_xcode else ["xcodebuild"]
    run(*app_builder, "-project", MAIN_PROJECT, "-scheme", "Andarium", "-configuration", "Release",
        "-destination", "generic/platform=iOS", "-derivedDataPath", derived,
        f"PRODUCT_BUNDLE_IDENTIFIER={BUNDLE_ID}", "INFOPLIST_KEY_CFBundleDisplayName=Galaxy RU",
        "CURRENT_PROJECT_VERSION=20", "CODE_SIGNING_ALLOWED=NO", "build")
    app = derived / "Build/Products/Release-iphoneos/Andarium.app"
    if not app.is_dir():
        raise ValueError(f"Xcode did not produce the expected iPhone app: {app}")
    return app


def check_app_info(info):
    if info.get("CFBundleIdentifier") != BUNDLE_ID or info.get("CFBundleDisplayName") != "Galaxy RU":
        raise ValueError("Xcode did not apply the Galaxy RU name and bundle identifier")
    if "iPhoneOS" not in info.get("CFBundleSupportedPlatforms", []):
        raise ValueError("Xcode did not build the physical iPhone target")


def check_packaged_apk(archive):
    with archive.open(f"{APP_PATH}/{APK_NAME}") as stream:
        if hashlib.file_digest(stream, "sha256").hexdigest() != APK_SHA256:
            raise ValueError("The Galaxy RU APK did not survive IPA packaging")


def save_package(package, output):
    if output.exists():
        raise FileExistsError(f"Output already exists: {output}")
    package.rename(output)
    print(f"{sha256(output)}  {output}")


def package_app(app, apk, output):
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="galaxy-ru-ipa-", dir=output.parent) as temporary:
        staging = Path(temporary)
        payload = staging / "Payload"
        payload.mkdir()
        packaged = payload / app.name
        run("cp", "-cRP", app, packaged, timeout=600)
        if apk is not None:
            shutil.copyfile(apk, packaged / APK_NAME)
            verify_hash(packaged / APK_NAME, APK_SHA256)
        with (packaged / "Info.plist").open("rb") as stream:
            info = plistlib.load(stream)
        check_app_info(info)
        executable = packaged / info["CFBundleExecutable"]
        if run("xcrun", "lipo", "-archs", executable, capture=True, timeout=30) != "arm64":
            raise ValueError("The IPA must contain an arm64 iPhone executable")
        if list(packaged.rglob("*.appex")):
            raise ValueError("An unexpected app extension requires its own signing configuration")
        frameworks = packaged / "Frameworks"
        nested = [*frameworks.rglob("*.framework"), *frameworks.rglob("*.dylib")]
        for component in sorted(nested, key=lambda path: len(path.parts), reverse=True):
            if not component.is_symlink():
                run("codesign", "--force", "--sign", "-", component, timeout=120)
        run("codesign", "--force", "--sign", "-", "--entitlements", ENTITLEMENTS, packaged, timeout=120)
        run("codesign", "--verify", "--strict", "--deep", packaged, timeout=120)
        package = staging / output.name
        run("ditto", "-c", "-k", "--norsrc", "--keepParent", payload, package, timeout=600)
        if apk is not None:
            with zipfile.ZipFile(package) as archive:
                check_packaged_apk(archive)
        save_package(package, output)
    print("Re-sign this IPA for the iPhone before installing it." if apk else
          "This build template contains no Galaxy RU APK.")


def assemble_from(template, apk, output):
    output.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="galaxy-ru-ipa-", dir=output.parent) as temporary:
        package = Path(temporary) / output.name
        shutil.copyfile(template, package)
        with zipfile.ZipFile(package, "a") as archive:
            info = plistlib.loads(archive.read(f"{APP_PATH}/Info.plist"))
            check_app_info(info)
            executable = archive.getinfo(f"{APP_PATH}/{info['CFBundleExecutable']}")
            unix_mode = executable.external_attr >> 16
            if not unix_mode & 0o111:
                raise ValueError("The template does not contain an executable iOS app")
            archive.getinfo(f"{APP_PATH}/_CodeSignature/CodeResources")
            apk_entry = f"{APP_PATH}/{APK_NAME}"
            if apk_entry in archive.namelist():
                raise ValueError("The template already carries a Galaxy RU APK")
            archive.write(apk, apk_entry, compress_type=zipfile.ZIP_STORED)
        with zipfile.ZipFile(package) as archive:
            check_packaged_apk(archive)
        save_package(package, output)
    print("The template's resource seal is stale after APK insertion. Fully re-sign this IPA before installing it.")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--apk", type=Path, help="original Galaxy RU R141 APK")
    parser.add_argument("--output", type=Path, help="output file, which must not exist")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--check-only", action="store_true", help="verify the APK and source on any host")
    mode.add_argument("--prepare-android-only", action="store_true", help="download and verify the accepted Android image")
    mode.add_argument("--compile-only", action="store_true", help="build a .zip template without sending it an APK")
    mode.add_argument("--assemble-from", type=Path, metavar="TEMPLATE.zip",
                      help="add R141 to an existing build template on any host")
    args = parser.parse_args()
    if args.prepare_android_only:
        check_sources()
        prepare_android_inputs()
        return
    expected_suffix = ".zip" if args.compile_only else ".ipa"
    if not args.check_only and (args.output is None or args.output.suffix.lower() != expected_suffix):
        parser.error(f"--output FILE{expected_suffix} is required for this mode")
    if args.compile_only and args.apk is not None:
        parser.error("--compile-only does not take an APK")
    if not args.compile_only and args.apk is None:
        parser.error("--apk is required for this mode")
    apk = args.apk.resolve(strict=True) if args.apk else None
    if apk is not None:
        check_apk(apk)
    if not args.assemble_from:
        check_sources()
    if args.check_only:
        print("Galaxy RU R141 and the Andarium source integration passed the input checks.")
        return
    output = args.output.resolve()
    if output.exists():
        raise FileExistsError(f"Output already exists: {output}")
    if args.assemble_from:
        assemble_from(args.assemble_from.resolve(strict=True), apk, output)
        return
    if (platform.system(), platform.machine()) != ("Darwin", "arm64"):
        raise ValueError("Building the device IPA requires an Apple silicon Mac with Xcode 27")
    for tool in ("xcodebuild", "xcrun", "cmake", "ninja", "codesign", "ditto", "python3", "curl"):
        if shutil.which(tool) is None:
            raise ValueError(f"Missing required tool: {tool}")
    version = run("xcodebuild", "-version", capture=True, timeout=30)
    if not version.startswith("Xcode 27"):
        raise ValueError(f"Select Xcode 27 before building this checkout. Found {version}")
    package_app(build_app(), apk, output)


if __name__ == "__main__":
    try:
        main()
    except (OSError, KeyError, ValueError, tarfile.TarError, zipfile.BadZipFile, subprocess.SubprocessError) as error:
        raise SystemExit(f"Galaxy RU IPA build failed: {error}") from error
