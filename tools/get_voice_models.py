"""Fetches the offline voice engine and models into models/ and checks every file.

Run from the project root:  python -I tools/get_voice_models.py
About 380 MB. The models/ folder is ignored by git; each item keeps its own licence.
"""
import hashlib
import os
import sys
import urllib.request

GITHUB = "https://github.com/k2-fsa/sherpa-onnx/releases/download"
HF = "https://huggingface.co/OpenVoiceOS/ai4bharat-indicconformer-{}-onnx/resolve/main/{}"

# (folder, file, address, bytes, checksum). "git:" is the blob id the model page lists for small files.
FILES = [
    ("engine", "sherpa-onnx-2.0.4.aar", f"{GITHUB}/v2.0.4/sherpa-onnx-2.0.4.aar", 58117176,
     "sha256:1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc"),
    ("download/te", "model.int8.onnx", HF.format("te", "model.int8.onnx"), 137677313,
     "sha256:d615acecbfcffca3fa04ed8bc62284ba30cf48f90f537d4d0040b1b0e75f0b1c"),
    ("download/te", "vocab.txt", HF.format("te", "vocab.txt"), 2706,
     "git:90ca045cc0e26c9e0733655699f5faa901c54dcc"),
    ("download/hi", "model.int8.onnx", HF.format("hi", "model.int8.onnx"), 137677313,
     "sha256:c2044177b6d44494fe40be755466845a4c7bd1b5a5d1f6a15b33b2b4ba6011cd"),
    ("download/hi", "vocab.txt", HF.format("hi", "vocab.txt"), 2700,
     "git:1789f08676a04d5a4f00452e11dbe9d9df4a8b0f"),
    ("download/en", "vosk-model-small-en-in-0.4-onnx-int8.zip",
     f"{GITHUB}/asr-models/vosk-model-small-en-in-0.4-onnx-int8.zip", 28356790,
     "sha256:64890d34b7872767d93fb2f25412ba8b4a2011a488182c104efc032eb5754988"),
    # The original build: the "-mobile" repackaging of this model aborts when run. The release publishes
    # no checksum for it, so this one was recorded from the first download.
    ("download/kws-original", "sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01.tar.bz2",
     f"{GITHUB}/kws-models/sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01.tar.bz2", 17626723,
     "sha256:f170013b4716e41b62b9bfd809687c207cef798ef9bc6534d524e17af9b6561a"),
]


def digest(path, expected):
    size = os.path.getsize(path)
    h = hashlib.sha1(f"blob {size}\0".encode()) if expected.startswith("git:") else hashlib.sha256()
    with open(path, "rb") as stream:
        for block in iter(lambda: stream.read(1 << 20), b""):
            h.update(block)
    return f"{'git' if expected.startswith('git:') else 'sha256'}:{h.hexdigest()}"


def main():
    root = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "models")
    failed = []
    for folder, name, url, size, expected in FILES:
        directory = os.path.join(root, *folder.split("/"))
        os.makedirs(directory, exist_ok=True)
        path = os.path.join(directory, name)
        if not (os.path.exists(path) and os.path.getsize(path) == size):
            print("fetching", folder, name, flush=True)
            urllib.request.urlretrieve(url, path + ".part")
            os.replace(path + ".part", path)
        actual = digest(path, expected)
        if os.path.getsize(path) != size:
            failed.append(f"{folder}/{name}: size {os.path.getsize(path)}, expected {size}")
        elif expected and actual != expected:
            failed.append(f"{folder}/{name}: checksum {actual}, expected {expected}")
        else:
            print("ok", folder, name, size, "checksum matches" if expected else actual)
    if failed:
        sys.exit("\n".join(failed))


if __name__ == "__main__":
    main()
