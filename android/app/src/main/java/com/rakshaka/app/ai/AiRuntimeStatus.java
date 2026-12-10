package com.rakshaka.app.ai;

/**
 * Runtime availability states for the local Gemma 3 1B model (RakshakaAI-1B.litertlm).
 */
public enum AiRuntimeStatus {
    NOT_INTEGRATED("Desktop model present; Android runtime not yet integrated"),
    MODEL_MISSING("Model file not deployed on device"),
    INITIALIZING("Initializing local AI runtime"),
    READY("Local AI ready (offline)"),
    ERROR("AI runtime error (SOS remains functional)");

    private final String label;

    AiRuntimeStatus(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }
}
