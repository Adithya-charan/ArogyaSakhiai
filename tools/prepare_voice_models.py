"""Turns the downloads from get_voice_models.py into the files the app packages.

Run from the project root:  python -I tools/prepare_voice_models.py
Writes models/assets/voice/{te,hi,en,kws}. Uses only the standard library.
"""
import os
import shutil
import struct
import sys
import tarfile
import zipfile

ROOT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "models")
DOWNLOADS = os.path.join(ROOT, "download")
OUT = os.path.join(ROOT, "assets", "voice")

# What the sherpa-onnx NeMo CTC loader reads. Values are those of the AI4Bharat Conformer export:
# 256 symbols plus blank, 4x subsampling, per-feature normalisation.
NEMO_METADATA = {
    "vocab_size": "256",
    "subsampling_factor": "4",
    "normalize_type": "per_feature",
    "model_type": "EncDecHybridRNNTCTCBPEModel",
}

# The "-mobile" build of this model aborts inside its encoder (checked with onnxruntime on a PC and
# on Android), so only the original build is packaged.
KWS_FOLDER = "sherpa-onnx-kws-zipformer-gigaspeech-3.3M-2024-01-01"
KWS_FILES = {
    "encoder-epoch-12-avg-2-chunk-16-left-64.int8.onnx": "encoder.int8.onnx",
    "decoder-epoch-12-avg-2-chunk-16-left-64.onnx": "decoder.onnx",
    "joiner-epoch-12-avg-2-chunk-16-left-64.int8.onnx": "joiner.int8.onnx",
    "tokens.txt": "tokens.txt",
}
# Spellings of the wake phrase; the model was trained on English text.
WAKE_PHRASES = ["HEY VAANI", "HEY VANI", "HEY VAHNI"]

EN_FOLDER = "vosk-model-small-en-in-0.4-onnx-int8"
EN_PARTS = ("am/", "conf/", "ivector/", "graph/")


def varint(number):
    out = bytearray()
    while True:
        byte = number & 0x7F
        number >>= 7
        if number:
            out.append(byte | 0x80)
        else:
            out.append(byte)
            return bytes(out)


def field(number, payload):
    return varint(number << 3 | 2) + varint(len(payload)) + payload


def add_metadata(source, target, values):
    """Appends ModelProto.metadata_props (field 14); protobuf merges repeated fields."""
    shutil.copyfile(source, target)
    with open(target, "ab") as stream:
        for key, value in values.items():
            stream.write(field(14, field(1, key.encode()) + field(2, value.encode())))


def prepare_nemo(language):
    source = os.path.join(DOWNLOADS, language)
    target = os.path.join(OUT, language)
    os.makedirs(target, exist_ok=True)
    add_metadata(os.path.join(source, "model.int8.onnx"), os.path.join(target, "model.int8.onnx"), NEMO_METADATA)
    with open(os.path.join(source, "vocab.txt"), encoding="utf-8") as stream:
        lines = [line for line in stream.read().split("\n") if line.strip()]
    with open(os.path.join(target, "tokens.txt"), "w", encoding="utf-8", newline="\n") as stream:
        stream.write("\n".join(lines) + "\n")
    print(language, "symbols:", len(lines))


def safe_write(target_root, relative, data):
    path = os.path.normpath(os.path.join(target_root, relative))
    if not path.startswith(os.path.normpath(target_root) + os.sep):
        sys.exit("unsafe path in archive: " + relative)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as stream:
        stream.write(data)


def prepare_english():
    target = os.path.join(OUT, "en")
    archive = os.path.join(DOWNLOADS, "en", EN_FOLDER + ".zip")
    names = []
    with zipfile.ZipFile(archive) as source:
        for entry in source.infolist():
            relative = entry.filename[len(EN_FOLDER) + 1:]
            if not entry.is_dir() and relative.startswith(EN_PARTS):
                safe_write(target, relative, source.read(entry))
                names.append(relative)
        # A recording with a known transcript, for the device tests.
        safe_write(os.path.join(ROOT, "work", "test-audio"), "en_sample.wav",
                   source.read(f"{EN_FOLDER}/test_wavs/en.wav"))
    # The app copies these out of the APK before loading them, so it needs their names.
    safe_write(target, "files.list", ("\n".join(sorted(names)) + "\n").encode())
    print("en files:", len(names))


def read_pieces(path):
    """The pieces and scores of a SentencePiece unigram model."""
    data = open(path, "rb").read()

    def read_varint(position):
        shift = value = 0
        while True:
            byte = data[position]
            position += 1
            value |= (byte & 0x7F) << shift
            shift += 7
            if not byte & 0x80:
                return value, position

    def fields(start, end):
        position = start
        while position < end:
            tag, position = read_varint(position)
            wire = tag & 7
            if wire == 2:
                length, position = read_varint(position)
                yield tag >> 3, (position, position + length)
                position += length
            elif wire == 5:
                yield tag >> 3, data[position:position + 4]
                position += 4
            elif wire == 1:
                position += 8
            else:
                value, position = read_varint(position)
                yield tag >> 3, value

    pieces = {}
    for number, value in fields(0, len(data)):
        if number == 1:
            piece, score, kind = None, 0.0, 1
            for inner, content in fields(*value):
                if inner == 1:
                    piece = data[content[0]:content[1]].decode("utf-8")
                elif inner == 2:
                    score = struct.unpack("<f", content)[0]
                elif inner == 3:
                    kind = content
            if kind == 1:  # normal pieces only
                pieces[piece] = score
    return pieces


def tokenise(text, pieces):
    """Best-scoring split (Viterbi), as SentencePiece does for unigram models."""
    word = "▁" + text.replace(" ", "▁")
    best = [(0.0, [])] + [None] * len(word)
    for end in range(1, len(word) + 1):
        for start in range(end):
            piece = word[start:end]
            if best[start] is not None and piece in pieces:
                score = best[start][0] + pieces[piece]
                if best[end] is None or score > best[end][0]:
                    best[end] = (score, best[start][1] + [piece])
    if best[-1] is None:
        sys.exit("cannot spell " + text)
    return best[-1][1]


def prepare_wake_word():
    target = os.path.join(OUT, "kws")
    archive = os.path.join(DOWNLOADS, "kws-original", KWS_FOLDER + ".tar.bz2")
    if not os.path.exists(archive):
        # Without these files the app hides the wake-word switch.
        shutil.rmtree(target, ignore_errors=True)
        print("wake word: not prepared, " + os.path.basename(archive) + " is missing")
        return
    os.makedirs(target, exist_ok=True)
    with tarfile.open(archive) as source:
        def read(name):
            member = source.getmember(f"{KWS_FOLDER}/{name}")
            if not member.isfile():
                sys.exit("not a plain file: " + name)
            return source.extractfile(member).read()

        for name, short in KWS_FILES.items():
            safe_write(target, short, read(name))
        work = os.path.join(ROOT, "work", "kws")
        for name in ("bpe.model", "keywords.txt", "keywords_raw.txt", "test_wavs/0.wav",
                     "test_wavs/1.wav", "test_wavs/trans.txt", "test_wavs/test_keywords.txt"):
            safe_write(work, name, read(name))
    pieces = read_pieces(os.path.join(work, "bpe.model"))

    # Check this tokeniser against the examples shipped with the model before trusting it.
    raw = open(os.path.join(work, "keywords_raw.txt"), encoding="utf-8").read().split("\n")
    shipped = open(os.path.join(work, "keywords.txt"), encoding="utf-8").read().split("\n")
    checked = 0
    for phrase_line, token_line in zip(raw, shipped):
        words = [w for w in phrase_line.split() if w[0] not in ":#@"]
        tokens = [t for t in token_line.split() if t[0] not in ":#@"]
        if words and tokens:
            if tokenise(" ".join(words).upper(), pieces) != tokens:
                sys.exit(f"tokeniser disagrees with the model's own example: {phrase_line} -> {token_line}")
            checked += 1
    with open(os.path.join(target, "keywords.txt"), "w", encoding="utf-8", newline="\n") as stream:
        for phrase in WAKE_PHRASES:
            tokens = tokenise(phrase, pieces)
            stream.write(" ".join(tokens) + " @HEY_VAANI\n")
            # The word-start mark is not printable on a default Windows console.
            print("wake:", phrase, "->", " ".join(tokens).replace("\u2581", "_"))
    print("tokeniser matched", checked, "shipped examples")


def main():
    for language in ("te", "hi"):
        prepare_nemo(language)
    prepare_english()
    prepare_wake_word()


if __name__ == "__main__":
    main()
