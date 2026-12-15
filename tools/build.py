"""Offline Android build. Only the optional AAB step uses bundletool."""
import argparse
import hashlib
import os
from pathlib import Path
import subprocess
import tempfile
import zipfile

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "build"
BUNDLETOOL = "a099cfa1543f55593bc2ed16a70a7c67fe54b1747bb7301f37fdfd6d91028e29"


def run(*args):
    subprocess.run([str(x) for x in args], check=True, cwd=ROOT)


def pack(path, items):
    with zipfile.ZipFile(path, "w") as archive:
        for name, data in sorted(items):
            entry = zipfile.ZipInfo(name)
            entry.compress_type = zipfile.ZIP_STORED if name == "resources.arsc" else zipfile.ZIP_DEFLATED
            archive.writestr(entry, data)


def build(tmp, platform, bt, bundle):
    suffix = ".exe" if os.name == "nt" else ""
    aapt = bt / ("aapt2" + suffix)
    align = bt / ("zipalign" + suffix)
    android = platform / "android.jar"
    classes = tmp / "classes"
    classes.mkdir()
    run(aapt, "compile", "--dir", "res", "-o", tmp / "res.zip")
    link = [aapt, "link", "-I", android, "--manifest", "AndroidManifest.xml",
            "--java", tmp / "generated", "-o", tmp / "base.apk", tmp / "res.zip"]
    run(*link)
    run("javac", "-encoding", "UTF-8", "--release", "11", "-classpath", android,
        "-d", classes, *sorted((ROOT / "src").glob("*.java")),
        *sorted((tmp / "generated").rglob("*.java")))
    run("jar", "cf", tmp / "classes.jar", "-C", classes, ".")
    run("java", "-cp", bt / "lib/d8.jar", "com.android.tools.r8.D8", "--release",
        "--min-api", "35", "--lib", android, "--output", tmp, tmp / "classes.jar")
    dex = (tmp / "classes.dex").read_bytes()
    if (tmp / "classes2.dex").exists():
        raise RuntimeError("Multidex not supported")
    with zipfile.ZipFile(tmp / "base.apk") as z:
        pack(tmp / "unaligned.apk", [(n, z.read(n)) for n in z.namelist()] + [("classes.dex", dex)])
    apk = OUT / "Listok-unsigned.apk"
    run(align, "-f", "4", tmp / "unaligned.apk", apk)
    run(align, "-c", "4", apk)
    if not bundle:
        return
    if hashlib.sha256(bundle.read_bytes()).hexdigest() != BUNDLETOOL:
        raise ValueError("Expected official bundletool-all-1.18.3.jar")
    run(aapt, "convert", "--output-format", "proto", "-o", tmp / "proto.apk", tmp / "base.apk")
    with zipfile.ZipFile(tmp / "proto.apk") as z:
        items = [("manifest/" + n if n == "AndroidManifest.xml" else n, z.read(n))
                 for n in z.namelist()]
    pack(tmp / "module.zip", items + [("dex/classes.dex", dex)])
    tool = ["java", "-jar", bundle]
    run(*tool, "build-bundle", f"--modules={tmp / 'module.zip'}", f"--output={tmp / 'app.aab'}")
    run(*tool, "validate", f"--bundle={tmp / 'app.aab'}")
    (tmp / "app.aab").replace(OUT / "Listok-unsigned.aab")


if __name__ == "__main__":
    cli = argparse.ArgumentParser()
    cli.add_argument("--sdk", default=os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT"))
    cli.add_argument("--platform", type=Path)
    cli.add_argument("--tools", type=Path)
    cli.add_argument("--bundletool", type=Path)
    args = cli.parse_args()
    sdk = Path(args.sdk or ".")
    platform = args.platform or sdk / "platforms/android-37.2"
    bt = args.tools or sdk / "build-tools/37.0.0"
    OUT.mkdir(exist_ok=True)
    with tempfile.TemporaryDirectory(dir=OUT) as work:
        build(Path(work), platform.resolve(), bt.resolve(),
              args.bundletool.resolve() if args.bundletool else None)
