# Secret Knock Club

Android app that listens for a secret knock pattern via the microphone, runs ML inference, and unlocks with theatrical animations. Fun novelty app — not a security tool.

## How It Works

1. You knock on a surface near your phone
2. App detects individual knocks via amplitude spikes
3. After 2s of silence, the knock session ends
4. Timing gaps between knocks are extracted and normalized into a feature vector
5. An ONNX model scores how well your pattern matches the enrolled one
6. Score > 0.85 = you're in. Below = sassy rejection.

## Model

### Architecture

A small feedforward neural network trained in PyTorch:

```
Input(6) → Linear(6→N) → ReLU → Linear(N→N) → ReLU → Linear(N→1) → Sigmoid → Squeeze
```

- **Input**: `float[1][6]` — 6 normalized gap values between consecutive knocks
- **Output**: scalar `float` — confidence score between 0.0 and 1.0
- **Exported as**: `knock_model.onnx` (ONNX opset 11)

### Training Data

Two audio recordings were made:
- `positive.m4a` — 20 repetitions of the secret knock pattern
- `negative.m4a` — 20 repetitions of random/wrong knock patterns

Each recording was split on silence into individual attempts (20 segments each, 40 total samples).

### Feature Extraction (Python — training time)

1. Load audio with librosa
2. Detect knocks via amplitude threshold (0.012) with 50ms debounce
3. Extract timestamps of each knock
4. Compute gaps between consecutive timestamps
5. Normalize gaps by dividing by the largest gap
6. Pad with 0.0 or trim to exactly 6 values
7. Discard attempts with fewer than 2 knocks

This produces a `float[6]` feature vector per attempt. The dataset (`dataset.json`) contains 20 positive and 20 negative samples.

### Results

- 100% validation accuracy
- Loss: 0.008
- Correct patterns score 0.99+, incorrect patterns score below 0.28

## Android App

### Feature Extraction (Kotlin — runtime)

The Android feature extraction mirrors the Python logic exactly:

- `AudioRecord` at 48kHz, `PCM_FLOAT`, mono
- Amplitude spike threshold: 0.15 (tuned up from 0.012 to reject ambient noise on real devices)
- 50ms debounce between knocks
- 2000ms silence timeout ends a knock session
- Gaps between knock timestamps are computed, normalized by max gap, padded/trimmed to 6

### Inference

- ONNX Runtime for Android (`com.microsoft.onnxruntime:onnxruntime-android`)
- Model loaded once from `assets/knock_model.onnx`
- Input tensor shape `[1, 6]`, output is a scalar confidence float
- Threshold: 0.85 (configurable via settings, range 0.70–0.95)
- Lockout: 5 consecutive failures triggers a 30-second lockout

### UI

- **Lock screen**: dark purple/black gradient, pulsing "knock knock..." text
- **Knock feedback**: comic-style "BANG!", "POW!", "BAM!" starbursts appear at random positions, sized proportional to knock amplitude
- **Success**: door emoji + "Welcome back, boss" + confetti, auto-dismisses after 2s
- **Failure**: shake animation + rotating sassy messages ("Nice try, stranger.", "That ain't it, chief.") + attempt counter
- **Lockout**: full-screen "WHO ARE YOU??" with 30s countdown
- **Settings**: hidden behind long-press, threshold slider, re-enroll placeholder
- **Start/Stop button**: manual control over microphone listening

### Project Structure

```
app/src/main/
  assets/
    knock_model.onnx
  java/com/example/knockknock/
    MainActivity.kt              # Wiring, permissions, state machine
    audio/
      KnockDetector.kt           # AudioRecord, amplitude detection, knock events
      FeatureExtractor.kt        # Timestamps → normalized gap vector
    ml/
      KnockClassifier.kt         # ONNX inference, threshold, lockout logic
    ui/
      LockScreen.kt              # Main UI with animations
      SettingsScreen.kt           # Threshold slider, re-enroll
      theme/
        Color.kt                  # Dark moody palette
        Theme.kt                  # Force dark theme
```

## Build

```
./gradlew assembleDebug
```

Requires Android SDK 33+, no network calls, fully offline.
