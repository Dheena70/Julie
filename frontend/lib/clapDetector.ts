/**
 * Sound-transient detector using the Web Audio API.
 *
 * A clap or snap is a sound *event* (sharp amplitude spike), not speech,
 * so this is intentionally separate from SpeechRecognition — it just
 * watches the microphone's raw loudness for spikes and classifies them:
 * two spikes close together = a double-clap, one isolated spike (no
 * second one following) = a snap. It never records, stores, or sends
 * audio anywhere; everything happens in-memory, in the browser, frame
 * by frame.
 *
 * Note: acoustically, a finger snap and a single clap look almost
 * identical to simple amplitude-spike detection — both are short,
 * broadband transients. This detector can't reliably tell them apart
 * by sound alone, so in practice "snap" really means "one isolated
 * loud transient" and either gesture will trigger it.
 */

// A spike must be this many times louder than the recent ambient noise
// floor to count as a clap/snap-like transient.
const SPIKE_THRESHOLD_RATIO = 3.0;

// How fast the adaptive noise floor tracks quiet ambient sound.
const NOISE_FLOOR_RISE = 0.02;

// Two spikes closer together than this are almost certainly the same
// clap's echo/reverb, not two separate claps — ignored.
const MIN_GAP_MS = 150;

// Two spikes farther apart than this don't count as one "double clap" —
// the first spike is discarded and the second becomes the new first.
// It's also how long we wait before deciding a lone spike was a "snap"
// (no second spike arrived within this window).
const MAX_GAP_MS = 600;

// After a successful trigger (double-clap or snap), ignore everything
// for a bit so the same sound can't immediately chain into another one.
const COOLDOWN_MS = 1000;

export interface ClapDetectorCallbacks {
  /** Called once whenever a valid double-clap is detected. */
  onDoubleClap(): void;
  /** Called once for a single isolated loud transient ("snap"). */
  onSnap?(): void;
}

export class ClapDetector {
  private callbacks: ClapDetectorCallbacks;
  private audioContext: AudioContext | null = null;
  private analyser: AnalyserNode | null = null;
  private stream: MediaStream | null = null;
  private data: Uint8Array<ArrayBuffer> | null = null;
  private rafId = 0;
  private running = false;

  private noiseFloor = 0.02; // starting guess, adapts quickly
  private pendingSpikeTime: number | null = null;
  private pendingTimeoutId: ReturnType<typeof setTimeout> | null = null;
  private lastTriggerTime = 0;

  constructor(callbacks: ClapDetectorCallbacks) {
    this.callbacks = callbacks;
  }

  async start(): Promise<void> {
    this.stream = await navigator.mediaDevices.getUserMedia({
      audio: true,
    });

    this.audioContext = new AudioContext();

    const source = this.audioContext.createMediaStreamSource(this.stream);

    this.analyser = this.audioContext.createAnalyser();
    this.analyser.fftSize = 1024;

    source.connect(this.analyser);

    this.data = new Uint8Array(new ArrayBuffer(this.analyser.fftSize));

    this.running = true;
    this.loop();
  }

  stop(): void {
    this.running = false;
    cancelAnimationFrame(this.rafId);

    this.stream?.getTracks().forEach((t) => t.stop());
    this.stream = null;

    this.audioContext?.close();
    this.audioContext = null;

    this.analyser = null;
    this.data = null;
    this.pendingSpikeTime = null;
    this.lastTriggerTime = 0;

    if (this.pendingTimeoutId) {
      clearTimeout(this.pendingTimeoutId);
      this.pendingTimeoutId = null;
    }
  }

  private loop = () => {
    if (!this.running) return;
    this.rafId = requestAnimationFrame(this.loop);

    if (!this.analyser || !this.data) return;

    this.analyser.getByteTimeDomainData(this.data);

    const amplitude = this.getRmsAmplitude(this.data);

    // Slowly track ambient noise level while nothing unusual is happening,
    // so the threshold adapts to a quiet room vs. a noisy one.
    if (amplitude < this.noiseFloor * 1.5) {
      this.noiseFloor =
        this.noiseFloor * (1 - NOISE_FLOOR_RISE) + amplitude * NOISE_FLOOR_RISE;
    }

    if (amplitude > this.noiseFloor * SPIKE_THRESHOLD_RATIO) {
      this.onTransientSpike(performance.now());
    }
  };

  private getRmsAmplitude(data: Uint8Array): number {
    let sumSquares = 0;

    for (let i = 0; i < data.length; i++) {
      // Byte time-domain data is centered at 128; normalize to -1..1
      const normalized = (data[i] - 128) / 128;
      sumSquares += normalized * normalized;
    }

    return Math.sqrt(sumSquares / data.length);
  }

  private onTransientSpike(timestamp: number): void {
    if (timestamp - this.lastTriggerTime < COOLDOWN_MS) {
      return; // still cooling down from the last trigger
    }

    if (this.pendingSpikeTime === null) {
      this.pendingSpikeTime = timestamp; // first spike of a potential pair
      this.scheduleSnapCheck();
      return;
    }

    const gap = timestamp - this.pendingSpikeTime;

    if (gap < MIN_GAP_MS) {
      return; // too close together, likely the same clap's echo — ignore
    }

    if (gap <= MAX_GAP_MS) {
      // Valid double-clap
      if (this.pendingTimeoutId) {
        clearTimeout(this.pendingTimeoutId);
        this.pendingTimeoutId = null;
      }

      this.lastTriggerTime = timestamp;
      this.pendingSpikeTime = null;
      this.callbacks.onDoubleClap();
    } else {
      // Too far apart to be a pair — this spike becomes the new
      // "first spike" and gets its own snap-check scheduled.
      this.pendingSpikeTime = timestamp;
      this.scheduleSnapCheck();
    }
  }

  /**
   * If nothing else arrives within MAX_GAP_MS of a spike, it was a lone
   * transient — fire onSnap() for it instead of waiting forever for a
   * second clap that isn't coming.
   */
  private scheduleSnapCheck(): void {
    if (this.pendingTimeoutId) {
      clearTimeout(this.pendingTimeoutId);
    }

    const spikeTime = this.pendingSpikeTime;

    this.pendingTimeoutId = setTimeout(() => {
      this.pendingTimeoutId = null;

      // Still the same, unresolved spike? Then it was a lone snap.
      if (this.pendingSpikeTime === spikeTime) {
        this.lastTriggerTime = performance.now();
        this.pendingSpikeTime = null;
        this.callbacks.onSnap?.();
      }
    }, MAX_GAP_MS + 20);
  }
}
