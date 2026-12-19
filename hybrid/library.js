export function restore(data) {
  if (data.format !== "groovio" || data.version !== 1)
    throw Error("Unsupported library backup");
  const tracks = data.tracks
    .filter(
      (t) => /^yt:[a-zA-Z0-9_-]{11}$/.test(t.id) && typeof t.title === "string",
    )
    .map((t) => ({
      id: t.id,
      title: t.title,
      artist: String(t.artist || "Unknown artist"),
      cover:
        typeof t.art === "string" && t.art.startsWith("https://")
          ? t.art
          : null,
    }));
  const ids = new Set(tracks.map((t) => t.id));
  const lists = Object.create(null);
  for (const p of data.playlists) {
    let name = String(p.name || "Playlist");
    while (Object.hasOwn(lists, name)) name += " (copy)";
    lists[name] = data.entries
      .filter((t) => t.playlist === p.id && ids.has(t.id))
      .sort((a, b) => a.position - b.position)
      .map((t) => t.id);
  }
  return {
    tracks,
    lists,
    likes: data.likes.filter((x) => ids.has(x.id)).map((x) => x.id),
    events: (data.history || [])
      .filter((x) => ids.has(x.id) && Number.isFinite(x.at))
      .map(({ id, at }) => ({ id, at })),
    missing: data.tracks.length - tracks.length,
  };
}
export function backup(tracks, likes, lists, events) {
  const saved = tracks.filter((t) => t.id.startsWith("yt:"));
  const ids = new Set(saved.map((t) => t.id));
  const names = Object.keys(lists);
  return {
    format: "groovio",
    version: 1,
    tracks: saved.map((t) => ({
      id: t.id,
      title: t.title,
      artist: t.artist,
      art: t.cover || "",
    })),
    likes: likes
      .filter((id) => ids.has(id))
      .map((id) => ({ id, at: Date.now() })),
    playlists: names.map((name, id) => ({ name, id, at: Date.now() })),
    entries: names.flatMap((name, playlist) =>
      lists[name]
        .filter((id) => ids.has(id))
        .map((id, position) => ({ playlist, id, position })),
    ),
    history: events.filter((t) => ids.has(t.id)),
  };
}
