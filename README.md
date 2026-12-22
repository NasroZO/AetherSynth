# AETHER // MK-I — Tactile Physics & Cymatic Sound Instrument for Android

A native Kotlin + Jetpack Compose pocket audiovisual synthesizer combining real-time 44.1 kHz physical-modeling DSP (`AudioTrack` low-latency PCM) with three 60–120Hz multi-touch physics studios and hardware accelerometer gravity modulation.

## Highlights

- **Zero-Allocation 44.1 kHz Stereo DSP Core (`AetherDspCore.kt`)**
  - **Karplus-Strong Waveguide Strings**: Pick-position comb excitation + tunable 2-point brightness loop damping.
  - **2-Operator FM Celestial Bells**: Exponential modulation-index envelopes + warm sub-octave sine voice.
  - **3-Partial Cymatic Modal Resonator**: Slew-smoothed continuous harmonic drone coupled to Chladni eigenmodes `(N, M)`.
  - **Dotted-Eighth Stereo Ping-Pong Delay** (`330 ms` L / `495 ms` R) + soft-clip `tanh` mastering stage + live 60fps OLED oscilloscope ring buffer.
- **Three Interactive Physics Studios**
  1. **01 ORBIT (`OrbitalEngine.kt`)**: 6 quantized Keplerian harmonic rings with 12-o'clock Meridian strike detection, expanding shockwaves, and Android `SensorManager` accelerometer tilt gravity warping.
  2. **02 CYMATICS (`CymaticEngine.kt`)**: 1,500 acoustic sand grains migrating down the 2D Chladni standing-wave gradient $\cos(n\pi x)\cos(m\pi y) - \cos(m\pi x)\cos(n\pi y)$ into real-time geometric mandalas.
  3. **03 LOOM (`PrismLoomEngine.kt`)**: 8 tuned physical waveguide strings with exact 2D line-segment glissando intersection and multi-mode Fourier string vibration curves.

## Build & Install

```bash
./gradlew testDebugUnitTest assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```
