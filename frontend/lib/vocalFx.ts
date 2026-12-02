// =====================================================
// MOVIE-ACCURATE JARVIS & ULTRON CYBERNETIC VOCAL FX SYNTHESIZER
// High-fidelity Web Audio API real-time DSP pipeline
// =====================================================

export type VocalFxPreset = "jarvis" | "ultron" | "clean";

class VocalFxSynthesizer {
  private ctx: AudioContext | null = null;
  private currentPreset: VocalFxPreset = "jarvis";

  // Shared master nodes
  private inputNode: GainNode | null = null;
  private outputNode: GainNode | null = null;

  // JARVIS Chain nodes
  private jarvisHighPass: BiquadFilterNode | null = null;
  private jarvisWarmth: BiquadFilterNode | null = null;
  private jarvisAir: BiquadFilterNode | null = null;
  private jarvisChorusDelay: DelayNode | null = null;
  private jarvisChorusGain: GainNode | null = null;
  private jarvisCompressor: DynamicsCompressorNode | null = null;

  // ULTRON Chain nodes
  private ultronSubBass: BiquadFilterNode | null = null;
  private ultronFormant: BiquadFilterNode | null = null;
  private ultronFlangerDelay: DelayNode | null = null;
  private ultronFlangerLfo: OscillatorNode | null = null;
  private ultronFlangerDepth: GainNode | null = null;
  private ultronDistortion: WaveShaperNode | null = null;
  private ultronLimiter: DynamicsCompressorNode | null = null;

  // Track connected elements to prevent duplicate MediaElementSource errors
  private elementSourceMap = new WeakMap<HTMLMediaElement, MediaElementAudioSourceNode>();

  private initContext(): AudioContext {
    if (!this.ctx || this.ctx.state === "closed") {
      const AudioCtx = window.AudioContext || (window as unknown as { webkitAudioContext: typeof AudioContext }).webkitAudioContext;
      this.ctx = new AudioCtx();
    }
    if (this.ctx.state === "suspended") {
      void this.ctx.resume();
    }
    return this.ctx;
  }

  // Soft-clipping distortion curve for Ultron's menacing metallic edge
  private makeDistortionCurve(amount: number = 20): Float32Array {
    const k = typeof amount === "number" ? amount : 20;
    const nSamples = 44100;
    const curve = new Float32Array(nSamples);
    const deg = Math.PI / 180;
    for (let i = 0; i < nSamples; ++i) {
      const x = (i * 2) / nSamples - 1;
      curve[i] = ((3 + k) * x * 20 * deg) / (Math.PI + k * Math.abs(x));
    }
    return curve;
  }

  private setupGraph() {
    const ctx = this.initContext();

    this.inputNode = ctx.createGain();
    this.outputNode = ctx.createGain();
    this.outputNode.connect(ctx.destination);

    // --- JARVIS CHAIN ---
    this.jarvisHighPass = ctx.createBiquadFilter();
    this.jarvisHighPass.type = "highpass";
    this.jarvisHighPass.frequency.value = 85;

    this.jarvisWarmth = ctx.createBiquadFilter();
    this.jarvisWarmth.type = "lowshelf";
    this.jarvisWarmth.frequency.value = 240;
    this.jarvisWarmth.gain.value = 4.0; // Warm chest presence

    this.jarvisAir = ctx.createBiquadFilter();
    this.jarvisAir.type = "peaking";
    this.jarvisAir.frequency.value = 3500;
    this.jarvisAir.Q.value = 1.2;
    this.jarvisAir.gain.value = 3.5; // British cinematic clarity

    this.jarvisChorusDelay = ctx.createDelay();
    this.jarvisChorusDelay.delayTime.value = 0.016; // 16ms holographic room slap
    this.jarvisChorusGain = ctx.createGain();
    this.jarvisChorusGain.gain.value = 0.22;

    this.jarvisCompressor = ctx.createDynamicsCompressor();
    this.jarvisCompressor.threshold.value = -18;
    this.jarvisCompressor.knee.value = 12;
    this.jarvisCompressor.ratio.value = 4;
    this.jarvisCompressor.attack.value = 0.003;
    this.jarvisCompressor.release.value = 0.25;

    // --- ULTRON CHAIN ---
    this.ultronSubBass = ctx.createBiquadFilter();
    this.ultronSubBass.type = "lowshelf";
    this.ultronSubBass.frequency.value = 110;
    this.ultronSubBass.gain.value = 9.0; // Deep sub-bass resonance

    this.ultronFormant = ctx.createBiquadFilter();
    this.ultronFormant.type = "peaking";
    this.ultronFormant.frequency.value = 880;
    this.ultronFormant.Q.value = 3.5;
    this.ultronFormant.gain.value = 6.0; // Metallic robotic formant

    this.ultronFlangerDelay = ctx.createDelay();
    this.ultronFlangerDelay.delayTime.value = 0.008;

    this.ultronFlangerLfo = ctx.createOscillator();
    this.ultronFlangerLfo.frequency.value = 3.5; // 3.5Hz cybernetic modulation
    this.ultronFlangerDepth = ctx.createGain();
    this.ultronFlangerDepth.gain.value = 0.0035;

    this.ultronFlangerLfo.connect(this.ultronFlangerDepth);
    this.ultronFlangerDepth.connect(this.ultronFlangerDelay.delayTime);
    this.ultronFlangerLfo.start();

    this.ultronDistortion = ctx.createWaveShaper();
    this.ultronDistortion.curve = this.makeDistortionCurve(18) as unknown as Float32Array<ArrayBuffer>;
    this.ultronDistortion.oversample = "4x";

    this.ultronLimiter = ctx.createDynamicsCompressor();
    this.ultronLimiter.threshold.value = -12;
    this.ultronLimiter.knee.value = 6;
    this.ultronLimiter.ratio.value = 12;
    this.ultronLimiter.attack.value = 0.001;
    this.ultronLimiter.release.value = 0.15;
  }

  public setPreset(preset: VocalFxPreset) {
    this.currentPreset = preset;
    this.reconnect();
  }

  public getPreset(): VocalFxPreset {
    return this.currentPreset;
  }

  private reconnect() {
    if (!this.inputNode || !this.outputNode) return;

    try {
      this.inputNode.disconnect();
    } catch {}

    if (this.currentPreset === "clean") {
      this.inputNode.connect(this.outputNode);
      return;
    }

    if (this.currentPreset === "jarvis") {
      if (
        this.jarvisHighPass &&
        this.jarvisWarmth &&
        this.jarvisAir &&
        this.jarvisChorusDelay &&
        this.jarvisChorusGain &&
        this.jarvisCompressor
      ) {
        // Input -> HighPass -> Warmth -> Air -> Compressor -> Output
        this.inputNode.connect(this.jarvisHighPass);
        this.jarvisHighPass.connect(this.jarvisWarmth);
        this.jarvisWarmth.connect(this.jarvisAir);
        this.jarvisAir.connect(this.jarvisCompressor);
        this.jarvisCompressor.connect(this.outputNode);

        // Dry + Slapback holographic reflection
        this.jarvisAir.connect(this.jarvisChorusDelay);
        this.jarvisChorusDelay.connect(this.jarvisChorusGain);
        this.jarvisChorusGain.connect(this.outputNode);
      } else {
        this.inputNode.connect(this.outputNode);
      }
      return;
    }

    if (this.currentPreset === "ultron") {
      if (
        this.ultronSubBass &&
        this.ultronFormant &&
        this.ultronFlangerDelay &&
        this.ultronDistortion &&
        this.ultronLimiter
      ) {
        // Input -> SubBass -> Formant -> Flanger -> Soft Distortion -> Limiter -> Output
        this.inputNode.connect(this.ultronSubBass);
        this.ultronSubBass.connect(this.ultronFormant);
        this.ultronFormant.connect(this.ultronFlangerDelay);
        this.ultronFlangerDelay.connect(this.ultronDistortion);
        this.ultronDistortion.connect(this.ultronLimiter);
        this.ultronLimiter.connect(this.outputNode);
      } else {
        this.inputNode.connect(this.outputNode);
      }
    }
  }

  /**
   * Routes an HTMLAudioElement through the real-time DSP FX rack.
   */
  public attachMediaElement(element: HTMLMediaElement) {
    if (typeof window === "undefined") return;
    const ctx = this.initContext();
    if (!this.inputNode) {
      this.setupGraph();
      this.reconnect();
    }

    let source = this.elementSourceMap.get(element);
    if (!source) {
      try {
        source = ctx.createMediaElementSource(element);
        this.elementSourceMap.set(element, source);
        source.connect(this.inputNode!);
      } catch {
        // If already attached, ignore
      }
    }
  }
}

export const vocalFxSynthesizer = new VocalFxSynthesizer();
