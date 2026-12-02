# MINECLEAN

Native Android app (Kotlin, Jetpack Compose, Material 3) that removes the Minecraft Bedrock Mobile
touch controls (movement D-pad, Shift, Jump) from gameplay recordings. 100 % on-device.

## Build
Requirements: JDK 17, Android SDK 34 (`ANDROID_HOME`), internet for first Gradle sync.
```
gradle wrapper --gradle-version 8.7      # once, generates gradlew
./gradlew assembleDebug                  # app/build/outputs/apk/debug/app-debug.apk
```
Or open the folder in Android Studio (Koala+) and run. minSdk 29 (Android 10).

## Status (honest)
**This code was written without an Android SDK / Gradle / network available. It has NOT been compiled,
run or tested.** Expect to fix some compile errors on the first build. No APK is included.

## Architecture
- `detection/` temporal-stability analysis (24 sampled frames, per-pixel std-dev, connected components,
  size/aspect/fill checks, D-pad cross-shape check), prior layout fallback measured on a 1612x720 recording.
- `tracking/` per-control template tracker (gradient template from the temporal mean image), dead-band
  and smoothing so masks do not flicker; holds position when the match is weak.
- `inpainting/` OpenCV Telea inpainting on small crops around the exact control cells (D-pad corners
  are left alone); works on planar YUV so unmasked pixels stay bit-exact.
- `export/` MediaExtractor -> MediaCodec decode (YUV420 Image) -> inpaint -> MediaCodec H.264 encode ->
  MediaMuxer. Streaming, constant memory, cancelable, foreground service, audio copied untouched.
- `ui/` Compose screens; icons are Lucide-geometry VectorDrawables, icon-only buttons with tooltips and
  content descriptions.

## Deviations from the brief
- **FFmpeg is not used.** FFmpegKit was retired and its binaries pulled; Android's MediaCodec gives
  hardware decode/encode with no extra native dependency. Same job, fewer risks.
- Detection uses temporal statistics + shape checks rather than template images (no game assets bundled).

## Known limits
- Reconstruction is per-frame Telea inpainting: smooth, not pixel-art-exact on busy textures. It does
  not yet use neighbouring frames for pixel content (only for tracking). Largest remaining quality gain.
- H.264/HEVC 8-bit SDR only; odd frame sizes rejected; output is H.264 MP4.
- Detection needs some camera movement in the video; static shots fall back to the default layout
  (shown as "default layout" in the editor - adjust manually).
- Variable-frame-rate sources keep their timestamps; FPS cap drops frames by timestamp.
