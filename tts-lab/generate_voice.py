import sys
import time
from pathlib import Path

import sherpa_onnx
import soundfile as sf
from piper_phonemize import phonemize_espeak

root = Path(__file__).resolve().parent
model_dir = root / "indian-english"
output_dir = root / "output"

models = list(model_dir.glob("*.onnx"))
if not models:
    raise FileNotFoundError("Piper ONNX model not found")

model = models[0]
tokens = model_dir / "tokens.txt"

config = sherpa_onnx.OfflineTtsConfig(
    model=sherpa_onnx.OfflineTtsModelConfig(
        vits=sherpa_onnx.OfflineTtsVitsModelConfig(
            model=str(model),
            tokens=str(tokens),
            noise_scale=0.667,
            noise_scale_w=0.8,
            length_scale=1.0,
        ),
        num_threads=2,
        debug=False,
        provider="cpu",
    )
)

if not config.validate():
    raise RuntimeError("Invalid sherpa-onnx TTS configuration")

tts = sherpa_onnx.OfflineTts(config)

text = (
    "Hello. This is Rakshaka, an automated emergency assistance system. "
    "I am calling on behalf of a person who may be unable to communicate. "
    "An emergency alert has been activated."
)

language = tts.lang or "en-us"
phoneme_sentences = phonemize_espeak(text, language)

generation = sherpa_onnx.GenerationConfig()
generation.sid = 0
generation.speed = 0.95
generation.phoneme_codepoints = [
    [ord(character) for character in sentence]
    for sentence in phoneme_sentences
]

start = time.perf_counter()
audio = tts.generate("", generation)
elapsed = time.perf_counter() - start

if len(audio.samples) == 0:
    raise RuntimeError("TTS generated empty audio")

output = output_dir / "rakshaka_voice_test.wav"
sf.write(str(output), audio.samples, audio.sample_rate)

duration = len(audio.samples) / audio.sample_rate

print("\nRAKSHAKA TTS SUCCESS")
print("Voice language:", language)
print("Audio file:", output)
print("Sample rate:", audio.sample_rate)
print("Audio duration:", round(duration, 2), "seconds")
print("Generation time:", round(elapsed, 2), "seconds")
