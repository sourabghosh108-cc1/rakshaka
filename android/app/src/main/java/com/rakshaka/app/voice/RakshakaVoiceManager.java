package com.rakshaka.app.voice;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Build;
import android.speech.tts.TextToSpeech;

import androidx.core.content.ContextCompat;

import com.k2fsa.sherpa.onnx.FeatureConfig;
import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.OfflineModelConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizer;
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig;
import com.k2fsa.sherpa.onnx.OfflineRecognizerResult;
import com.k2fsa.sherpa.onnx.OfflineStream;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig;
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig;
import com.rakshaka.app.ai.ModelAssetResolver;
import com.rakshaka.app.ai.RakshakaAiManager;
import com.rakshaka.app.ai.VerifiedEmergencyBriefing;
import com.rakshaka.app.core.AppExecutors;
import com.rakshaka.app.storage.LocalEventStore;

import java.io.File;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Integrated offline voice pipeline using:
 * - sherpa-onnx Whisper Tiny INT8 for STT (live 16kHz AudioRecord capture)
 * - sherpa-onnx Piper en_IN (spicor-english) for Indian English TTS
 * - Android built-in offline en-IN TextToSpeech fallback only when Piper ONNX file is not yet pushed
 */
public final class RakshakaVoiceManager implements SpeechRecognizerEngine, TextToSpeechEngine {
    private static final int STT_SAMPLE_RATE = 16000;

    private final Context context;
    private final ModelAssetResolver resolver;
    private final RakshakaAiManager aiManager;
    private final LocalEventStore eventStore;
    private final AppExecutors executors;

    private volatile VoicePipelineStatus sttStatus = VoicePipelineStatus.ASSETS_MISSING;
    private volatile VoicePipelineStatus ttsStatus = VoicePipelineStatus.ASSETS_MISSING;

    private volatile OfflineRecognizer whisperRecognizer;
    private volatile OfflineTts piperTts;
    private volatile TextToSpeech androidFallbackTts;
    private volatile boolean androidTtsReady = false;
    private final AtomicBoolean loopRunning = new AtomicBoolean(false);
    private volatile AudioTrack activeAudioTrack;
    private volatile AudioRecord activeAudioRecord;

    public interface BriefingSupplier {
        VerifiedEmergencyBriefing getCurrentBriefing();
    }

    public RakshakaVoiceManager(Context context, ModelAssetResolver resolver,
                                RakshakaAiManager aiManager, LocalEventStore eventStore,
                                AppExecutors executors) {
        this.context = context.getApplicationContext();
        this.resolver = resolver;
        this.aiManager = aiManager;
        this.eventStore = eventStore;
        this.executors = executors;

        resolver.ensureBundledVoiceConfigsExtracted();
        initAndroidFallbackTts();
        refreshAvailability();
    }

    private void initAndroidFallbackTts() {
        try {
            androidFallbackTts = new TextToSpeech(context, status -> {
                if (status == TextToSpeech.SUCCESS && androidFallbackTts != null) {
                    int res = androidFallbackTts.setLanguage(new Locale("en", "IN"));
                    if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                        androidFallbackTts.setLanguage(Locale.ENGLISH);
                    }
                    androidFallbackTts.setSpeechRate(0.95f);
                    androidTtsReady = true;
                }
            });
        } catch (Exception ignored) {
        }
    }

    public void refreshAvailability() {
        File piperModel = resolver.resolveModelFile(ModelAssetResolver.MODEL_PIPER_ONNX);
        File piperTokens = new File(resolver.getVoiceConfigDir(), ModelAssetResolver.FILE_PIPER_TOKENS);
        File espeakDir = new File(resolver.getVoiceConfigDir(), "espeak-ng-data");
        if (piperTts != null) {
            ttsStatus = VoicePipelineStatus.READY;
        } else if (piperModel.exists() && piperTokens.exists() && espeakDir.exists()) {
            ttsStatus = VoicePipelineStatus.READY;
        } else {
            ttsStatus = VoicePipelineStatus.ASSETS_MISSING;
        }

        File enc = resolver.resolveModelFile(ModelAssetResolver.MODEL_WHISPER_ENCODER);
        File dec = resolver.resolveModelFile(ModelAssetResolver.MODEL_WHISPER_DECODER);
        File wTok = new File(resolver.getVoiceConfigDir(), ModelAssetResolver.FILE_WHISPER_TOKENS);
        if (whisperRecognizer != null || (enc.exists() && dec.exists() && wTok.exists())) {
            sttStatus = VoicePipelineStatus.READY;
        } else {
            sttStatus = VoicePipelineStatus.ASSETS_MISSING;
        }
    }

    public synchronized boolean initializeSherpaEnginesIfPresent() {
        boolean anyOk = false;
        if (piperTts == null) {
            File piperModel = resolver.resolveModelFile(ModelAssetResolver.MODEL_PIPER_ONNX);
            File piperTokens = new File(resolver.getVoiceConfigDir(), ModelAssetResolver.FILE_PIPER_TOKENS);
            File espeakDir = new File(resolver.getVoiceConfigDir(), "espeak-ng-data");
            if (piperModel.exists() && piperTokens.exists() && espeakDir.exists()) {
                try {
                    OfflineTtsVitsModelConfig vits = new OfflineTtsVitsModelConfig();
                    vits.setModel(piperModel.getAbsolutePath());
                    vits.setTokens(piperTokens.getAbsolutePath());
                    vits.setDataDir(espeakDir.getAbsolutePath());
                    vits.setNoiseScale(0.667f);
                    vits.setNoiseScaleW(0.8f);
                    vits.setLengthScale(1.0f);

                    OfflineTtsModelConfig modelCfg = new OfflineTtsModelConfig();
                    modelCfg.setVits(vits);
                    modelCfg.setNumThreads(2);
                    modelCfg.setProvider("cpu");

                    OfflineTtsConfig cfg = new OfflineTtsConfig();
                    cfg.setModel(modelCfg);

                    piperTts = new OfflineTts(null, cfg);
                    ttsStatus = VoicePipelineStatus.READY;
                    eventStore.appendAuditLog("VOICE_TTS", "Initialized sherpa-onnx Piper en_IN TTS");
                    anyOk = true;
                } catch (Throwable t) {
                    eventStore.appendAuditLog("VOICE_ERR", "Piper TTS init failed: " + t.getMessage());
                }
            }
        } else {
            anyOk = true;
        }

        if (whisperRecognizer == null) {
            File enc = resolver.resolveModelFile(ModelAssetResolver.MODEL_WHISPER_ENCODER);
            File dec = resolver.resolveModelFile(ModelAssetResolver.MODEL_WHISPER_DECODER);
            File wTok = new File(resolver.getVoiceConfigDir(), ModelAssetResolver.FILE_WHISPER_TOKENS);
            if (enc.exists() && dec.exists() && wTok.exists()) {
                try {
                    OfflineWhisperModelConfig whisper = new OfflineWhisperModelConfig();
                    whisper.setEncoder(enc.getAbsolutePath());
                    whisper.setDecoder(dec.getAbsolutePath());
                    whisper.setLanguage("en");
                    whisper.setTask("transcribe");

                    OfflineModelConfig modelCfg = new OfflineModelConfig();
                    modelCfg.setWhisper(whisper);
                    modelCfg.setTokens(wTok.getAbsolutePath());
                    modelCfg.setNumThreads(2);
                    modelCfg.setProvider("cpu");
                    modelCfg.setModelType("whisper");

                    FeatureConfig feat = new FeatureConfig();
                    feat.setSampleRate(STT_SAMPLE_RATE);
                    feat.setFeatureDim(80);

                    OfflineRecognizerConfig recCfg = new OfflineRecognizerConfig();
                    recCfg.setFeatConfig(feat);
                    recCfg.setModelConfig(modelCfg);

                    whisperRecognizer = new OfflineRecognizer(null, recCfg);
                    sttStatus = VoicePipelineStatus.READY;
                    eventStore.appendAuditLog("VOICE_STT", "Initialized sherpa-onnx Whisper Tiny INT8 STT");
                } catch (Throwable t) {
                    eventStore.appendAuditLog("VOICE_ERR", "Whisper STT init failed: " + t.getMessage());
                }
            }
        }
        return anyOk;
    }

    public void startEmergencyVoiceSession(BriefingSupplier briefingSupplier) {
        if (!loopRunning.compareAndSet(false, true)) {
            return;
        }
        executors.diskIo().execute(() -> {
            try {
                initializeSherpaEnginesIfPresent();
                VerifiedEmergencyBriefing initial = briefingSupplier.getCurrentBriefing();
                aiManager.startEmergencyConversation(initial);

                String opening = RakshakaAiManager.buildVerifiedFactsSpokenSummary(initial);
                speakBlocking(opening);

                boolean hasMicPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO)
                        == PackageManager.PERMISSION_GRANTED;

                while (loopRunning.get() && hasMicPerm && whisperRecognizer != null) {
                    String operatorUtterance = captureAndTranscribeUtterance();
                    if (!loopRunning.get()) {
                        break;
                    }
                    if (operatorUtterance != null && !operatorUtterance.trim().isEmpty()) {
                        eventStore.appendAuditLog("VOICE_OPERATOR", "Heard: " + operatorUtterance);
                        VerifiedEmergencyBriefing latest = briefingSupplier.getCurrentBriefing();
                        String aiReply = aiManager.generateOperatorResponse(operatorUtterance, latest);
                        eventStore.appendAuditLog("VOICE_AI", "Spoke: " + aiReply);
                        speakBlocking(aiReply);
                    }
                }
            } finally {
                loopRunning.set(false);
                refreshAvailability();
            }
        });
    }

    public void stopEmergencyVoiceSession() {
        loopRunning.set(false);
        if (activeAudioRecord != null) {
            try {
                activeAudioRecord.stop();
                activeAudioRecord.release();
            } catch (Exception ignored) {
            }
            activeAudioRecord = null;
        }
        if (activeAudioTrack != null) {
            try {
                activeAudioTrack.stop();
                activeAudioTrack.release();
            } catch (Exception ignored) {
            }
            activeAudioTrack = null;
        }
        if (androidFallbackTts != null) {
            try {
                androidFallbackTts.stop();
            } catch (Exception ignored) {
            }
        }
        aiManager.closeActiveConversation();
        refreshAvailability();
    }

    private void speakBlocking(String text) {
        if (text == null || text.trim().isEmpty() || !loopRunning.get()) {
            return;
        }
        ttsStatus = VoicePipelineStatus.SPEAKING;
        AudioManager am = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        if (am != null) {
            try {
                am.setSpeakerphoneOn(true);
            } catch (Exception ignored) {
            }
        }

        if (piperTts != null) {
            try {
                GeneratedAudio audio = piperTts.generate(text, 0, 0.95f);
                playFloatPcm(audio.getSamples(), audio.getSampleRate());
                return;
            } catch (Throwable t) {
                eventStore.appendAuditLog("VOICE_ERR", "Piper speak error: " + t.getMessage());
            }
        }

        if (androidFallbackTts != null && androidTtsReady) {
            androidFallbackTts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "rakshaka_utterance");
            // Estimate speech duration (~14 chars/sec) so mic doesn't immediately capture own TTS
            long waitMs = Math.min(20_000L, Math.max(2500L, text.length() * 75L));
            long end = System.currentTimeMillis() + waitMs;
            while (loopRunning.get() && System.currentTimeMillis() < end) {
                try {
                    Thread.sleep(250);
                } catch (InterruptedException ignored) {
                    break;
                }
            }
        }
    }

    private void playFloatPcm(float[] samples, int sampleRate) {
        if (samples == null || samples.length == 0 || sampleRate <= 0) {
            return;
        }
        short[] pcm16 = new short[samples.length];
        for (int i = 0; i < samples.length; i++) {
            float s = Math.max(-1f, Math.min(1f, samples[i]));
            pcm16[i] = (short) (s * 32767f);
        }
        int minBuf = AudioTrack.getMinBufferSize(
                sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
        int bufBytes = Math.max(minBuf, pcm16.length * 2);

        AudioTrack track = new AudioTrack.Builder()
                .setAudioAttributes(new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build())
                .setAudioFormat(new AudioFormat.Builder()
                        .setSampleRate(sampleRate)
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build())
                .setBufferSizeInBytes(bufBytes)
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build();
        activeAudioTrack = track;
        try {
            track.write(pcm16, 0, pcm16.length);
            track.play();
            long durationMs = (long) ((samples.length * 1000.0) / sampleRate) + 200L;
            long end = System.currentTimeMillis() + durationMs;
            while (loopRunning.get() && System.currentTimeMillis() < end) {
                Thread.sleep(150);
            }
        } catch (Exception ignored) {
        } finally {
            try {
                track.stop();
                track.release();
            } catch (Exception ignored) {
            }
            activeAudioTrack = null;
        }
    }

    @SuppressLint("MissingPermission")
    private String captureAndTranscribeUtterance() {
        sttStatus = VoicePipelineStatus.LISTENING;
        int minBuf = AudioRecord.getMinBufferSize(
                STT_SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        if (minBuf <= 0) {
            return "";
        }
        int secondsToRecord = 4;
        int totalSamples = STT_SAMPLE_RATE * secondsToRecord;
        short[] shortBuf = new short[totalSamples];

        AudioRecord recorder = new AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                STT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                Math.max(minBuf, STT_SAMPLE_RATE * 2)
        );
        if (recorder.getState() != AudioRecord.STATE_INITIALIZED) {
            recorder.release();
            return "";
        }
        activeAudioRecord = recorder;
        try {
            recorder.startRecording();
            int offset = 0;
            while (loopRunning.get() && offset < totalSamples) {
                int read = recorder.read(shortBuf, offset, Math.min(2048, totalSamples - offset));
                if (read <= 0) {
                    break;
                }
                offset += read;
            }
            if (!loopRunning.get() || offset == 0) {
                return "";
            }
            float[] floats = new float[offset];
            double energy = 0.0;
            for (int i = 0; i < offset; i++) {
                float v = shortBuf[i] / 32768f;
                floats[i] = v;
                energy += v * v;
            }
            double rms = Math.sqrt(energy / offset);
            if (rms < 0.008) {
                return "";
            }
            OfflineStream stream = whisperRecognizer.createStream();
            try {
                stream.acceptWaveform(floats, STT_SAMPLE_RATE);
                whisperRecognizer.decode(stream);
                OfflineRecognizerResult res = whisperRecognizer.getResult(stream);
                return res != null && res.getText() != null ? res.getText().trim() : "";
            } finally {
                stream.release();
            }
        } catch (Throwable t) {
            return "";
        } finally {
            try {
                recorder.stop();
                recorder.release();
            } catch (Exception ignored) {
            }
            activeAudioRecord = null;
        }
    }

    @Override
    public VoicePipelineStatus getStatus() {
        return sttStatus;
    }

    public VoicePipelineStatus getTtsStatus() {
        return ttsStatus;
    }

    @Override
    public boolean isOfflineReady() {
        return sttStatus == VoicePipelineStatus.READY || ttsStatus == VoicePipelineStatus.READY;
    }

    public boolean isAndroidFallbackTtsReady() {
        return androidTtsReady;
    }
}
