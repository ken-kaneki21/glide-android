"""Prepare Gradle inputs from already downloaded, pinned upstream files. No network."""
import argparse
import hashlib
import tarfile
import zipfile
from pathlib import Path

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("inputs", type=Path)
root = parser.parse_args().inputs
archives = {
    "bergamot.tgz": "9011be93222d839d7448ffdf00549d53ce8f541fd782ffc79779d1756397c41f",
    "mobilenet.zip": "d32432d28673a936b2d6281ab0600c71cf7226dfe4cdcef3012555f691744166",
    "tflite-api.aar": "1d1ffffe9d15969882c856249a3018ccd2199319e195a63b7b58699fc8cb836f",
}
for name, expected in archives.items():
    if hashlib.sha256((root / name).read_bytes()).hexdigest() != expected:
        raise ValueError(f"Wrong archive: {name}")

def save(path, data):
    if path.exists() and path.read_bytes() != data:
        raise ValueError(f"Existing file differs: {path}")
    path.parent.mkdir(parents=True, exist_ok=True)
    if not path.exists():
        path.write_bytes(data)

with zipfile.ZipFile(root / "tflite-api.aar") as archive:
    save(root / "tflite-api.jar", archive.read("classes.jar"))
with tarfile.open(root / "mobilenet.zip") as archive:
    save(root / "mobilenet.tflite", archive.extractfile("./mobilenet_v1_1.0_224_quant.tflite").read())
with tarfile.open(root / "bergamot.tgz") as archive:
    for name in ["translator-worker.js", "bergamot-translator-worker.js", "bergamot-translator-worker.wasm"]:
        save(root / "runtime-assets" / "translation" / name, archive.extractfile("package/worker/" + name).read())

