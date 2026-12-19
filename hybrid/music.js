export function lyrics(raw) {
  const seconds = (_, m, s) => Number(m) * 60 + Number(s);
  return raw
    .split(/\r?\n/)
    .flatMap((line) => {
      const tags = [...line.matchAll(/\[(\d+):(\d+(?:\.\d+)?)\]/g)];
      const body = line.replace(/\[.*?\]/g, "").trim();
      const words = [...body.matchAll(/<(\d+):(\d+(?:\.\d+)?)>([^<]*)/g)].map(
        (m) => ({ at: seconds(...m), text: m[3] }),
      );
      return tags.map((m) => ({
        at: seconds(...m),
        text: body.replace(/<.*?>/g, ""),
        words,
      }));
    })
    .sort((a, b) => a.at - b.at);
}
export function mix(tracks, events, likes, random = Math.random) {
  const recent = events.slice(-8).map((x) => x.id);
  const score = (t) =>
    ((likes.includes(t.id) ? 2 : 1) * random()) /
    (recent.includes(t.id) ? 5 : 1);
  const pool = tracks
    .map((t) => ({ ...t, score: score(t) }))
    .sort((a, b) => b.score - a.score);
  const order = [];
  while (pool.length) {
    const i = pool.findIndex((t) => t.artist !== order.at(-1)?.artist);
    order.push(pool.splice(Math.max(0, i), 1)[0]);
  }
  return order.map((t) => t.id);
}
export function stats(events, year) {
  const counts = new Map();
  for (const e of events)
    if (!year || new Date(e.at).getFullYear() === year)
      counts.set(e.id, (counts.get(e.id) || 0) + 1);
  return [...counts].sort((a, b) => b[1] - a[1]);
}
export function fade(t, duration, limit) {
  const span = Math.min(limit, duration / 3);
  return !span || !Number.isFinite(duration)
    ? 0
    : Math.min(1, Math.max(0, 1 - (duration - t) / span));
}
