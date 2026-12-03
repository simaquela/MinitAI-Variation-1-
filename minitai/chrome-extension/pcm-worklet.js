/**
 * MinitAI PCM capture worklet (AudioWorkletNode processor).
 *
 * Replaces the deprecated ScriptProcessorNode, which Chrome flags with a
 * warning on the extension's errors page for every recording session.
 * The worklet runs on the audio rendering thread (never blocked by
 * main-thread work — ScriptProcessor dropped samples when the panel was
 * busy), accumulates the raw 128-sample render quanta into 4096-sample
 * blocks, and posts each block to the main thread, where the existing
 * level-gate / 5s-chunk / 1s-overlap / WAV pipeline is unchanged.
 */
class PcmCaptureProcessor extends AudioWorkletProcessor {
  constructor() {
    super();
    this.block = new Float32Array(4096);
    this.filled = 0;
  }

  process(inputs) {
    const input = inputs[0];
    if (input && input.length > 0 && input[0]) {
      // The node is created with channelCount 1 / mode 'explicit', so the
      // graph has already down-mixed every connected source (mic + meeting
      // tab audio) into this single mono channel.
      const ch = input[0];
      let i = 0;
      while (i < ch.length) {
        const n = Math.min(ch.length - i, this.block.length - this.filled);
        this.block.set(ch.subarray(i, i + n), this.filled);
        this.filled += n;
        i += n;
        if (this.filled === this.block.length) {
          this.port.postMessage(this.block.slice());
          this.filled = 0;
        }
      }
    }
    return true;
  }
}

registerProcessor('pcm-capture-processor', PcmCaptureProcessor);
