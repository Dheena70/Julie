"""
JARVIS Acoustic Wake Word Engine (Dual Engine: openWakeWord + Porcupine)
- Engine 1: openWakeWord (100% Free, Offline, Zero Key Required, ONNX Neural Model)
- Engine 2: Picovoice Porcupine (Active if picovoice_key.txt is present)

Features for Reliability & Quiet Operation:
- Automatic Audio Loop Echo Prevention: discards buffered speaker audio before resuming
- Backend Status Polling (/api/wake/status): pauses mic while Jarvis speaks & executes
- Calibrated Wake Sensitivities (Porcupine 0.54 / openWakeWord 0.55) to prevent false triggers
- Debounce Guard: 4.0s minimum gap between acoustic triggers
- Automatic Error Recovery: gracefully recovers from audio device glitches
"""

import os
import sys
import time
import struct
from pathlib import Path
import requests

# Ensure UTF-8 output on Windows consoles
if hasattr(sys.stdout, "reconfigure"):
    try:
        sys.stdout.reconfigure(encoding="utf-8")
    except Exception:
        pass

DEBOUNCE_SECONDS = 4.0

def get_picovoice_key() -> str:
    key = os.environ.get("PICOVOICE_ACCESS_KEY", "").strip()
    if key:
        return key

    candidates = [
        Path("picovoice_key.txt"),
        Path(__file__).resolve().parent / "picovoice_key.txt",
        Path(__file__).resolve().parent.parent / "picovoice_key.txt"
    ]
    for p in candidates:
        if p.exists():
            try:
                content = p.read_text(encoding="utf-8").strip()
                if content and not content.startswith("#") and "paste" not in content.lower():
                    return content
            except Exception:
                pass
    return ""

def is_backend_busy() -> bool:
    try:
        resp = requests.get("http://localhost:5000/api/wake/status", timeout=1.5)
        if resp.status_code == 200:
            data = resp.json()
            return bool(data.get("busy", False))
    except Exception:
        pass
    return False

def wait_for_backend_idle(max_wait: float = 12.0):
    # Give the backend at least 2.5s for greeting & initial processing
    time.sleep(2.5)
    start_time = time.time()
    while time.time() - start_time < max_wait:
        if not is_backend_busy():
            break
        time.sleep(0.4)
    # Extra acoustic settling buffer
    time.sleep(0.5)

def flush_audio_buffer(stream, frame_size: int):
    try:
        if stream is None:
            return
        # Discard all buffered frames so Jarvis does not hear its own voice
        while hasattr(stream, "get_read_available") and stream.get_read_available() > 0:
            stream.read(min(stream.get_read_available(), frame_size * 4), exception_on_overflow=False)
    except Exception:
        pass

def trigger_jarvis_wake() -> bool:
    timestamp = time.strftime('%H:%M:%S')
    print(f"\n[{timestamp}] [Jarvis Wake] [*] Wake word detected! -> Notifying Java backend...")
    try:
        resp = requests.post("http://localhost:5000/api/wake", json={"source": "acoustic", "keyword": "jarvis"}, timeout=3)
        text = resp.text[:120]
        print(f"[{timestamp}] [Jarvis Wake] Backend response: {resp.status_code} {text}")
        if resp.status_code == 200 and '"success":false' in text:
            print(f"[{timestamp}] [Jarvis Wake] Backend indicated pipeline already in progress or debounced.")
            return False
        return True
    except requests.exceptions.ConnectionError:
        print(f"[{timestamp}] [!] Java server not reachable at http://localhost:5000. Start ChatbotServer first.")
        return False
    except Exception as ex:
        print(f"[{timestamp}] [!] Error notifying backend: {ex}")
        return False

def run_openwakeword_engine():
    import pyaudio
    import numpy as np
    from openwakeword.model import Model

    print("\n" + "=" * 65)
    print("   J.A.R.V.I.S. ACOUSTIC WAKE WORD (openWakeWord - ONNX)")
    print("   Status: 100% Free | Offline | Zero Key Required")
    print("   Active Keyword: 'Hey Jarvis'")
    print("   Mode: Quiet & Debounced Operation")
    print("=" * 65)

    print("[*] Loading neural acoustic model for 'hey_jarvis'...")
    model = Model(wakeword_models=["hey_jarvis"])

    CHUNK = 1280
    RATE = 16000
    THRESHOLD = 0.55

    while True:
        pa = None
        stream = None
        try:
            pa = pyaudio.PyAudio()
            stream = pa.open(
                format=pyaudio.paInt16,
                channels=1,
                rate=RATE,
                input=True,
                frames_per_buffer=CHUNK
            )

            print("[OK] Wake engine online. Listening for: 'Hey Jarvis'")
            print("[*] Press Ctrl+C to stop.\n")

            last_trigger_time = 0.0

            while True:
                audio_data = stream.read(CHUNK, exception_on_overflow=False)
                audio_array = np.frombuffer(audio_data, dtype=np.int16)
                model.predict(audio_array)

                score = model.prediction_buffer["hey_jarvis"][-1]
                now = time.time()

                if score >= THRESHOLD:
                    if now - last_trigger_time < DEBOUNCE_SECONDS:
                        continue

                    last_trigger_time = now
                    model.reset()
                    triggered = trigger_jarvis_wake()
                    if triggered:
                        wait_for_backend_idle()
                        flush_audio_buffer(stream, CHUNK)
                        model.reset()
                        last_trigger_time = time.time()

        except KeyboardInterrupt:
            print("\n[*] Stopping Wake Word Listener...")
            break
        except Exception as e:
            print(f"\n[ERROR] Audio stream exception: {e}")
            print("[*] Reconnecting audio stream in 2.5 seconds...")
            time.sleep(2.5)
        finally:
            if stream is not None:
                try: stream.close()
                except Exception: pass
            if pa is not None:
                try: pa.terminate()
                except Exception: pass

    print("[*] Wake word engine shut down.")

def run_porcupine_engine(access_key: str):
    import pvporcupine
    import pyaudio

    print("\n" + "=" * 65)
    print("   J.A.R.V.I.S. ACOUSTIC WAKE WORD (Picovoice Porcupine)")
    print("   Active Keyword: 'Jarvis'")
    print("   Mode: Quiet & Debounced Operation")
    print("=" * 65)

    while True:
        porcupine = None
        pa = None
        audio_stream = None

        try:
            porcupine = pvporcupine.create(
                access_key=access_key,
                keywords=["jarvis"],
                sensitivities=[0.54]
            )

            pa = pyaudio.PyAudio()
            audio_stream = pa.open(
                rate=porcupine.sample_rate,
                channels=1,
                format=pyaudio.paInt16,
                input=True,
                frames_per_buffer=porcupine.frame_length
            )

            print("[OK] Porcupine online. Listening for 'Jarvis'...")
            print("[*] Press Ctrl+C to stop.\n")

            last_trigger_time = 0.0

            while True:
                pcm = audio_stream.read(porcupine.frame_length, exception_on_overflow=False)
                pcm_unpacked = struct.unpack_from("h" * porcupine.frame_length, pcm)
                keyword_index = porcupine.process(pcm_unpacked)

                now = time.time()
                if keyword_index >= 0:
                    if now - last_trigger_time < DEBOUNCE_SECONDS:
                        continue

                    last_trigger_time = now
                    triggered = trigger_jarvis_wake()
                    if triggered:
                        wait_for_backend_idle()
                        flush_audio_buffer(audio_stream, porcupine.frame_length)
                        last_trigger_time = time.time()

        except KeyboardInterrupt:
            print("\n[*] Stopping Porcupine Listener...")
            break
        except Exception as e:
            print(f"\n[ERROR] Porcupine error: {e}")
            print("[*] Falling back to openWakeWord engine...")
            run_openwakeword_engine()
            break
        finally:
            if audio_stream is not None:
                try: audio_stream.close()
                except Exception: pass
            if pa is not None:
                try: pa.terminate()
                except Exception: pass
            if porcupine is not None:
                try: porcupine.delete()
                except Exception: pass

def main():
    flag_path = Path(__file__).resolve().parent / 'wake_enabled.flag'
    if not flag_path.exists() and os.environ.get('JULIE_ACOUSTIC_WAKE', '').lower() not in ('true', '1'):
        print('[*] Julie Acoustic Wake Engine is in passive standby (MUTED). Create wake_enabled.flag to enable.')
        return
    picovoice_key = get_picovoice_key()
    if picovoice_key:
        print("[OK] Picovoice Access Key found in picovoice_key.txt")
        run_porcupine_engine(picovoice_key)
    else:
        # Zero-friction offline mode
        print("[*] No Picovoice key detected. Using local openWakeWord neural engine (Zero Key needed).")
        run_openwakeword_engine()

if __name__ == "__main__":
    main()
