package com.rakshaka.app.ai;

import android.content.Context;

import com.google.ai.edge.litertlm.Backend;
import com.google.ai.edge.litertlm.Content;
import com.google.ai.edge.litertlm.Contents;
import com.google.ai.edge.litertlm.Conversation;
import com.google.ai.edge.litertlm.ConversationConfig;
import com.google.ai.edge.litertlm.Engine;
import com.google.ai.edge.litertlm.EngineConfig;
import com.google.ai.edge.litertlm.Message;
import com.rakshaka.app.storage.LocalEventStore;

import java.io.File;
import java.util.Collections;
import java.util.Locale;

/**
 * Integrates the local Gemma 3 1B LiteRT-LM model (RakshakaAI-1B.litertlm)
 * using Google's official Android LiteRT-LM 0.20.1 runtime.
 * Never fabricates unknown facts or controls safety-critical actions.
 */
public final class RakshakaAiManager implements EmergencyAiEngine {
    private final Context context;
    private final ModelAssetResolver resolver;
    private final LocalEventStore eventStore;

    private volatile AiRuntimeStatus status = AiRuntimeStatus.MODEL_MISSING;
    private volatile String statusDetail = "Checking model file...";
    private volatile Engine engine;
    private volatile Conversation activeConversation;

    public RakshakaAiManager(Context context, ModelAssetResolver resolver, LocalEventStore eventStore) {
        this.context = context.getApplicationContext();
        this.resolver = resolver;
        this.eventStore = eventStore;
        refreshAvailability();
    }

    public void refreshAvailability() {
        if (engine != null && engine.isInitialized()) {
            status = AiRuntimeStatus.READY;
            statusDetail = "RakshakaAI-1B.litertlm loaded (LiteRT-LM 0.19.1 CPU)";
            return;
        }
        File modelFile = resolver.resolveModelFile(ModelAssetResolver.MODEL_GEMMA_LITERTLM);
        if (modelFile.exists() && modelFile.length() > 0) {
            status = AiRuntimeStatus.INITIALIZING;
            statusDetail = "Model file detected (" + (modelFile.length() / (1024 * 1024))
                    + " MB) at " + modelFile.getAbsolutePath();
        } else {
            status = AiRuntimeStatus.MODEL_MISSING;
            statusDetail = "Place RakshakaAI-1B.litertlm in " + resolver.getExternalModelsDir().getAbsolutePath();
        }
    }

    public synchronized boolean initializeIfAvailable() {
        if (engine != null && engine.isInitialized()) {
            status = AiRuntimeStatus.READY;
            return true;
        }
        File modelFile = resolver.resolveModelFile(ModelAssetResolver.MODEL_GEMMA_LITERTLM);
        if (!modelFile.exists() || modelFile.length() == 0) {
            status = AiRuntimeStatus.MODEL_MISSING;
            statusDetail = "Model missing at " + modelFile.getAbsolutePath();
            return false;
        }
        try {
            status = AiRuntimeStatus.INITIALIZING;
            EngineConfig config = new EngineConfig(
                    modelFile.getAbsolutePath(),
                    new Backend.CPU()
            );
            Engine newEngine = new Engine(config);
            newEngine.initialize();
            this.engine = newEngine;
            this.status = AiRuntimeStatus.READY;
            this.statusDetail = "RakshakaAI-1B.litertlm initialized via LiteRT-LM 0.19.1";
            eventStore.appendAuditLog("AI", statusDetail);
            return true;
        } catch (Throwable t) {
            this.status = AiRuntimeStatus.ERROR;
            this.statusDetail = "LiteRT-LM init failed: " + t.getMessage();
            eventStore.appendAuditLog("AI_ERR", statusDetail);
            return false;
        }
    }

    public synchronized void startEmergencyConversation(VerifiedEmergencyBriefing briefing) {
        if (!initializeIfAvailable() || engine == null) {
            return;
        }
        try {
            closeActiveConversation();
            String systemPrompt = buildSystemContext(briefing);
            ConversationConfig convConfig = new ConversationConfig(
                    Contents.Companion.of(systemPrompt)
            );
            activeConversation = engine.createConversation(convConfig);
        } catch (Throwable t) {
            eventStore.appendAuditLog("AI_ERR", "Conversation start failed: " + t.getMessage());
        }
    }

    @Override
    public AiRuntimeStatus getStatus() {
        return status;
    }

    public String getStatusDetail() {
        return statusDetail;
    }

    @Override
    public String getExpectedModelFilename() {
        return ModelAssetResolver.MODEL_GEMMA_LITERTLM;
    }

    @Override
    public synchronized String generateOperatorResponse(String operatorUtterance, VerifiedEmergencyBriefing briefing) {
        if (operatorUtterance == null || operatorUtterance.trim().isEmpty()) {
            return buildVerifiedFactsSpokenSummary(briefing);
        }

        // Guardrails matching voice_loop.py so unknown facts are never invented
        if (isRequestForUnknownFacts(operatorUtterance) && "UNKNOWN".equals(briefing.getVerifiedLocationSummary())) {
            return "I do not have confirmed GPS coordinates or injury details yet. "
                    + "I will share verified information as soon as it becomes available.";
        }

        if (status != AiRuntimeStatus.READY || activeConversation == null) {
            // Deterministic factual fallback when model file isn't deployed on device
            return buildVerifiedFactsSpokenSummary(briefing);
        }

        try {
            String prompt = "Verified Facts:\n" + buildFactsBlock(briefing)
                    + "\n\nOperator said: " + operatorUtterance
                    + "\nRespond concisely, calmly, and factually without inventing any details.";
            Message reply = activeConversation.sendMessage(
                    prompt,
                    Collections.emptyMap(),
                    null, null, null, null, null, null
            );
            String text = extractMessageText(reply);
            return text.isEmpty() ? buildVerifiedFactsSpokenSummary(briefing) : text;
        } catch (Throwable t) {
            eventStore.appendAuditLog("AI_ERR", "Inference failed: " + t.getMessage());
            return buildVerifiedFactsSpokenSummary(briefing);
        }
    }

    public synchronized void closeActiveConversation() {
        if (activeConversation != null) {
            try {
                activeConversation.close();
            } catch (Exception ignored) {
            }
            activeConversation = null;
        }
    }

    public synchronized void shutdown() {
        closeActiveConversation();
        if (engine != null) {
            try {
                engine.close();
            } catch (Exception ignored) {
            }
            engine = null;
        }
        refreshAvailability();
    }

    public static String buildVerifiedFactsSpokenSummary(VerifiedEmergencyBriefing briefing) {
        if (briefing == null || briefing.getVerifiedLocationSummary().startsWith("UNKNOWN")) {
            return VerifiedEmergencyBriefing.STANDARD_OPENING_STATEMENT
                    + " Current GPS coordinates are not yet confirmed.";
        }
        return VerifiedEmergencyBriefing.STANDARD_OPENING_STATEMENT
                + " Verified GPS location is " + briefing.getVerifiedLocationSummary() + ".";
    }

    private String buildSystemContext(VerifiedEmergencyBriefing briefing) {
        return "You are Rakshaka, an automated emergency assistance system speaking with a "
                + "warm, composed, concise Indian English presentation on behalf of a woman who "
                + "may be unable to speak.\n"
                + buildFactsBlock(briefing) + "\n"
                + "Never claim that the person reported or confirmed anything marked UNKNOWN.\n"
                + "Never invent facts, locations, injuries, names, or emergency numbers.";
    }

    private String buildFactsBlock(VerifiedEmergencyBriefing briefing) {
        return "Person's name: " + briefing.getPersonName() + "\n"
                + "Verified location: " + briefing.getVerifiedLocationSummary() + "\n"
                + "Emergency type: " + briefing.getEmergencyType() + "\n"
                + "Known injuries: " + briefing.getKnownInjuries();
    }

    private boolean isRequestForUnknownFacts(String text) {
        String t = text.toLowerCase(Locale.US);
        String[] triggers = {
                "where are you", "what is your location", "what happened",
                "what is the emergency", "what injuries", "is anyone injured",
                "who is the person", "what is their name", "what is the address"
        };
        for (String trigger : triggers) {
            if (t.contains(trigger)) {
                return true;
            }
        }
        return false;
    }

    private String extractMessageText(Message msg) {
        if (msg == null || msg.getContents() == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Content c : msg.getContents().getContents()) {
            if (c instanceof Content.Text) {
                sb.append(((Content.Text) c).getText());
            }
        }
        return sb.toString().trim();
    }
}
