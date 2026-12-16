"""Repeat large PDF opens on a dedicated Android emulator; collect comparative memory snapshots."""
import argparse
import pathlib
import random
import re
import subprocess
import time
import zlib

PACKAGE = "io.alex.listok"
NAME = "Listok-reopen-memory-fixture.pdf"


def fixture(path):
    def stream(meta, content):
        return f"<< {meta} /Length {len(content)} >>\nstream\n".encode() + content + b"\nendstream"

    rng = random.Random(123)
    objects = [b"<< /Type /Catalog /Pages 2 0 R >>", b""]
    for _ in range(3):
        data = rng.randbytes(1152 * 1536 * 3)
        info = ("/Type /XObject /Subtype /Image /Width 1152 /Height 1536 "
                "/ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /FlateDecode")
        objects.append(stream(info, zlib.compress(data, 1)))
    pages = []
    for n in range(36):
        obj = len(objects) + 1
        pages.append(f"{obj} 0 R")
        image = 3 + n % 3
        objects.append((f"<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] "
                        f"/Resources << /XObject << /Im {image} 0 R >> >> "
                        f"/Contents {obj + 1} 0 R >>").encode())
        objects.append(stream("", b"q 612 0 0 792 0 0 cm /Im Do Q"))
    objects[1] = f"<< /Type /Pages /Count {len(pages)} /Kids [{' '.join(pages)}] >>".encode()
    with path.open("wb") as file:
        file.write(b"%PDF-1.4\n")
        offsets = [0]
        for num, obj in enumerate(objects, 1):
            offsets.append(file.tell())
            file.write(f"{num} 0 obj\n".encode() + obj + b"\nendobj\n")
        xref = file.tell()
        file.write(f"xref\n0 {len(offsets)}\n0000000000 65535 f \n".encode())
        for at in offsets[1:]:
            file.write(f"{at:010d} 00000 n \n".encode())
        file.write(f"trailer << /Size {len(offsets)} /Root 1 0 R >>\nstartxref\n{xref}\n%%EOF\n".encode())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--adb", default="adb")
    parser.add_argument("--serial", required=True)
    parser.add_argument("--out", type=pathlib.Path, required=True)
    parser.add_argument("--cycles", type=int, default=30)
    args = parser.parse_args()
    if not re.fullmatch(r"emulator-\d+", args.serial):
        parser.error("Use a dedicated emulator serial, never a physical handset.")

    def adb(*command):
        return subprocess.check_output([args.adb, "-s", args.serial, *command],
                                       encoding="utf-8", errors="replace", timeout=40).strip()

    args.out.mkdir(parents=True, exist_ok=True)
    pdf = args.out / NAME
    fixture(pdf)
    adb("push", str(pdf), "/sdcard/Download/" + NAME)
    query = f"content query --uri content://media/external/file --projection _id --where \"_display_name='{NAME}'\""
    for _ in range(15):
        found = re.search(r"_id=(\d+)", adb("shell", query))
        if found:
            break
        time.sleep(1)
    if not found:
        raise RuntimeError("The PDF fixture did not appear in MediaStore.")
    uri = "content://media/external/file/" + found[1]
    adb("shell", "am", "force-stop", PACKAGE)
    adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.Main")
    pid = adb("shell", "pidof", PACKAGE)
    if not pid:
        raise RuntimeError("Reader process did not start.")

    def record(label):
        dump = adb("shell", "dumpsys", "meminfo", "-d", pid)
        (args.out / (label + ".txt")).write_text(dump, encoding="utf-8")
        print(label, *(line.strip() for line in dump.splitlines()
                       if "TOTAL PSS:" in line or "Native Heap:" in line or "Java Heap:" in line),
              flush=True)

    def verify_view():
        adb("shell", "uiautomator", "dump", "/sdcard/listok-memory-window.xml")
        if NAME not in adb("shell", "cat", "/sdcard/listok-memory-window.xml"):
            raise RuntimeError("The reader did not display the test document.")

    time.sleep(3)
    record("00-home")
    for n in range(1, args.cycles + 1):
        start = time.monotonic()
        result = adb("shell", "am", "start", "-W", "-n", PACKAGE + "/.Main",
                     "-a", "android.intent.action.VIEW", "-d", uri, "-t", "application/pdf",
                     "--grant-read-uri-permission")
        if "Error" in result or adb("shell", "pidof", PACKAGE) != pid:
            raise RuntimeError(f"Open failed or reader was restarted on cycle {n}: {result}")
        time.sleep(1.0)
        if n in (1, 5, 15, args.cycles):
            verify_view()
            record(f"{n:02}-open")
        print(f"cycle {n}: {time.monotonic() - start:.2f}s including waits", flush=True)
        adb("shell", "input", "keyevent", "BACK")
        if n in (1, 5, 15, args.cycles):
            time.sleep(4)
            record(f"{n:02}-home")


if __name__ == "__main__":
    main()
