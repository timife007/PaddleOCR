# PaddleOCRStart

A sample Android app demonstrating on-device OCR (text detection + recognition)
with [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR) running on
[Paddle Lite](https://github.com/PaddlePaddle/Paddle-Lite).

The app uses the `ch_PP-OCRv2` model bundle, which handles both Chinese and
Latin script. All inference runs locally — no network calls.

---

## Requirements

- Android Studio Hedgehog (2023.1) or newer
- Android SDK with NDK **21.4.7075529** installed via SDK Manager
  (newer NDK versions break with this PaddleLite build — see [Why NDK 21.4](#why-ndk-214))
- CMake **3.22.1** (auto-installed with Android Studio)
- A 64-bit ARM device or emulator (the app targets `arm64-v8a` only)
- **macOS on Apple Silicon**: install Rosetta 2 first, since NDK 21's clang is x86_64-only:
  ```
  softwareupdate --install-rosetta --agree-to-license
  ```

---

## First build

The OpenCV Android SDK (~180 MB) is **not** committed to this repo. It is
downloaded on first build by a Gradle task. Just build normally:

```
./gradlew assembleDebug
```

You'll see `Downloading OpenCV 4.2.0…` in the output the first time, then
extraction. Subsequent builds skip if `third_party/OpenCV/sdk/native/jni/OpenCVConfig.cmake`
already exists.

---

## Project layout

```
PaddleOCRStart/
├── app/
│   └── src/main/
│       ├── cpp/                       Native source (OCR pipeline)
│       │   ├── CMakeLists.txt         Build recipe for libNative.so
│       │   ├── native.cpp             JNI bridge (3 entry points)
│       │   ├── ocr_ppredictor.cpp     OCR brain — DET → CLS → REC
│       │   ├── ppredictor.cpp         Paddle Lite wrapper
│       │   ├── ocr_db_post_process    DET → polygons
│       │   ├── ocr_crnn_process       REC input prep
│       │   ├── ocr_cls_process        CLS input prep
│       │   ├── ocr_clipper            Polygon library (vendored)
│       │   └── preprocess             ARM NEON normalization
│       │
│       ├── java/com/timife/paddleocr/
│       │   ├── MainActivity.kt        Smoke test UI
│       │   └── ocr/
│       │       ├── OCRPredictorNative.java   JNI declarations (Java)
│       │       ├── OcrResultModel.java       Raw native result (Java)
│       │       ├── OcrResult.kt              Public data class (Kotlin)
│       │       └── OcrEngine.kt              Public API (Kotlin)
│       │
│       ├── jniLibs/arm64-v8a/
│       │   └── libpaddle_light_api_shared.so   Paddle Lite engine
│       │
│       └── assets/
│           ├── models/ch_PP-OCRv2/    .nb model files (~12 MB)
│           ├── labels/                Character dictionary
│           └── images/test.jpg        Sample image for the smoke test
│
└── third_party/
    ├── PaddleLite/cxx/include/        Headers for Paddle Lite (committed)
    └── OpenCV/                        Downloaded at build time (gitignored)
```

---

## Public API

All app code should go through `OcrEngine`, never the JNI classes directly.

```kotlin
val engine = OcrEngine(applicationContext)
engine.init()                                  // ~1 sec, off main thread

val results: List<OcrResult> = engine.recognize(bitmap)
results.forEach {
    Log.d("OCR", "${it.text} (conf=${it.confidence})")
}

engine.close()                                  // releases native memory
```

### Threading

- `init()` and `recognize()` are **blocking** and **CPU-heavy** — always
  call from `Dispatchers.Default`.
- The native predictor is **not thread-safe**. Hold one `OcrEngine` per
  process and serialize calls.
- Hold `OcrEngine` for as long as you need OCR (e.g. an `Application`-scoped
  singleton). `init()` is the expensive part; subsequent `recognize()` calls
  reuse the loaded models.

### Lifecycle

Always call `close()` when done. The native predictor holds ~10 MB of
model weights on the C++ heap; Java's GC won't reclaim it.

---

## Why NDK 21.4

The prebuilt `libpaddle_light_api_shared.so` from PaddleLite v2.10 was
compiled with the older `gold` linker. NDK 23+ uses `lld`, which strictly
rejects local symbols (`_edata`, `_end`, `__bss_start`) in the global symbol
table — these exist in the PaddleLite `.so` due to the older toolchain.

NDK 21.4 still uses `gold` and accepts the binary. The version is pinned in
`app/build.gradle.kts`:

```kotlin
ndkVersion = "21.4.7075529"
```

If you ever upgrade PaddleLite to a version built with newer NDK, this
pin can be removed.

---

## Why arm64-v8a only

PaddleLite's prebuilt distribution ships only `arm64-v8a` for the Android
shared library. Building for other ABIs (`armeabi-v7a`, `x86`, `x86_64`)
would fail at link time. The ABI filter is set in `app/build.gradle.kts`:

```kotlin
ndk { abiFilters += "arm64-v8a" }
```

This matches Google Play's 64-bit requirement (in force since 2019), so
it's not a real coverage limitation — only ~1% of active devices are
affected.

For testing on emulators, use an `arm64` system image (works natively on
Apple Silicon Macs, slower via translation on Intel).

---

## Switching models

The current `ch_PP-OCRv2` bundle does Chinese + Latin. To swap:

1. Drop new `.nb` files into `app/src/main/assets/models/<your-bundle>/`.
   Filenames must be `det_db.nb`, `cls.nb`, `rec_crnn.nb`.
2. Drop the matching dictionary into `app/src/main/assets/labels/`.
3. Pass new paths to `OcrEngine.init(modelAssetDir, labelAssetPath)`.

PaddleOCR ships several bundles at
<https://github.com/PaddlePaddle/PaddleOCR/blob/main/docs/ppocr/model_list.md>:

- `en_PP-OCRv3` — English-only, smaller
- `multilingual_PP-OCRv3` — multi-language Latin
- `ch_PP-OCRv4` — newer Chinese, more accurate

The dictionary file **must** match the model — mismatched dictionaries
give garbled output (wrong character per index).

---

## Licenses

This sample app combines several open-source components. You must comply
with each license when redistributing.

| Component | License | Source |
|---|---|---|
| Paddle Lite (`libpaddle_light_api_shared.so`) | Apache 2.0 | <https://github.com/PaddlePaddle/Paddle-Lite> |
| OpenCV 4.2.0 | Apache 2.0 | <https://github.com/opencv/opencv> |
| PaddleOCR models (`ch_PP-OCRv2`) | Apache 2.0 | <https://github.com/PaddlePaddle/PaddleOCR> |
| Clipper polygon library | Boost Software License | <http://www.angusj.com/clipper2/> |
| OCR pipeline C++ code | Apache 2.0 (from PaddleOCR demo) | (this repo) |