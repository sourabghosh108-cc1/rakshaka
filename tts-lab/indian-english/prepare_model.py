import json
import onnx
import sys
from pathlib import Path

model_path = Path(sys.argv[1])
config_path = Path(sys.argv[2])

config = json.loads(config_path.read_text(encoding="utf-8"))

tokens_path = model_path.parent / "tokens.txt"
with tokens_path.open("w", encoding="utf-8") as f:
    for token, ids in config["phoneme_id_map"].items():
        f.write(f"{token} {ids[0]}\n")

model = onnx.load(str(model_path))

metadata = {
    "model_type": "vits",
    "comment": "piper",
    "language": config["espeak"]["voice"],
    "voice": config["espeak"]["voice"],
    "has_espeak": "1",
    "n_speakers": str(config["num_speakers"]),
    "sample_rate": str(config["audio"]["sample_rate"]),
}

existing = {item.key: item for item in model.metadata_props}
for key, value in metadata.items():
    if key in existing:
        existing[key].value = value
    else:
        item = model.metadata_props.add()
        item.key = key
        item.value = value

onnx.save(model, str(model_path))

print("Piper model metadata prepared.")
print("Language:", metadata["language"])
print("Sample rate:", metadata["sample_rate"])
print("Tokens:", tokens_path)
