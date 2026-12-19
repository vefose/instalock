#!/usr/bin/env python3
"""Small helper for dumping and searching UI hierarchies over adb."""
import collections
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

ADB = os.environ.get("ADB", "adb")
DEV = os.environ.get("IGDEV", "")
SCRATCH = os.path.dirname(os.path.abspath(__file__))


def adb(*args, timeout=60):
    cmd = [ADB]
    if DEV:
        cmd += ["-s", DEV]
    cmd += list(args)
    return subprocess.run(cmd, capture_output=True, text=True, timeout=timeout)


def dump(name="ui"):
    remote = f"/sdcard/{name}.xml"
    local = os.path.join(SCRATCH, f"{name}.xml")
    for _ in range(3):
        r = adb("shell", "uiautomator", "dump", remote)
        if "dumped to" in (r.stdout + r.stderr):
            break
        time.sleep(2)
    else:
        raise RuntimeError(f"dump failed: {r.stdout}{r.stderr}")
    adb("pull", remote, local)
    return ET.parse(local).getroot(), local


def bounds(n):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds", ""))
    return tuple(map(int, m.groups())) if m else None


def center(n):
    x1, y1, x2, y2 = bounds(n)
    return (x1 + x2) // 2, (y1 + y2) // 2


def find(root, *, desc=None, rid=None, text=None, cls=None):
    out = []
    for n in root.iter("node"):
        if desc is not None and desc not in (n.get("content-desc") or ""):
            continue
        if rid is not None and rid not in (n.get("resource-id") or ""):
            continue
        if text is not None and text not in (n.get("text") or ""):
            continue
        if cls is not None and cls not in (n.get("class") or ""):
            continue
        out.append(n)
    return out


def tap(n):
    x, y = center(n)
    adb("shell", "input", "tap", str(x), str(y))
    return x, y


def summarize(root, label=""):
    nodes = list(root.iter("node"))
    ids = [n.get("resource-id") for n in nodes if n.get("resource-id")]
    ds = [n.get("content-desc") for n in nodes if n.get("content-desc")]
    print(f"--- {label} : {len(nodes)} nodes ---")
    print("  resource-ids:")
    for k, v in collections.Counter(ids).most_common(30):
        print(f"    {v:3}  {k}")
    print("  content-desc:")
    for k, v in collections.Counter(ds).most_common(25):
        print(f"    {v:3}  {k[:100]}")


if __name__ == "__main__":
    root, path = dump(sys.argv[1] if len(sys.argv) > 1 else "ui")
    summarize(root, path)
