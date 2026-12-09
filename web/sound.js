/* SmartQuiz sound: background music, answer chimes and the title breeze.
   Everything is synthesised live with the Web Audio API (original, no audio files, no third-party links).
   - Two lo-fi pieces, composed in code: "Meadow afternoon" (normal pages) and "Quiet focus" (while answering).
   - Answer chimes (correct / try again) and a one-second breeze for the home title.
   Preferences are stored in localStorage: sq.music ("on"/"off", the speaker button),
   sq.musicVolume and sq.sfxVolume (0-100, the sliders in the Glass & sound panel). */
import { icon } from './icons.js';

const MUSIC_MAX = 0.85;      // music bus gain at 100 % (the default 70 % is about 3.5 dB louder than before)
const SFX_MAX = 0.83;        // chimes and breeze at 100 % (the default 80 % is the previous level)
const DEFAULT_MUSIC = 70;
const DEFAULT_SFX = 80;
const CROSSFADE = 1.0;       // seconds, between the two pieces
const TOGGLE_FADE = 0.6;     // seconds, when music is switched off / on
const LOOKAHEAD = 0.25;      // seconds of music scheduled ahead

const root = document.documentElement;
function readVolume(key, fallback) {
  const n = Number(localStorage.getItem(key));
  return localStorage.getItem(key) !== null && Number.isFinite(n) ? Math.max(0, Math.min(100, Math.round(n))) : fallback;
}
const prefs = {
  music: localStorage.getItem('sq.music') !== 'off',
  musicVolume: readVolume('sq.musicVolume', DEFAULT_MUSIC),
  // Older versions had an on/off switch for effects: "off" becomes 0 %.
  sfxVolume: readVolume('sq.sfxVolume', localStorage.getItem('sq.sfx') === 'off' ? 0 : DEFAULT_SFX),
};
const curve = v => Math.pow(v / 100, 1.3);           // sliders feel even across the range
const musicLevel = () => MUSIC_MAX * curve(prefs.musicVolume);
const sfxLevel = () => SFX_MAX * curve(prefs.sfxVolume);
const musicWanted = () => prefs.music && prefs.musicVolume > 0;
const sfxOn = () => prefs.sfxVolume > 0;

let ctx = null;
let master, musicBus, sfxBus, reverb, noiseBuffer;
let scene = null;            // 'calm' | 'focus' | null
let hold = false;            // music waits while the home title plays its breeze
let hiddenPause = false;     // context suspended because the tab is hidden
const tracks = {};           // name -> Track
let timer = 0;

// ------------------------------------------------------------------ audio graph
function audio() {
  if (ctx) return ctx;
  const AC = window.AudioContext || window.webkitAudioContext;
  if (!AC) return null;
  ctx = new AC({ latencyHint: 'playback' });
  master = ctx.createGain();
  master.gain.value = 0.9;
  const comp = ctx.createDynamicsCompressor();
  comp.threshold.value = -16; comp.knee.value = 12; comp.ratio.value = 3; comp.attack.value = 0.01; comp.release.value = 0.25;
  master.connect(comp).connect(ctx.destination);

  reverb = ctx.createConvolver();
  reverb.buffer = impulse(2.4, 3.2);
  const wet = ctx.createGain();
  wet.gain.value = 0.22;
  reverb.connect(wet).connect(master);

  const warm = ctx.createBiquadFilter();       // soft top end: lo-fi warmth, gentle on headphones
  warm.type = 'lowpass'; warm.frequency.value = 5200; warm.Q.value = 0.5;
  musicBus = ctx.createGain();
  musicBus.gain.value = 0;
  musicBus.connect(warm).connect(master);
  warm.connect(reverb);

  sfxBus = ctx.createGain();
  sfxBus.gain.value = sfxLevel();
  sfxBus.connect(master);
  const sfxSend = ctx.createGain();
  sfxSend.gain.value = 0.35;
  sfxBus.connect(sfxSend).connect(reverb);

  noiseBuffer = ctx.createBuffer(1, ctx.sampleRate * 2, ctx.sampleRate);
  const data = noiseBuffer.getChannelData(0);
  for (let i = 0; i < data.length; i++) data[i] = Math.random() * 2 - 1;

  ctx.addEventListener('statechange', onStateChange);
  return ctx;
}

function impulse(seconds, decay) {
  const length = Math.floor(ctx.sampleRate * seconds);
  const buffer = ctx.createBuffer(2, length, ctx.sampleRate);
  for (let channel = 0; channel < 2; channel++) {
    const d = buffer.getChannelData(channel);
    for (let i = 0; i < length; i++) d[i] = (Math.random() * 2 - 1) * Math.pow(1 - i / length, decay);
  }
  return buffer;
}

const running = () => Boolean(ctx && ctx.state === 'running');
const midi = n => 440 * Math.pow(2, (n - 69) / 12);

/** Moves a gain smoothly from its current value to `value` over `seconds`. */
function glide(param, value, seconds) {
  const t = ctx.currentTime;
  if (param.cancelAndHoldAtTime) param.cancelAndHoldAtTime(t);
  else { param.cancelScheduledValues(t); param.setValueAtTime(param.value, t); }
  param.linearRampToValueAtTime(value, t + Math.max(0.02, seconds));
}

// ------------------------------------------------------------------ instruments
// Each voice is a few short-lived oscillators, so nothing keeps running after a note ends.
function envGain(dest, time, peak, attack, decay, end) {
  const g = ctx.createGain();
  g.gain.setValueAtTime(0.0001, time);
  g.gain.linearRampToValueAtTime(peak, time + attack);
  g.gain.setTargetAtTime(0.0001, time + attack, decay);
  g.connect(dest);
  return { g, end: end ?? time + attack + decay * 7 };
}

/** Warm electric piano: 1:1 FM body with a decaying index plus a soft tine. */
function ep(track, note, time, dur, vel) {
  const f = midi(note);
  const { g, end } = envGain(track.ep, time, 0.16 * vel, 0.008, Math.min(1.6, 0.45 + dur * 0.45));
  g.gain.setTargetAtTime(0.0001, time + dur, 0.25);   // release when the key lifts
  const carrier = ctx.createOscillator();
  carrier.frequency.value = f;
  carrier.detune.value = (Math.random() - 0.5) * 7;
  track.wow.connect(carrier.detune);
  const mod = ctx.createOscillator();
  mod.frequency.value = f;
  const index = ctx.createGain();
  index.gain.setValueAtTime(f * 1.1, time);
  index.gain.setTargetAtTime(f * 0.18, time, 0.18);
  mod.connect(index).connect(carrier.frequency);
  const tine = ctx.createOscillator();
  tine.frequency.value = f * 4;
  const tineGain = ctx.createGain();
  tineGain.gain.setValueAtTime(0.05 * vel, time);
  tineGain.gain.setTargetAtTime(0.0001, time, 0.05);
  tine.connect(tineGain).connect(g);
  carrier.connect(g);
  const stop = Math.min(end, time + dur + 1.6);
  for (const o of [carrier, mod, tine]) { o.start(time); o.stop(stop); }
}

/** Soft plucked string: triangle through a closing low-pass. */
function pluck(track, note, time, vel) {
  const f = midi(note);
  const { g } = envGain(track.pluck, time, 0.13 * vel, 0.004, 0.22);
  const filter = ctx.createBiquadFilter();
  filter.type = 'lowpass';
  filter.Q.value = 0.8;
  filter.frequency.setValueAtTime(Math.min(5200, f * 6), time);
  filter.frequency.setTargetAtTime(f * 1.4, time, 0.09);
  filter.connect(g);
  const osc = ctx.createOscillator();
  osc.type = 'triangle';
  osc.frequency.value = f;
  osc.detune.value = (Math.random() - 0.5) * 6;
  const octave = ctx.createOscillator();
  octave.frequency.value = f * 2;
  const og = ctx.createGain();
  og.gain.value = 0.25;
  osc.connect(filter);
  octave.connect(og).connect(filter);
  for (const o of [osc, octave]) { o.start(time); o.stop(time + 1.8); }
}

function bass(track, note, time, dur, vel) {
  const { g } = envGain(track.bass, time, 0.2 * vel, 0.03, 0.9);
  g.gain.setTargetAtTime(0.0001, time + dur, 0.12);
  const osc = ctx.createOscillator();
  osc.frequency.value = midi(note);
  const second = ctx.createOscillator();
  second.type = 'triangle';
  second.frequency.value = midi(note) * 2;
  const sg = ctx.createGain();
  sg.gain.value = 0.12;
  osc.connect(g);
  second.connect(sg).connect(g);
  for (const o of [osc, second]) { o.start(time); o.stop(time + dur + 1); }
}

function noise(time, length) {
  const src = ctx.createBufferSource();
  src.buffer = noiseBuffer;
  src.start(time, Math.random() * 1.5, length);
  return src;
}

function kick(track, time, vel) {
  const { g } = envGain(track.drums, time, 0.5 * vel, 0.004, 0.07);
  const osc = ctx.createOscillator();
  osc.frequency.setValueAtTime(105, time);
  osc.frequency.exponentialRampToValueAtTime(44, time + 0.13);
  osc.connect(g);
  osc.start(time); osc.stop(time + 0.5);
}

function brush(track, time, vel) {   // soft brushed snare / rim
  const { g } = envGain(track.drums, time, 0.11 * vel, 0.006, 0.05);
  const bp = ctx.createBiquadFilter();
  bp.type = 'bandpass'; bp.frequency.value = 1900; bp.Q.value = 0.7;
  noise(time, 0.4).connect(bp).connect(g);
}

function hat(track, time, vel, open = false) {
  const { g } = envGain(track.drums, time, 0.045 * vel, 0.002, open ? 0.05 : 0.018);
  const hp = ctx.createBiquadFilter();
  hp.type = 'highpass'; hp.frequency.value = 6800;
  noise(time, 0.3).connect(hp).connect(g);
}

function shaker(track, time, vel) {
  const { g } = envGain(track.drums, time, 0.04 * vel, 0.025, 0.04);
  const bp = ctx.createBiquadFilter();
  bp.type = 'bandpass'; bp.frequency.value = 5200; bp.Q.value = 1.1;
  noise(time, 0.35).connect(bp).connect(g);
}

function crackle(track, time) {     // faint vinyl dust
  const { g } = envGain(track.drums, time, 0.012 + Math.random() * 0.012, 0.001, 0.004);
  const hp = ctx.createBiquadFilter();
  hp.type = 'highpass'; hp.frequency.value = 2500;
  noise(time, 0.03).connect(hp).connect(g);
}

// ------------------------------------------------------------------ composition helpers
function rng(seed) {                 // small deterministic PRNG, so each bar is composed the same way every time
  let a = seed >>> 0;
  return () => {
    a = (a + 0x6D2B79F5) >>> 0;
    let t = a;
    t = Math.imul(t ^ (t >>> 15), t | 1);
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61);
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}
const pick = (r, list) => list[Math.floor(r() * list.length)];

/** A short melodic line: steps on a pentatonic scale, landing on chord tones on strong beats. */
function phrase(r, steps, scale, chordPcs, start) {
  let i = start;
  const notes = [];
  for (const step of steps) {
    i = Math.max(0, Math.min(scale.length - 1, i + pick(r, [-2, -1, -1, 0, 1, 1, 2])));
    if (step % 8 === 0) {             // strong beat: nearest chord tone
      let best = i;
      for (let d = 0; d < scale.length; d++) {
        const up = i + d, down = i - d;
        if (up < scale.length && chordPcs.includes(scale[up] % 12)) { best = up; break; }
        if (down >= 0 && chordPcs.includes(scale[down] % 12)) { best = down; break; }
      }
      i = best;
    }
    notes.push({ step, note: scale[i], index: i });
  }
  return notes;
}

// ------------------------------------------------------------------ piece 1: "Meadow afternoon" (normal pages)
// 76 BPM, C major, 16-bar form (A: Fmaj7 Em7 Dm9 Cmaj9 Fmaj7 Em7 Am9 G6sus, B: Dm9 G13 Cmaj9 Am9 Fmaj7 Em7 Dm9 G6sus).
// The melody is re-composed for three cycles before the whole thing repeats (about 2.5 minutes).
const CH = {
  Fmaj7: { bass: 41, notes: [57, 60, 64, 67] }, Em7: { bass: 40, notes: [55, 59, 62, 64] },
  Dm9: { bass: 38, notes: [53, 57, 60, 64] }, Cmaj9: { bass: 36, notes: [52, 55, 59, 62] },
  Am9: { bass: 45, notes: [55, 59, 60, 64] }, G6sus: { bass: 43, notes: [55, 60, 62, 64] },
  G13: { bass: 43, notes: [53, 57, 59, 64] },
};
const CALM_FORM = ['Fmaj7', 'Em7', 'Dm9', 'Cmaj9', 'Fmaj7', 'Em7', 'Am9', 'G6sus',
  'Dm9', 'G13', 'Cmaj9', 'Am9', 'Fmaj7', 'Em7', 'Dm9', 'G6sus'];
const C_PENTA = [67, 69, 72, 74, 76, 79, 81, 84];
const pcs = chord => chord.notes.map(n => n % 12).concat(chord.bass % 12);

const calm = {
  bpm: 76, swing: 0.17, bars: 16, levels: { ep: 1, pluck: 0.9, bass: 0.9, drums: 0.8 },
  bar(track, b, cycle, at) {
    const chord = CH[CALM_FORM[b]];
    const r = rng(1009 * (cycle % 3) + 31 * b + 7);
    const p = b % 4;

    // Electric piano comping, a light strum.
    const comp = pick(r, [[[0, 1.6, 0.55], [6, 0.5, 0.3], [11, 0.9, 0.34]], [[0, 2.2, 0.55], [10, 1, 0.33]],
      [[0, 1.2, 0.52], [7, 1.6, 0.36]], [[0, 3.4, 0.55]]]);
    for (const [step, beats, vel] of comp) {
      const notes = step === 0 ? chord.notes : chord.notes.slice(1);
      notes.forEach((n, k) => ep(track, n, at(step) + k * 0.014, beats * track.beat, vel * (0.9 + r() * 0.2)));
    }

    // Bass.
    bass(track, chord.bass, at(0), 1.7 * track.beat, 0.95);
    bass(track, chord.bass + (r() < 0.5 ? 7 : 12), at(10), 0.9 * track.beat, 0.6);

    // Melody: call (p0) → continue (p1) → answer (p2) → breathe (p3).
    const rhythms = [
      [[0, 3, 6, 10], [2, 4, 8], [0, 6, 8, 12], [4, 6, 10]],
      [[0, 8], [2, 6], [0, 4, 10], [6]],
      [[0, 3, 8], [2, 6, 10, 12], [4, 8, 10], [0, 6, 12]],
      [[], [0], [2, 8], []],
    ];
    const steps = pick(r, rhythms[p]);
    if (p === 0 || track.lastMelody == null) track.lastMelody = 3 + Math.floor(r() * 2) + (b >= 8 ? 1 : 0);
    const line = phrase(r, steps, C_PENTA, pcs(chord), track.lastMelody);
    line.forEach((n, k) => {
      const next = k + 1 < line.length ? line[k + 1].step : 16;
      const len = (p === 1 || p === 3) && k === line.length - 1 ? 6 : Math.min(4, next - n.step);
      if (p === 2) pluck(track, n.note, at(n.step), 0.85);
      else ep(track, n.note, at(n.step), len * track.step, 0.36);
      track.lastMelody = n.index;
    });

    // Sparse plucked arpeggio while the melody rests.
    if ((p === 1 || p === 3) && !steps.some(s => s >= 10)) {
      const up = chord.notes.map(n => n + 12);
      [12, 14].forEach((s, k) => pluck(track, up[(k * 2 + b) % up.length], at(s), 0.55));
    }

    // Light drums.
    if (track.bar > 0) {
      kick(track, at(0), 0.8);
      if (b !== 15) kick(track, at(10), 0.5);
      if (r() < 0.35) kick(track, at(7), 0.3);
      brush(track, at(4), 0.55);
      brush(track, at(12), 0.6);
      for (let s = 0; s < 16; s += 2) hat(track, at(s), s % 4 === 0 ? 0.55 : 0.32, s === 14 && b % 4 === 3);
      if (r() < 0.3) hat(track, at(pick(r, [3, 7, 11, 13])), 0.2);
      if (b === 15) [13, 14, 15].forEach((s, k) => brush(track, at(s), 0.2 + k * 0.08));
    }
    for (let k = 0, n = 1 + Math.floor(r() * 3); k < n; k++) crackle(track, at(Math.floor(r() * 16)) + r() * 0.1);
  },
};

// ------------------------------------------------------------------ piece 2: "Quiet focus" (while answering)
// 64 BPM, D major, one chord every two bars, fewer notes, kick and shaker only: room to read the question.
const FOCUS_CH = [
  { bass: 38, notes: [54, 57, 61, 64] }, { bass: 47, notes: [54, 57, 61, 62] },
  { bass: 43, notes: [55, 59, 62, 66] }, { bass: 45, notes: [57, 62, 64, 66] },
  { bass: 40, notes: [54, 55, 59, 62] }, { bass: 42, notes: [57, 61, 64, 66] },
  { bass: 43, notes: [57, 59, 62, 66] }, { bass: 45, notes: [55, 57, 62, 64] },
];
const D_PENTA = [62, 64, 66, 69, 71, 74, 76, 78];

const focus = {
  bpm: 64, swing: 0.1, bars: 16, levels: { ep: 0.9, pluck: 0.75, bass: 0.8, drums: 0.55 },
  bar(track, b, cycle, at) {
    const chord = FOCUS_CH[b >> 1];
    const r = rng(7919 * (cycle % 2) + 53 * b + 3);
    if (b % 2 === 0) {
      chord.notes.forEach((n, k) => ep(track, n, at(0) + k * 0.02, 7 * track.beat, 0.42));
      bass(track, chord.bass, at(0), 7 * track.beat, 0.75);
    } else if (r() < 0.5) {
      chord.notes.slice(2).forEach((n, k) => ep(track, n, at(8) + k * 0.02, 3 * track.beat, 0.2));
    }
    if (b % 2 === 1) {                    // a three-note plucked figure, every other bar
      const start = pick(r, [0, 4]);
      const up = chord.notes.slice(1).map(n => n + 12);
      [0, 3, 6].forEach((s, k) => pluck(track, up[k], at(start + s), 0.42));
    }
    if (b % 4 === 2) {                    // a small motif every four bars
      const line = phrase(r, pick(r, [[0, 6], [2, 8, 12], [0, 6, 12]]), D_PENTA, pcs(chord), 3 + Math.floor(r() * 3));
      line.forEach(n => ep(track, n.note, at(n.step), 4 * track.step, 0.26));
    }
    if (track.bar > 0) {
      kick(track, at(0), 0.5);
      if (b % 2 === 1) kick(track, at(10), 0.3);
      shaker(track, at(4), 0.5);
      shaker(track, at(12), 0.55);
      if (r() < 0.4) shaker(track, at(14), 0.25);
    }
    if (r() < 0.5) crackle(track, at(Math.floor(r() * 16)));
  },
};

// ------------------------------------------------------------------ track player (seamless loop, crossfades)
class Track {
  constructor(name, piece) {
    this.name = name;
    this.piece = piece;
    this.out = null;
  }

  start() {
    const p = this.piece;
    this.beat = 60 / p.bpm;
    this.step = this.beat / 4;
    this.barLength = this.beat * 4;
    this.out = ctx.createGain();
    this.out.gain.value = 0.0001;
    this.out.connect(musicBus);
    const bus = (level, tone) => {
      const g = ctx.createGain();
      g.gain.value = level;
      if (tone) {
        const lp = ctx.createBiquadFilter();
        lp.type = 'lowpass'; lp.frequency.value = tone; lp.Q.value = 0.4;
        g.connect(lp).connect(this.out);
      } else g.connect(this.out);
      return g;
    };
    this.ep = bus(p.levels.ep, 2600);
    this.pluck = bus(p.levels.pluck, 3600);
    this.bass = bus(p.levels.bass, 600);
    this.drums = bus(p.levels.drums, 6000);
    // Electric-piano tremolo and a slow tape wobble (a few cents), both very gentle.
    this.trem = ctx.createOscillator();
    this.trem.frequency.value = 4.2;
    const depth = ctx.createGain();
    depth.gain.value = 0.12;
    this.trem.connect(depth).connect(this.ep.gain);
    this.wowOsc = ctx.createOscillator();
    this.wowOsc.frequency.value = 0.33;
    this.wow = ctx.createGain();
    this.wow.gain.value = 4;
    this.wowOsc.connect(this.wow);
    this.trem.start(); this.wowOsc.start();
    this.bar = 0;
    this.lastMelody = null;
    this.nextBar = ctx.currentTime + 0.08;
    this.stopping = false;
    clearTimeout(this.cleanup);
  }

  get alive() { return Boolean(this.out); }

  schedule() {
    if (!this.out || this.stopping) return;
    // After a pause (revived from a fade-out), continue from now instead of catching up on missed bars.
    if (this.nextBar < ctx.currentTime) this.nextBar = ctx.currentTime + 0.05;
    while (this.nextBar < ctx.currentTime + LOOKAHEAD) {
      const t0 = this.nextBar;
      const swing = this.piece.swing * this.step;
      const at = s => t0 + s * this.step + (s % 2 ? swing : 0);
      this.piece.bar(this, this.bar % this.piece.bars, Math.floor(this.bar / this.piece.bars), at);
      this.bar += 1;
      this.nextBar = t0 + this.barLength;
    }
  }

  fadeIn(seconds) {
    if (!this.out) this.start();
    this.stopping = false;
    clearTimeout(this.cleanup);
    glide(this.out.gain, 1, seconds);
    this.schedule();
  }

  fadeOut(seconds) {
    if (!this.out || this.stopping) return;
    this.stopping = true;            // no new bars; notes already scheduled fade with the gain
    glide(this.out.gain, 0.0001, seconds);
    const out = this.out, trem = this.trem, wowOsc = this.wowOsc;
    this.cleanup = setTimeout(() => {
      if (this.out !== out || !this.stopping) return;
      trem.stop(); wowOsc.stop();
      out.disconnect();
      this.out = null;
    }, (seconds + 3) * 1000);
  }
}
tracks.calm = new Track('calm', calm);
tracks.focus = new Track('focus', focus);

function startClock() {
  if (timer) return;
  timer = setInterval(() => {
    if (!running()) return;
    for (const t of Object.values(tracks)) t.schedule();
  }, 60);
}

/** Plays the piece for the current page (crossfading) or fades everything out. */
function syncMusic(fade = CROSSFADE) {
  if (!ctx) return;
  const want = musicWanted() && running() && !hold && !hiddenPause ? scene : null;
  for (const [name, t] of Object.entries(tracks)) {
    if (name === want) {
      // A piece that was fading out is revived where it is, so two pieces never pile up.
      if (!t.alive || t.stopping) t.fadeIn(t.alive ? fade : Math.max(fade, 0.8));
    } else if (t.alive) {
      t.fadeOut(fade);
    }
  }
  if (want) {
    glide(musicBus.gain, musicLevel(), TOGGLE_FADE);
    startClock();
  }
  updateUi();
}

// ------------------------------------------------------------------ effects
function marimba(note, time, peak) {
  const f = midi(note);
  const { g } = envGain(sfxBus, time, peak, 0.002, 0.085);
  const parts = [[1, 1, 0.085], [3.98, 0.16, 0.03], [9.9, 0.05, 0.012]];
  for (const [ratio, level, decay] of parts) {
    const o = ctx.createOscillator();
    o.frequency.value = f * ratio;
    const pg = ctx.createGain();
    pg.gain.setValueAtTime(level, time);
    pg.gain.setTargetAtTime(0.0001, time, decay);
    o.connect(pg).connect(g);
    o.start(time); o.stop(time + 0.7);
  }
}

function softTone(note, time, peak) {
  const f = midi(note);
  const { g } = envGain(sfxBus, time, peak, 0.012, 0.11);
  const lp = ctx.createBiquadFilter();
  lp.type = 'lowpass'; lp.frequency.value = 1400; lp.Q.value = 0.3;
  lp.connect(g);
  const o = ctx.createOscillator();
  o.type = 'triangle';
  o.frequency.value = f;
  const o2 = ctx.createOscillator();
  o2.frequency.value = f;
  o.connect(lp); o2.connect(lp);
  for (const x of [o, o2]) { x.start(time); x.stop(time + 0.8); }
}

let breezeNode = null;
function breeze() {
  if (!running() || !sfxOn()) return false;
  const t = ctx.currentTime + 0.02;
  const out = ctx.createGain();
  out.gain.setValueAtTime(0.0001, t);
  out.gain.linearRampToValueAtTime(0.34, t + 0.5);       // rises with the title
  out.gain.linearRampToValueAtTime(0.16, t + 0.78);
  out.gain.linearRampToValueAtTime(0.0001, t + 1.15);    // and drifts away
  const pan = ctx.createStereoPanner ? ctx.createStereoPanner() : null;
  if (pan) {
    pan.pan.setValueAtTime(-0.45, t);
    pan.pan.linearRampToValueAtTime(0.4, t + 1.15);
    out.connect(pan).connect(sfxBus);
  } else out.connect(sfxBus);
  const layer = (freq, q, level, sweep) => {
    const bp = ctx.createBiquadFilter();
    bp.type = 'bandpass'; bp.Q.value = q;
    bp.frequency.setValueAtTime(freq, t);
    bp.frequency.linearRampToValueAtTime(freq * sweep, t + 0.55);
    bp.frequency.linearRampToValueAtTime(freq * 0.8, t + 1.15);
    const lp = ctx.createBiquadFilter();
    lp.type = 'lowpass'; lp.frequency.value = 2400;
    const g = ctx.createGain();
    g.gain.value = level;
    const src = ctx.createBufferSource();
    src.buffer = noiseBuffer;
    src.connect(bp).connect(lp).connect(g).connect(out);
    src.start(t, Math.random()); src.stop(t + 1.25);
  };
  layer(420, 0.6, 1, 2.1);      // the body of the gust
  layer(1500, 1.4, 0.22, 1.5);  // grass rustle on top
  breezeNode = out;
  setTimeout(() => { if (breezeNode === out) breezeNode = null; }, 1300);
  return true;
}

// ------------------------------------------------------------------ home title: one breeze per visit
let breezeState = 'idle';     // idle → waiting (title running, audio blocked) → done
let breezeWindowEnd = 0;
if (root.classList.contains('hero-opening')) {
  hold = true;
  const watch = new MutationObserver(() => {
    if (root.classList.contains('hero-opening-playing') && breezeState === 'idle') {
      breezeState = 'scheduled';
      breezeWindowEnd = performance.now() + 3600;          // until the whole title has landed
      setTimeout(() => {
        if (breezeState !== 'scheduled') return;
        breezeState = breeze() ? 'done' : 'waiting';
      }, 2100);                                            // as "Smart" starts to rise (styles.css: --smart-delay)
    }
    if (!root.classList.contains('hero-opening')) {
      watch.disconnect();
      if (breezeState === 'scheduled') breezeState = 'done';   // title skipped (page change) before the breeze
      releaseHold();
    }
  });
  watch.observe(root, { attributes: true, attributeFilter: ['class'] });
}

function releaseHold() {
  if (!hold) return;
  hold = false;
  syncMusic(1.2);
}

// ------------------------------------------------------------------ unlocking, tab visibility
function unlock() {
  if (!audio()) return Promise.resolve();
  if (ctx.state === 'running') return Promise.resolve();
  hiddenPause = false;
  return ctx.resume().catch(() => {});
}

function onStateChange() {
  if (running()) {
    if (breezeState === 'waiting' && performance.now() < breezeWindowEnd) breezeState = breeze() ? 'done' : 'waiting';
    syncMusic(TOGGLE_FADE);
  }
  updateUi();
}

// Browsers only allow sound after the visitor has interacted with the page (autoplay rule), unless the
// site is allowed to play sound. So the music starts by itself on the first click, tap or key press anywhere.
function firstGesture(event) {
  if (running()) return;
  if (event.target.closest?.('[data-sound-toggle], [data-sound-welcome]')) return;   // these unlock themselves
  if (!musicWanted() && !sfxOn()) return;
  if (event.type === 'keydown' && ['Shift', 'Control', 'Alt', 'Meta', 'Tab', 'Escape'].includes(event.key)) return;
  unlock();
}
for (const type of ['pointerdown', 'touchend', 'mousedown', 'keydown', 'click']) {
  document.addEventListener(type, firstGesture, true);
}

document.addEventListener('visibilitychange', () => {
  if (!ctx) return;
  if (document.hidden) {
    if (ctx.state !== 'running') return;
    hiddenPause = true;
    glide(musicBus.gain, 0.0001, 0.25);
    setTimeout(() => { if (document.hidden && hiddenPause) ctx.suspend(); }, 300);
  } else if (hiddenPause) {
    hiddenPause = false;
    const resumed = ctx.state === 'running' ? Promise.resolve() : ctx.resume();
    resumed.then(() => syncMusic(TOGGLE_FADE), () => updateUi());
  }
});

// ------------------------------------------------------------------ preferences and controls
function save() {
  localStorage.setItem('sq.music', prefs.music ? 'on' : 'off');
  localStorage.setItem('sq.musicVolume', String(prefs.musicVolume));
  localStorage.setItem('sq.sfxVolume', String(prefs.sfxVolume));
  localStorage.removeItem('sq.sfx');
}

/** The speaker button: music on (fade in the piece for this page) or off (fade out). */
function setMusic(on) {
  prefs.music = on;
  if (on && prefs.musicVolume === 0) prefs.musicVolume = DEFAULT_MUSIC;   // "on" must be audible
  save();
  if (on) {
    hold = false;                 // an explicit "on" never waits for the title
    audio();
    unlock().then(() => syncMusic(TOGGLE_FADE));
    syncMusic(TOGGLE_FADE);
  } else if (ctx) {
    glide(musicBus.gain, 0.0001, TOGGLE_FADE);
    for (const t of Object.values(tracks)) t.fadeOut(TOGGLE_FADE);
  }
  updateUi();
}

/** Music slider (0-100). Moving it above 0 also turns the music on; 0 silences it. */
function setMusicVolume(value) {
  prefs.musicVolume = value;
  if (value > 0) prefs.music = true;
  save();
  audio();
  unlock();
  hold = false;
  if (running() && musicWanted() && scene) {
    if (Object.values(tracks).some(t => t.alive && !t.stopping)) glide(musicBus.gain, musicLevel(), 0.12);
    else syncMusic(TOGGLE_FADE);
  } else if (ctx && !musicWanted()) {
    glide(musicBus.gain, 0.0001, 0.3);
    for (const t of Object.values(tracks)) t.fadeOut(0.3);
  }
  updateUi();
}

/** Effects slider (0-100). */
function setSfxVolume(value) {
  prefs.sfxVolume = value;
  save();
  if (!audio()) return;
  unlock();
  glide(sfxBus.gain, sfxLevel(), 0.08);
  if (!sfxOn() && breezeNode) glide(breezeNode.gain, 0.0001, 0.25);
  updateUi();
}

/** True when music is actually audible now (on, volume above 0, allowed by the browser, tab visible). */
function musicPlaying() {
  return musicWanted() && running() && !hiddenPause && !document.hidden;
}

function toggleState() {
  const on = musicPlaying();
  return { on, label: on ? 'Turn background music off' : 'Turn background music on' };
}

function updateUi() {
  const { on, label } = toggleState();
  for (const b of document.querySelectorAll('[data-sound-toggle]')) {
    b.dataset.state = on ? 'on' : 'off';
    b.setAttribute('aria-label', label);
    b.title = label;
    b.innerHTML = icon(on ? 'volume' : 'volume-off', 19);
  }
  for (const input of document.querySelectorAll('[data-sound-volume]')) {
    const value = input.dataset.soundVolume === 'music' ? prefs.musicVolume : prefs.sfxVolume;
    if (input.valueAsNumber !== value) input.value = value;
    input.style.setProperty('--glass-level', value / 100);
    const out = document.getElementById(input.id + '-value');
    if (out) out.value = value + '%';
    input.setAttribute('aria-valuetext', value === 0 ? 'Off' : value + '%');
  }
  for (const note of document.querySelectorAll('[data-sound-note]')) {
    note.textContent = (musicWanted() || sfxOn()) && !running()
      ? 'Sound starts after your first click or key press on the page (a browser rule).' : '';
  }
}

document.addEventListener('input', event => {
  const input = event.target.closest?.('[data-sound-volume]');
  if (!input) return;
  const value = Math.max(0, Math.min(100, Math.round(input.valueAsNumber)));
  if (input.dataset.soundVolume === 'music') setMusicVolume(value);
  else setSfxVolume(value);
});

// Letting go of the effects slider plays the "correct" chime once, so the new level can be heard.
document.addEventListener('change', event => {
  const input = event.target.closest?.('[data-sound-volume="sfx"]');
  if (input && sfxOn()) setTimeout(() => sound.correct(), 60);
});

document.addEventListener('click', event => {
  const button = event.target.closest('[data-sound-toggle]');
  if (!button) return;
  event.preventDefault();
  if (musicPlaying()) setMusic(false);
  else setMusic(true);
});


// ------------------------------------------------------------------ public API
export const sound = {
  /** 'calm' for normal pages, 'focus' while answering. The same piece keeps playing across pages. */
  setScene(name) {
    if (scene === name) return;
    scene = name;
    syncMusic(CROSSFADE);
  },
  /** Two light rising notes (about 0.45 s). Call once, when the page shows the confirmed result. */
  correct() {
    if (!sfxOn() || !running()) return;
    const t = ctx.currentTime + 0.01;
    marimba(81, t, 0.5);
    marimba(88, t + 0.12, 0.46);
  },
  /** Two soft falling notes (about 0.5 s): "try again". */
  wrong() {
    if (!sfxOn() || !running()) return;
    const t = ctx.currentTime + 0.01;
    softTone(74, t, 0.26);
    softTone(69, t + 0.16, 0.23);
  },
  toggleButton() {
    const { on, label } = toggleState();
    return `<button type="button" class="icon-button sound-toggle" data-sound-toggle data-state="${on ? 'on' : 'off'}" aria-label="${label}" title="${label}">${icon(on ? 'volume' : 'volume-off', 19)}</button>`;
  },
  refresh: updateUi,
  /** For testing in the browser console: current state, no side effects. */
  debug() {
    return {
      context: ctx ? ctx.state : 'none', prefs: { ...prefs }, scene, hold, hiddenPause, breeze: breezeState,
      playing: Object.entries(tracks).filter(([, t]) => t.alive && !t.stopping).map(([n]) => n),
      fading: Object.entries(tracks).filter(([, t]) => t.alive && t.stopping).map(([n]) => n),
      musicLevel: musicBus ? musicBus.gain.value : 0,
    };
  },
  /** For testing: taps the master output so loudness can be measured. */
  analyser() {
    if (!audio()) return null;
    const a = ctx.createAnalyser();
    a.fftSize = 2048;
    master.connect(a);
    return a;
  },
};

// ------------------------------------------------------------------ welcome screen
// Browsers only play sound after the visitor's first click. So when the site opens and sound is blocked,
// a welcome screen asks the visitor to enter; that click starts the music (and, on the home page, the title
// and its breeze). When the browser already allows sound, the screen is skipped.
let welcome = null;

function openGate() {
  if (!root.classList.contains('sound-gate')) return;
  root.classList.remove('sound-gate');
  for (const id of ['landing', 'workspace', 'arcade-dock']) document.getElementById(id)?.removeAttribute('inert');
}

function closeWelcome(withMusic) {
  if (!welcome) return;
  const screen = welcome;
  welcome = null;
  if (withMusic) {
    hold = hold && root.classList.contains('hero-opening');   // on the home page the music still follows the title
    unlock();                                                // inside the click: the browser allows it
  } else {
    prefs.music = false;                                     // "Enter without music": effects only
    save();
    if (sfxOn()) unlock();
  }
  screen.classList.add('is-leaving');
  openGate();
  updateUi();
  setTimeout(() => screen.remove(), 450);
  if (!document.getElementById('workspace')?.hidden) document.getElementById('workspace-main')?.focus({ preventScroll: true });
}

function showWelcome() {
  if (welcome || !root.classList.contains('sound-gate')) return;
  welcome = document.createElement('div');
  welcome.className = 'sound-welcome';
  welcome.dataset.soundWelcome = '';
  welcome.setAttribute('role', 'dialog');
  welcome.setAttribute('aria-modal', 'true');
  welcome.setAttribute('aria-labelledby', 'sound-welcome-title');
  welcome.setAttribute('aria-describedby', 'sound-welcome-text');
  welcome.innerHTML = `
    <div class="sound-welcome-card">
      <img class="sound-welcome-sheep" src="assets/login-sheep-portrait.webp" alt="" width="640" height="800">
      <h1 id="sound-welcome-title">Welcome to the meadow</h1>
      <p id="sound-welcome-text">A calm lo-fi soundtrack plays while you study. Headphones recommended.</p>
      <button type="button" class="button button-primary sound-welcome-enter" data-welcome="music">${icon('volume', 18)} Enter SmartQuiz</button>
      <button type="button" class="button button-text sound-welcome-quiet" data-welcome="quiet">Enter without music</button>
      <p class="sound-welcome-hint">Change the volume any time with the sliders button at the top.</p>
    </div>`;
  welcome.addEventListener('click', event => {
    const choice = event.target.closest('[data-welcome]');
    if (choice) closeWelcome(choice.dataset.welcome === 'music');
  });
  welcome.addEventListener('keydown', event => {
    if (event.key === 'Escape') { event.preventDefault(); closeWelcome(false); }
    if (event.key === 'Tab') {                               // keep focus inside the two buttons
      const buttons = [...welcome.querySelectorAll('button')];
      const index = buttons.indexOf(document.activeElement);
      event.preventDefault();
      buttons[(index + (event.shiftKey ? buttons.length - 1 : 1)) % buttons.length].focus();
    }
  });
  for (const id of ['landing', 'workspace', 'arcade-dock']) document.getElementById(id)?.setAttribute('inert', '');
  document.body.append(welcome);
  welcome.querySelector('.sound-welcome-enter').focus({ preventScroll: true });
}

// Try to start right away. This works when the browser allows sound for the site (a returning visitor,
// or "Sound: Allow" in site settings); otherwise the welcome screen appears.
// Testing aid: localStorage "sq.testBlockedAutoplay" = "1" behaves like a browser that blocks sound on load.
const testBlocked = localStorage.getItem('sq.testBlockedAutoplay') === '1';
if (audio() && (musicWanted() || sfxOn())) {
  if (testBlocked) ctx.suspend().catch(() => {});
  else ctx.resume().catch(() => {});
  if (root.classList.contains('sound-gate')) {
    // Only music needs the screen; with music off, effects simply start on the first click.
    const decide = () => (running() || !musicWanted() ? openGate() : showWelcome());
    setTimeout(decide, 250);
  }
} else {
  openGate();
}
ctx?.addEventListener('statechange', () => { if (running() && !welcome) openGate(); });
updateUi();
