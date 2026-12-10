package com.rakshaka.app.ai;

import android.content.Context;
import android.content.res.AssetManager;
import android.net.Uri;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Resolves Rakshaka's existing Gemma 3 1B, Whisper Tiny INT8, and Piper en_IN model files
 * from app-external storage (/Android/data/com.rakshaka.app/files/models/), internal filesDir,
 * or APK assets without modifying desktop sources.
 */
public final class ModelAssetResolver {
    public static final String MODEL_GEMMA_LITERTLM = "RakshakaAI-1B.litertlm";
    public static final String MODEL_PIPER_ONNX = "en_IN-dataset=spicor-english-base=ljspeech-epochs=1089.onnx";
    public static final String MODEL_WHISPER_ENCODER = "tiny-encoder.int8.onnx";
    public static final String MODEL_WHISPER_DECODER = "tiny-decoder.int8.onnx";
    public static final String FILE_PIPER_TOKENS = "piper-tokens.txt";
    public static final String FILE_WHISPER_TOKENS = "whisper-tiny-tokens.txt";

    private final Context context;

    public ModelAssetResolver(Context context) {
        this.context = context.getApplicationContext();
    }

    public File getExternalModelsDir() {
        File ext = context.getExternalFilesDir("models");
        if (ext != null && !ext.exists()) {
            ext.mkdirs();
        }
        return ext != null ? ext : getInternalModelsDir();
    }

    public File getInternalModelsDir() {
        File dir = new File(context.getFilesDir(), "models");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    public File getVoiceConfigDir() {
        File dir = new File(context.getFilesDir(), "voice");
        if (!dir.exists()) {
            dir.mkdirs();
        }
        return dir;
    }

    public void ensureBundledVoiceConfigsExtracted() {
        File voiceDir = getVoiceConfigDir();
        File piperTokens = new File(voiceDir, FILE_PIPER_TOKENS);
        File whisperTokens = new File(voiceDir, FILE_WHISPER_TOKENS);
        File espeakDir = new File(voiceDir, "espeak-ng-data");

        try {
            if (!piperTokens.exists()) {
                copyAssetFile("voice/" + FILE_PIPER_TOKENS, piperTokens);
            }
            if (!whisperTokens.exists()) {
                copyAssetFile("voice/" + FILE_WHISPER_TOKENS, whisperTokens);
            }
            if (!espeakDir.exists() || espeakDir.list() == null || espeakDir.list().length == 0) {
                copyAssetDir("voice/espeak-ng-data", espeakDir);
            }
        } catch (IOException ignored) {
        }
    }

    public File resolveModelFile(String filename) {
        File ext = new File(getExternalModelsDir(), filename);
        if (ext.exists() && ext.length() > 0) {
            return ext;
        }
        File internal = new File(getInternalModelsDir(), filename);
        if (internal.exists() && internal.length() > 0) {
            return internal;
        }
        // Check if optionally bundled in assets/models/
        try (InputStream is = context.getAssets().open("models/" + filename)) {
            if (is != null) {
                copyStreamToFile(is, internal);
                if (internal.exists() && internal.length() > 0) {
                    return internal;
                }
            }
        } catch (IOException ignored) {
        }
        return ext;
    }

    public boolean importFromContentUri(Uri sourceUri, String targetFilename) throws IOException {
        File target = new File(getExternalModelsDir(), targetFilename);
        try (InputStream is = context.getContentResolver().openInputStream(sourceUri)) {
            if (is == null) {
                return false;
            }
            copyStreamToFile(is, target);
            return target.exists() && target.length() > 0;
        }
    }

    private void copyAssetDir(String assetPath, File targetDir) throws IOException {
        AssetManager am = context.getAssets();
        String[] children = am.list(assetPath);
        if (children == null || children.length == 0) {
            copyAssetFile(assetPath, targetDir);
            return;
        }
        if (!targetDir.exists()) {
            targetDir.mkdirs();
        }
        for (String child : children) {
            copyAssetDir(assetPath + "/" + child, new File(targetDir, child));
        }
    }

    private void copyAssetFile(String assetPath, File outFile) throws IOException {
        if (outFile.getParentFile() != null && !outFile.getParentFile().exists()) {
            outFile.getParentFile().mkdirs();
        }
        try (InputStream is = context.getAssets().open(assetPath)) {
            copyStreamToFile(is, outFile);
        }
    }

    private void copyStreamToFile(InputStream is, File outFile) throws IOException {
        File tmp = new File(outFile.getAbsolutePath() + ".tmp");
        try (OutputStream os = new FileOutputStream(tmp)) {
            byte[] buf = new byte[64 * 1024];
            int read;
            while ((read = is.read(buf)) != -1) {
                os.write(buf, 0, read);
            }
            os.flush();
        }
        if (outFile.exists()) {
            outFile.delete();
        }
        tmp.renameTo(outFile);
    }
}
