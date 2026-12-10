package com.rakshaka.app.voice;

/**
 * Contract for offline Indian English TTS (Milestone 10: Piper en_IN via sherpa-onnx).
 */
public interface TextToSpeechEngine {
    VoicePipelineStatus getStatus();
    boolean isOfflineReady();
}
