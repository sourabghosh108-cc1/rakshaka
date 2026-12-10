package com.rakshaka.app.ai;

/**
 * Contract for local Gemma 3 1B inference (Milestone 10).
 * Strictly separated from EmergencyController safety-critical control logic.
 */
public interface EmergencyAiEngine {
    AiRuntimeStatus getStatus();
    String getExpectedModelFilename();
    String generateOperatorResponse(String operatorUtterance, VerifiedEmergencyBriefing briefing);
}
