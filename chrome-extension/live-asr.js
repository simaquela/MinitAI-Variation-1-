/* Both recorders use a processed mic alongside separate meeting-tab audio. */
function openRecordingMicrophone() {
  return navigator.mediaDevices.getUserMedia({
    audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true },
  });
}

async function microphonePermissionState() {
  const permission = await navigator.permissions?.query({ name: 'microphone' }).catch(() => null);
  return permission?.state;
}

/* Call directly from the record click so the picker has user activation. */
async function captureMeetingTabAudio() {
  const stream = await navigator.mediaDevices.getDisplayMedia({
    video: { displaySurface: 'browser' }, // Chrome requires video for tab sharing.
    audio: { suppressLocalAudioPlayback: false },
    systemAudio: 'exclude',
    windowAudio: 'exclude',
    selfBrowserSurface: 'exclude',
  });
  const video = stream.getVideoTracks()[0];
  const surface = video?.getSettings().displaySurface;
  if ((surface && surface !== 'browser') || !hasLiveAudio(stream)) {
    stream.getTracks().forEach(track => track.stop());
    return null;
  }
  stream.getVideoTracks().forEach(track => {
    track.stop();
    stream.removeTrack(track);
  });
  return stream;
}

function hasLiveAudio(stream) {
  return stream.getAudioTracks().some(track => track.readyState === 'live');
}

/* Submit one WAV at a time so the server can deduplicate each chunk against
 * its predecessor. A temporary failure must never close the audio inputs. */
class LiveAsrQueue {
  constructor(baseUrl, onStart, onResult, onFailure, send = fetch) {
    this.baseUrl = baseUrl;
    this.send = send;
    this.sessionId = 'rec-' + Date.now() + '-' + Math.random().toString(36).slice(2, 8);
    this.onStart = onStart;
    this.onResult = onResult;
    this.onFailure = onFailure;
    this.pending = Promise.resolve();
    this.queued = 0;
    this.sequence = 0;
    this.missed = 0;
  }

  enqueue(blob, language, participants, pitch) {
    const seq = ++this.sequence;
    // Keep at most about two minutes of audio waiting during an outage.
    if (this.queued >= 24) {
      this.missed++;
      this.onFailure(seq, new Error('ASR backlog'));
      return;
    }
    const query = new URLSearchParams({ language, session: this.sessionId, filename: 'chunk.wav' });
    for (const name of participants.slice(0, 12)) query.append('participants', name);
    const expiresAt = Date.now() + 120000;
    this.queued++;
    this.pending = this.pending.then(async () => {
      try {
        if (Date.now() >= expiresAt) throw new Error('ASR backlog');
        this.onStart(seq);
        const text = await this.request(query, blob);
        this.onResult(text, pitch);
      } catch (err) {
        this.missed++;
        this.onFailure(seq, err);
      }
    }).finally(() => { this.queued--; });
  }

  async request(query, blob) {
    for (let attempt = 0; ; attempt++) {
      try {
        const response = await this.send(`${this.baseUrl}/api/asr/transcribe?${query}`, {
          method: 'POST',
          body: blob,
          signal: AbortSignal.timeout(120000),
        });
        if (response.ok) {
          const data = await response.json();
          return data.text?.trim() || '';
        }
        const data = await response.json().catch(() => ({}));
        if (data.exception === 'InvalidAudioException') return '';
        const error = new Error(data.message || `HTTP ${response.status}`);
        error.retryable = response.status === 429 || response.status >= 500;
        throw error;
      } catch (err) {
        if (attempt > 0 || err.retryable === false) throw err;
        await new Promise(resolve => setTimeout(resolve, 1000));
      }
    }
  }

  async finish() {
    await this.pending;
    try {
      await this.send(`${this.baseUrl}/api/asr/session-end?session=${this.sessionId}`, {
        method: 'POST',
        signal: AbortSignal.timeout(5000),
      });
    } catch { /* The draft may have closed while the last chunk was uploading. */ }
  }
}
