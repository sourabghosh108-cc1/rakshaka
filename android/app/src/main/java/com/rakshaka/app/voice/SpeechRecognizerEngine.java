package com.rakshaka.app.voice;

/**
 * Contract for offline speech recognition (Milestone 10: Whisper Tiny INT8 via sherpa-onnx).
 */
public interface SpeechRecognizerEngine {
    VoicePipelineStatus getStatus();
    boolean isOfflineReady();
}
