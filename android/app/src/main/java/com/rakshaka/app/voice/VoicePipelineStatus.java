package com.rakshaka.app.voice;

/**
 * Status of offline STT (Whisper Tiny INT8) and TTS (Piper en_IN) pipelines.
 */
public enum VoicePipelineStatus {
    NOT_INTEGRATED("Desktop sherpa-onnx assets preserved; Android AAR pending"),
    ASSETS_MISSING("Voice model assets not packaged"),
    READY("Offline STT & TTS ready"),
    LISTENING("Listening"),
    SPEAKING("Speaking");

    private final String label;

    VoicePipelineStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
