import sys
from pathlib import Path

import numpy as np
import soundfile as sf
from scipy.signal import resample_poly
import sherpa_onnx

ROOT = Path(__file__).resolve().parent / "sherpa-onnx-whisper-tiny"

wav_path = Path(sys.argv[1]) if len(sys.argv) > 1 else None
if wav_path is None or not wav_path.is_file():
    raise SystemExit("Usage: python recognize.py path_to_audio.wav")

recognizer = sherpa_onnx.OfflineRecognizer.from_whisper(
    encoder=str(ROOT / "tiny-encoder.int8.onnx"),
    decoder=str(ROOT / "tiny-decoder.int8.onnx"),
    tokens=str(ROOT / "tiny-tokens.txt"),
    language="en",
    task="transcribe",
    num_threads=2,
    provider="cpu",
)

audio, sample_rate = sf.read(
    str(wav_path), dtype="float32", always_2d=True
)
audio = audio.mean(axis=1)

if sample_rate != 16000:
    audio = resample_poly(audio, 16000, sample_rate).astype(np.float32)

stream = recognizer.create_stream()
stream.accept_waveform(16000, audio)
recognizer.decode_stream(stream)

print("\nRECOGNIZED SPEECH:")
print(stream.result.text)
