import { request, stream } from "./catalogue";
import { fade } from "./music.js";
export class Deck {
  constructor(update, record, problem) {
    this.update = update;
    this.record = record;
    this.problem = problem;
    this.queue = [];
    this.index = -1;
    this.repeat = 0;
    this.token = 0;
    this.nodes = [0, 1].map(() => ({ audio: new Audio() }));
    this.active = this.nodes[0];
    this.timer = setInterval(() => this.tick(), 100);
  }
  configure(p) {
    this.p = p;
    for (const n of this.nodes) {
      n.audio.preservesPitch = !p.link;
      n.audio.playbackRate = p.speed;
      n.filters?.forEach((f, i) => (f.gain.value = p.eq[i]));
    }
  }
  init() {
    if (!this.ctx) {
      this.ctx = new AudioContext();
      for (const n of this.nodes) {
        let src = this.ctx.createMediaElementSource(n.audio);
        n.filters = [80, 250, 1000, 4000, 12000].map((hz) => {
          const f = this.ctx.createBiquadFilter();
          f.type = "peaking";
          f.frequency.value = hz;
          src.connect(f);
          src = f;
          return f;
        });
        n.g = this.ctx.createGain();
        src.connect(n.g);
        n.g.connect(this.ctx.destination);
      }
      this.configure(this.p);
    }
    this.ctx.resume();
  }
  get other() {
    return this.nodes.find((n) => n !== this.active);
  }
  get next() {
    return this.repeat === 2
      ? this.index
      : this.index + 1 < this.queue.length
        ? this.index + 1
        : this.repeat
          ? 0
          : -1;
  }
  enqueue(id, next) {
    const old = this.next;
    this.queue = [...this.queue];
    this.queue.splice(next ? this.index + 1 : this.queue.length, 0, id);
    if (next || old < 0) {
      this.blend = false;
      this.active.g.gain.value = 1;
      this.load(this.other, this.next);
    }
  }
  load(n, i) {
    const t = this.tracks.find((x) => x.id === this.queue[i]);
    if (!t) return;
    n.audio.pause();
    n.audio.crossOrigin = "anonymous";
    n.audio.onerror = () => {
      if (n === this.active)
        this.problem(
          "Cannot play " + t.title + ". Retry or choose another song.",
        );
    };
    if (t.url) n.audio.src = t.url;
    else if (this.base) n.audio.src = stream(this.base, t);
    else {
      n.audio.removeAttribute("src");
      n.audio.load();
    }
    n.audio.onloadedmetadata = () => {
      if (t.spoken) {
        const at = Number(localStorage.getItem("resume:" + t.id));
        if (at > 5 && at < n.audio.duration - 10) n.audio.currentTime = at;
      }
      if (!t.file && !t.spoken && t.id.startsWith("yt:") && this.base)
        request("format", t.id.slice(3))
          .then(({ codec, bitrate }) => {
            if (n.track === t)
              n.info = [
                codec,
                bitrate > 0 &&
                  Math.round(bitrate > 1500 ? bitrate / 1000 : bitrate) + "K",
              ]
                .filter(Boolean)
                .join(" · ");
          })
          .catch(() => {});
    };
    n.info = "";
    n.audio.playbackRate = this.p.speed;
    n.track = t;
    n.g.gain.value = 0;
  }
  async start(queue, index = 0) {
    if (!queue[index]) return;
    const t = this.tracks.find((t) => t.id === queue[index]);
    if (!t || (!t.url && !this.base))
      return this.problem("Track unavailable offline or catalogue starting.");
    this.init();
    this.token++;
    this.queue = queue;
    this.index = index;
    this.other.audio.pause();
    this.blend = false;
    this.load(this.active, index);
    this.active.g.gain.value = 1;
    this.announce();
    this.toggle();
    this.tick();
  }
  announce() {
    this.logged = false;
    const t = this.active.track;
    if (navigator.mediaSession)
      navigator.mediaSession.metadata = new MediaMetadata({
        title: t.title,
        artist: t.artist,
        artwork: t.cover ? [{ src: t.cover }] : [],
      });
    if (this.next >= 0) this.load(this.other, this.next);
  }
  toggle() {
    if (!this.active.track) return;
    const play = this.active.audio.paused;
    if (play) this.init();
    for (const n of this.nodes)
      if (n === this.active || this.blend) {
        if (play)
          n.audio.play().catch((e) => {
            if (e.name !== "AbortError")
              this.problem("Playback failed. Check the file format.");
          });
        else n.audio.pause();
      }
  }
  seek(t) {
    if (this.blend) {
      this.other.audio.pause();
      this.blend = false;
      this.active.g.gain.value = 1;
      this.announce();
    }
    this.active.audio.currentTime = t;
  }
  tick() {
    const n = this.active,
      a = n.audio;
    if (!n.track) return;
    const time = a.currentTime,
      d = a.duration || 0;
    if (
      n.track.spoken &&
      d &&
      (a.ended || Math.floor(time / 5) !== this.lastSaved)
    ) {
      this.lastSaved = Math.floor(time / 5);
      try {
        localStorage.setItem(
          "resume:" + n.track.id,
          String(a.ended ? 0 : time),
        );
      } catch {}
    }
    if (this.until && Date.now() >= this.until) {
      this.until = 0;
      this.nodes.forEach((x) => x.audio.pause());
    }
    if (!this.logged && !a.paused && time >= Math.min(15, d / 2) && d) {
      this.logged = true;
      this.record(n.track.id);
    }
    const f = fade(time, d, this.p.fade);
    if (this.next >= 0) {
      if (
        !a.paused &&
        f > 0 &&
        !this.blend &&
        this.other.audio.readyState >= 2
      ) {
        this.blend = true;
        this.other.audio.play().catch(() => {
          this.blend = false;
          n.g.gain.value = 1;
        });
      }
      if (this.blend) {
        n.g.gain.value = 1 - f;
        this.other.g.gain.value = f;
      }
      if (a.ended) {
        if (!this.blend) return this.start(this.queue, this.next);
        const i = this.next;
        this.active = this.other;
        this.index = i;
        this.active.g.gain.value = 1;
        this.blend = false;
        this.announce();
      }
    }
    this.update({ info: n.info, id: n.track.id, time, d, playing: !a.paused });
  }
}
