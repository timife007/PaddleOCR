# Prompt: Integrate PaddleOCR into an existing Android app

> Paste everything below this line into a fresh Claude Code session running in your **target company project's** working directory. Replace any `<<...>>` placeholders before pasting. The reference repo (`PaddleOCRStart`) must be readable by Claude — adjust the path if you're on a different machine.

---

## Goal

You are integrating **PaddleOCR** (on-device OCR via Paddle Lite + OpenCV) into the existing Android app rooted at the current working directory. This is a feature integration, **not** a from-scratch setup — there's already a working app here with its own UI, navigation, ViewModels, etc. Your job is to add an `OcrEngine` capability that any existing screen can call without touching the rest of the codebase.

## Reference implementation

A complete, working integration lives at:

```
<<PATH_TO_REFERENCE>> (e.g. /Users/me/StudioProjects/PaddleOCRStart)
```

Treat this as the source of truth. Every binary, every C++ file, every Kotlin file you need is there. Read-and-copy is the right pattern — do not try to derive code from scratch.

## What "done" looks like

A new caller anywhere in the app can write:

```kotlin
val engine = OcrEngine(applicationContext)
engine.init()
val results: List<OcrResult> = engine.recognize(bitmap)
engine.close()
```

…and get back a list of detected text regions with confidence scores and polygon coordinates. The build is reproducible (no manual setup beyond `./gradlew assembleDebug`), arm64-v8a only, and ProGuard-safe.

---

## Phase 0 — Pre-flight discovery (do this first, do not skip)

Before touching anything, inspect the target project and report back to the user:

1. **Read** `app/build.gradle` or `app/build.gradle.kts` and note:
   - DSL form: Groovy or Kotlin DSL?
   - `namespace` / `applicationId`
   - `compileSdk`, `minSdk`, `targetSdk`
   - Existing `externalNativeBuild` block? (means native code already present)
   - Existing `ndk { abiFilters }` block?
   - Existing `ndkVersion`?
   - Is `isMinifyEnabled = true` for any build type?
2. **Read** the root `build.gradle(.kts)` and `gradle/wrapper/gradle-wrapper.properties` to note AGP and Gradle versions.
3. **Check** `~/Library/Android/sdk/ndk/` (or equivalent) for installed NDK versions. Need NDK **21.4.7075529** specifically — see Phase 5 for why.
4. **Check** if the dev machine is Apple Silicon (`uname -m` returns `arm64`); if so, verify Rosetta 2 is installed (`ls /Library/Apple/usr/libexec/oah/libRosettaRuntime`).
5. **Check** for existing usage of OpenCV, Paddle Lite, JNI, or `jniLibs/` in the project. Conflicts are likely if any of these are already there.

After this discovery, **pause and report**:
- Compatibility concerns (AGP/Gradle version, conflicting native deps, minSdk mismatch)
- Decisions you need from the user (see "Decisions to flag" below)
- Any blocker that would prevent integration

Do not proceed past this gate without user confirmation.

---

## Decisions to surface to the user

### Decision 1: Where the OCR code goes
- **Option A** (default): same module as the rest of the app, under a sub-package like `<namespace>.ocr`. Simplest.
- **Option B**: a new Gradle `:ocr` library module. Cleaner but more setup.

Recommend A unless the project is already heavily multi-module. Confirm with user.

### Decision 2: Package name for the JNI bridge
The C++ side uses JNI function names mangled from the Java package, e.g. `Java_com_timife_paddleocr_ocr_OCRPredictorNative_init`. You **must** edit `cpp/native.cpp` to match the new package, e.g. `Java_<<TARGET_PACKAGE>>_OCRPredictorNative_init`. Confirm the target package with the user.

### Decision 3: minSdk
PaddleLite's prebuilt `.so` was built for API 23+. If the host project's minSdk is lower than 23, raise it or accept that OCR-using code paths will be `@RequiresApi(23)`-gated. Confirm direction with the user.

---

## Phase 1 — Vendor binaries (~5 commits, ~10 MB to repo)

All files in this phase come from `<<PATH_TO_REFERENCE>>`.

1. **Create folder structure** in the target project:
   ```
   app/src/main/cpp/
   app/src/main/jniLibs/arm64-v8a/
   app/src/main/assets/models/
   app/src/main/assets/labels/
   app/src/main/java/<<TARGET_PACKAGE_PATH>>/ocr/
   third_party/PaddleLite/cxx/include/
   ```

2. **Copy** these files verbatim:

   | From `<<PATH_TO_REFERENCE>>` | To target project |
   |---|---|
   | `third_party/PaddleLite/cxx/include/*.h` (7 headers) | `third_party/PaddleLite/cxx/include/` |
   | `app/src/main/jniLibs/arm64-v8a/libpaddle_light_api_shared.so` | `app/src/main/jniLibs/arm64-v8a/` |
   | `app/src/main/assets/models/ch_PP-OCRv2/{det_db.nb,cls.nb,rec_crnn.nb}` | `app/src/main/assets/models/ch_PP-OCRv2/` |
   | `app/src/main/assets/labels/ppocr_keys_v1.txt` | `app/src/main/assets/labels/` |

   **Do not copy** `libc++_shared.so` even if you see it — the NDK auto-packages it; vendoring our own copy causes a duplicate-files build error.

3. **Confirm** PaddleLite headers are in place:
   ```
   third_party/PaddleLite/cxx/include/paddle_api.h
   ```
   should exist.

---

## Phase 2 — Native code (cpp/)

1. **Copy** every file from `<<PATH_TO_REFERENCE>>/app/src/main/cpp/` to the target's `app/src/main/cpp/`. That's 22 files including `CMakeLists.txt`.

2. **Patch `cpp/native.cpp`**: rename the three JNI function names from `Java_com_timife_paddleocr_ocr_OCRPredictorNative_init/forward/release` to use the target project's package. For example, if the target package is `com.acme.app.ocr`:
   ```
   Java_com_timife_paddleocr_ocr_OCRPredictorNative_init  →  Java_com_acme_app_ocr_OCRPredictorNative_init
   ```
   (And the same for `_forward` and `_release`.) **Underscores in the function name come from package dots; double underscores represent literal underscores in package names.**

3. **Patch `cpp/CMakeLists.txt`**:
   - The `PROJECT_ROOT_DIR` calculation relies on the cpp/ folder being 4 levels deep from the project root. Verify and adjust if the target project has a different depth (e.g. multi-module structure where the cpp/ lives in `feature/ocr/src/main/cpp/`, you'd need `../../../../..`).
   - The `JNI_LIBS_DIR` path goes `../jniLibs/${ANDROID_ABI}` from cpp/. Verify this resolves to the target's actual jniLibs folder.

   No other changes are typically needed.

---

## Phase 3 — JVM glue

1. **Copy and re-package** these 4 files from `<<PATH_TO_REFERENCE>>/app/src/main/java/com/timife/paddleocr/ocr/`:
   - `OCRPredictorNative.java` — JNI bridge (Java)
   - `OcrResultModel.java` — raw native result POJO (Java)
   - `OcrResult.kt` — clean public data class (Kotlin)
   - `OcrEngine.kt` — public API (Kotlin)

   In each file, change the `package` declaration from `com.timife.paddleocr.ocr` to the target project's chosen package (e.g. `com.acme.app.ocr`).

2. **Verify** that `cpp/native.cpp` JNI function names match the new package. Mismatches manifest as `UnsatisfiedLinkError` at runtime, not at build time — easy to miss.

---

## Phase 4 — Build wiring

This is the most error-prone phase. Apply changes to `app/build.gradle(.kts)`:

1. **Add `ndkVersion`** (top-level inside `android { }`):
   ```kotlin
   ndkVersion = "21.4.7075529"
   ```

2. **Add CMake flags** inside `defaultConfig { }`:
   ```kotlin
   externalNativeBuild {
       cmake {
           cppFlags += "-std=c++11 -frtti -fexceptions -Wno-format"
           arguments += listOf(
               "-DANDROID_PLATFORM=android-<<TARGET_MIN_SDK_OR_24>>",
               "-DANDROID_STL=c++_shared",
               "-DANDROID_ARM_NEON=TRUE"
           )
       }
   }
   ```

3. **Add ABI filter** inside `defaultConfig { }`:
   ```kotlin
   ndk {
       abiFilters += "arm64-v8a"
   }
   ```
   **If the project already has other ABIs filtered**, intersect with arm64-v8a only — PaddleLite ships nothing else.

4. **Add CMake path** inside `android { }` (top-level, not defaultConfig):
   ```kotlin
   externalNativeBuild {
       cmake {
           path = file("src/main/cpp/CMakeLists.txt")
           version = "3.22.1"
       }
   }
   ```

5. **Add the OpenCV download task** at the bottom of the file (above or below `dependencies { }`). Adapt the variable types if the target uses Groovy DSL — the reference uses Kotlin DSL. The task's job: fetch OpenCV 4.2.0 Android SDK from GitHub releases on first build, extract to `third_party/OpenCV/`, skip if already present.

   **Kotlin DSL** (copy from `<<PATH_TO_REFERENCE>>/app/build.gradle.kts`, the block bracketed by the comment `// OpenCV vendoring`). Remember to add `import java.net.URL` at the top of `build.gradle.kts`.

   **Groovy DSL**: translate the same logic. Use `task downloadOpenCV { ... }` and `new java.net.URL(opencvUrl)` — Groovy auto-imports java.net.

6. **Update `.gitignore`**:
   ```
   /third_party/OpenCV/
   /third_party/.cache/
   ```

7. **Update ProGuard rules** in `app/proguard-rules.pro` (only matters if minify is enabled — but add anyway for safety):
   ```
   -keep class <<TARGET_PACKAGE>>.OCRPredictorNative { *; }
   -keep class <<TARGET_PACKAGE>>.OCRPredictorNative$* { *; }
   -keep class <<TARGET_PACKAGE>>.OcrResultModel { *; }
   -keepclasseswithmembernames class * { native <methods>; }
   ```

---

## Phase 5 — Build verification

Run a Gradle sync. Expect to fail at least once on the first try; do not be alarmed.

**If sync fails with**:
- `OpenCVConfig.cmake … not found` → the download task didn't run. Check `tasks.named("preBuild") { dependsOn(downloadOpenCV) }` is wired.
- `The imported target "opencv_java" references the file libopencv_java4.so but this file does not exist` → the OpenCV zip's prefix-stripping during extract didn't match. Check the zip layout (should have one top-level `OpenCV-android-sdk/` folder; `eachFile { relativePath = ... segments.drop(1) }` strips it).
- `CMake '3.22.1' was not found` → install via SDK Manager → SDK Tools.
- `Bad CPU type in executable` (when invoking NDK 21 clang) → Apple Silicon machine without Rosetta. Run `softwareupdate --install-rosetta --agree-to-license`.

After sync succeeds, do a real build:
```
./gradlew assembleDebug
```

**If build fails with**:
- `ld: error: found local symbol '_edata' in global part of symbol table` in `libpaddle_light_api_shared.so` → wrong NDK. The pin to **21.4.7075529** must take effect. Verify `ndkVersion` is set; verify the NDK is installed.
- `ninja: error: 'libpaddle_light_api_shared.so', needed by 'libNative.so', missing` → wrong ABI. Verify `abiFilters` contains `"arm64-v8a"`.
- `2 files found with path 'lib/arm64-v8a/libc++_shared.so'` → someone (you, or a vendored OpenCV/Paddle copy) put `libc++_shared.so` in `jniLibs/`. Delete that file; the NDK provides it automatically.

---

## Phase 6 — Smoke test

Before declaring done, prove the integration works end-to-end. Pick the lightest possible test path:

**If the target project has a test screen / dev menu**:
Add a button there that:
1. Loads any small JPG (from assets, gallery, or test fixtures).
2. Calls `OcrEngine.recognize(bitmap)` on `Dispatchers.Default`.
3. Logs the result count and first 3 strings to Logcat.

**If the target project has no easy test surface**:
Write a JVM unit test or an instrumentation test that does the same. Instrumentation test is preferred because OCR needs the actual JNI library loaded.

If results.size > 0 and at least one item has non-empty text and confidence > 0.5, the integration is working. Report timing — first inference is slower (kernel selection + cold cache); subsequent inferences should be ~200–800 ms on a modern phone.

---

## Critical gotchas (the things that bit during the reference build)

1. **JNI symbol name = package + class + method**. Renaming the package without updating `native.cpp` produces `UnsatisfiedLinkError` at first call, not at build/sync.
2. **NDK 21.4 specifically**, not 21.x or 22 or 23+. NDK 23+ uses lld linker that rejects PaddleLite's prebuilt `.so`. Pin the version.
3. **arm64-v8a only**. PaddleLite ships nothing else. Building for other ABIs fails at link time.
4. **Apple Silicon dev machines need Rosetta 2** for NDK 21's x86_64-only clang to run.
5. **Don't ship `libc++_shared.so` in `jniLibs/`**. The NDK auto-provides it when `ANDROID_STL=c++_shared`.
6. **The OpenCV `OpenCVConfig.cmake` references a `libopencv_java4.so`** that we don't otherwise use. If pruning OpenCV, either keep the `libs/arm64-v8a/libopencv_java4.so` file or edit the modules CMake to drop the `opencv_java` target.
7. **Models and labels must match**. The recognition model outputs integer indices; the label file maps those indices to characters. Mismatched pairs produce garbled output (no crash).
8. **Predictor is not thread-safe**. One engine instance, serialized calls.
9. **`engine.close()` is mandatory**. Java's GC won't free C++ heap.
10. **First-call overhead is real** (~300 ms beyond steady-state). Run a warmup inference at init time if first-tap latency matters.

---

## Suggested commit plan

After everything works, commit in 4 logical chunks for review-ability:

1. `chore: vendor PaddleOCR binaries` — `third_party/PaddleLite/`, `jniLibs/`, `assets/models/`, `assets/labels/`
2. `feat: add native OCR pipeline` — `cpp/`
3. `feat: wire up Java + Kotlin OCR API` — `OCRPredictorNative.java`, `OcrResultModel.java`, `OcrEngine.kt`, `OcrResult.kt`
4. `build: configure native build, OpenCV download, ProGuard` — `app/build.gradle(.kts)`, `proguard-rules.pro`, `.gitignore`

---

## Final deliverable

When done, post a single message to the user that includes:

- The 4 commit SHAs (or the diff if not committed yet)
- The package path used for the OCR classes
- The smoke-test result (timing + sample decoded text)
- Any deviations from this plan and why
- Any new gotcha discovered during this integration that should be added to the list above for future use

Do not skip the smoke test. A sync that succeeds and a build that produces an APK do not, by themselves, prove the integration works — `UnsatisfiedLinkError` and dictionary mismatches both surface only at runtime.
