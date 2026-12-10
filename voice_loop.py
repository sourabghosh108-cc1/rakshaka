from pathlib import Path
import subprocess
import sys
import time
import soundfile as sf
import numpy as np
import sherpa_onnx
from scipy.signal import resample_poly
from piper_phonemize import phonemize_espeak

ROOT = Path(__file__).resolve().parent
MODEL_PATH = ROOT / "models" / "RakshakaAI-1B.litertlm"
LITERT = Path.home() / "AppData" / "Local" / "Python" / "pythoncore-3.14-64" / "Scripts" / "litert-lm.exe"

STT_DIR = ROOT / "stt-lab" / "sherpa-onnx-whisper-tiny"
TTS_DIR = ROOT / "tts-lab" / "indian-english"
TTS_MODEL = TTS_DIR / "en_IN-dataset=spicor-english-base=ljspeech-epochs=1089.onnx"
OUTPUT_DIR = ROOT / "voice-loop-output"

STT_ENCODER = STT_DIR / "tiny-encoder.int8.onnx"
STT_DECODER = STT_DIR / "tiny-decoder.int8.onnx"
STT_TOKENS = STT_DIR / "tiny-tokens.txt"

# Keep the existing Piper token file. Select the available file.
TOKEN_CANDIDATES = [
    TTS_DIR / "tokens.txt",
    TTS_DIR / "piper-tokens.txt",
    TTS_DIR / "en_IN-tokens.txt",
]
TTS_TOKENS = next((p for p in TOKEN_CANDIDATES if p.exists()), None)

OPENING = (
    "Hello. This is Rakshaka, an automated emergency assistance system. "
    "An emergency alert has been activated. I am calling on behalf of a "
    "person who may be unable to communicate. I will provide their "
    "verified information as it becomes available."
)

EMERGENCY_CONTEXT = """
This is a recorded audio simulation.
Person's name: UNKNOWN.
Verified location: UNKNOWN.
Emergency type: UNKNOWN.
Known injuries: UNKNOWN.
Other verified information: NONE.
No information has been confirmed by the person.
Never claim that the person reported, stated, indicated, or confirmed
anything that is marked UNKNOWN.
Never invent facts, locations, injuries, names, emergency numbers, or events.
If information is unknown, explicitly say it is not yet known.
You are Rakshaka, an automated emergency assistance system speaking to an
emergency operator. Be calm, concise, professional, and truthful.
"""

def check_files():
    required = [
        MODEL_PATH, LITERT, STT_ENCODER, STT_DECODER,
        STT_TOKENS, TTS_MODEL
    ]
    missing = [str(p) for p in required if not p.exists()]
    if missing:
        print("\nMissing required files:")
        for item in missing:
            print(" -", item)
        sys.exit(1)

    if TTS_TOKENS is None:
        print("\nNo existing Piper tokens file found in:", TTS_DIR)
        print("The script will not generate or modify model files.")
        sys.exit(1)

def load_stt():
    print("Loading Whisper STT...")
    return sherpa_onnx.OfflineRecognizer.from_whisper(
        encoder=str(STT_ENCODER),
        decoder=str(STT_DECODER),
        tokens=str(STT_TOKENS),
        language="en",
        task="transcribe",
        num_threads=2,
        provider="cpu",
    )

def load_tts():
    print("Loading Piper TTS...")
    config = sherpa_onnx.OfflineTtsConfig(
        model=sherpa_onnx.OfflineTtsModelConfig(
            vits=sherpa_onnx.OfflineTtsVitsModelConfig(
                model=str(TTS_MODEL),
                tokens=str(TTS_TOKENS),
                noise_scale=0.667,
                noise_scale_w=0.8,
                length_scale=1.0,
            ),
            num_threads=2,
            debug=False,
            provider="cpu",
        )
    )
    return sherpa_onnx.OfflineTts(config)

def speak(tts, text, filename):
    phonemes = phonemize_espeak(text, tts.lang or "en-us")
    generation = sherpa_onnx.GenerationConfig()
    generation.sid = 0
    generation.speed = 0.95
    generation.phoneme_codepoints = [
        [ord(c) for c in sentence] for sentence in phonemes
    ]
    audio = tts.generate("", generation)
    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)
    output = OUTPUT_DIR / filename
    sf.write(str(output), audio.samples, audio.sample_rate)
    print("\nPlaying Rakshaka response...")
    subprocess.run(["cmd", "/c", "start", "", str(output)], check=False)
    return output

def transcribe(recognizer, wav_path):
    audio, sample_rate = sf.read(
        str(wav_path), dtype="float32", always_2d=True
    )
    audio = audio.mean(axis=1)
    if sample_rate != 16000:
        audio = resample_poly(audio, 16000, sample_rate).astype(np.float32)

    stream = recognizer.create_stream()
    stream.accept_waveform(16000, audio)
    recognizer.decode_stream(stream)
    return stream.result.text.strip()

def is_request_for_unknown_facts(text):
    t = text.lower()
    triggers = (
        "where are you", "what is your location", "what's your location",
        "what happened", "what is the emergency", "what's the emergency",
        "what is wrong", "what's wrong", "what injuries",
        "is anyone injured", "who is the person", "what is their name",
        "what's their name", "can you tell me the address",
        "where is the person", "what is the address",
    )
    return any(phrase in t for phrase in triggers)

def ask_gemma(operator_text, history):
    prompt = f"""You are Rakshaka, an automated emergency assistance system.

{EMERGENCY_CONTEXT}

Operator said: {operator_text}

Conversation:
{chr(10).join(history[-6:])}

Respond directly to the operator.
Do not claim unknown information was reported or confirmed.
Do not invent facts. Keep the response concise.
Rakshaka:"""

    result = subprocess.run(
        [str(LITERT), "run", str(MODEL_PATH), "--prompt=" + prompt],
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
        timeout=180,
    )
    if result.returncode != 0:
        raise RuntimeError(result.stderr.strip() or "Gemma execution failed.")

    answer = result.stdout.strip()
    if "Rakshaka:" in answer:
        answer = answer.rsplit("Rakshaka:", 1)[-1].strip()
    return answer or (
        "I cannot provide a reliable response at the moment. "
        "The available emergency information remains unconfirmed."
    )

def main():
    check_files()
    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)

    recognizer = load_stt()
    tts = load_tts()

    print("\nRakshaka voice loop ready.")
    speak(tts, OPENING, "rakshaka_opening.wav")

    history = [
        "Rakshaka: " + OPENING
    ]

    while True:
        print("\n" + "-" * 50)
        wav_path = input("Operator WAV file path (or EXIT): ").strip().strip('"')

        if wav_path.lower() in ("exit", "quit", "q"):
            break

        if not Path(wav_path).is_file():
            print("Audio file not found.")
            continue

        try:
            operator_text = transcribe(recognizer, wav_path)
            if not operator_text:
                print("No speech recognized.")
                continue

            print("\nOPERATOR:")
            print(operator_text)

            if is_request_for_unknown_facts(operator_text):
                response = (
                    "I do not have confirmed information about the person's "
                    "name, location, emergency type, or injuries yet. "
                    "I will share verified details as soon as they become available."
                )
            else:
                response = ask_gemma(operator_text, history)

            print("\nRAKSHAKA:")
            print(response)

            history.append("Operator: " + operator_text)
            history.append("Rakshaka: " + response)

            speak(tts, response, "rakshaka_response.wav")

        except Exception as error:
            print("\nERROR:", error)

    print("\nRakshaka voice loop stopped.")

if __name__ == "__main__":
    main()
