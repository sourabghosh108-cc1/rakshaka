@echo off
setlocal
set ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe
set TARGET=/sdcard/Android/data/com.rakshaka.app/files/models

echo Checking connected ADB devices...
"%ADB%" devices

echo Creating target models directory on device...
"%ADB%" shell mkdir -p "%TARGET%"

echo Pushing RakshakaAI-1B.litertlm...
"%ADB%" push "C:\Users\ACER\Desktop\rakshaka\models\RakshakaAI-1B.litertlm" "%TARGET%/RakshakaAI-1B.litertlm"

echo Pushing Piper Indian English TTS model...
"%ADB%" push "C:\Users\ACER\Desktop\rakshaka\tts-lab\indian-english\en_IN-dataset=spicor-english-base=ljspeech-epochs=1089.onnx" "%TARGET%/en_IN-dataset=spicor-english-base=ljspeech-epochs=1089.onnx"

echo Pushing Whisper Tiny INT8 STT models...
"%ADB%" push "C:\Users\ACER\Desktop\rakshaka\stt-lab\sherpa-onnx-whisper-tiny\tiny-encoder.int8.onnx" "%TARGET%/tiny-encoder.int8.onnx"
"%ADB%" push "C:\Users\ACER\Desktop\rakshaka\stt-lab\sherpa-onnx-whisper-tiny\tiny-decoder.int8.onnx" "%TARGET%/tiny-decoder.int8.onnx"

echo Done! All existing Rakshaka AI and Voice models copied to Android device.
pause
