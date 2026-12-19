import { endpoint, available, request, download } from "./catalogue";
import { backup, restore } from "./library";
import { FolderOpen, MoreHorizontal } from "lucide-react";
import Room from "./Room";
import React, { useState, useEffect, useMemo, useRef } from "react";
import { createRoot } from "react-dom/client";
import {
  Home,
  Search,
  Library,
  Settings,
  Heart,
  Play,
  Pause,
  SkipBack,
  SkipForward,
  Shuffle,
  Repeat,
  Repeat1,
  ListMusic,
  ChevronDown,
  Plus,
  ChartNoAxesColumn,
  Mic2,
  Disc3,
  Radio,
  Car,
} from "lucide-react";
import { openDB } from "idb";
import { parseBlob } from "music-metadata";
import { Deck } from "./audio";
import { lyrics, mix, stats } from "./music";
import "./style.css";
const db = openDB("groovio", 2, {
  upgrade(d) {
    d.createObjectStore("appearance");
    if (!d.objectStoreNames.contains("tracks"))
      d.createObjectStore("tracks", { keyPath: "id" });
  },
});
const clock = (s) =>
  Math.floor(s / 60) + ":" + String(Math.floor(s % 60)).padStart(2, "0");
const hydrate = (t) =>
  !t.file
    ? t
    : {
        ...t,
        url: URL.createObjectURL(t.file),
        cover: t.art ? URL.createObjectURL(t.art) : t.cover,
      };
const save = (k, v) => localStorage.setItem(k, JSON.stringify(v));
function stored(k, initial) {
  const [v, set] = useState(
    () => JSON.parse(localStorage.getItem(k)) ?? initial,
  );
  useEffect(() => {
    try {
      save(k, v);
    } catch {
      alert("Storage full. Recent changes may not persist.");
    }
  }, [v]);
  return [v, set];
}
function Cover({ t }) {
  return t?.cover ? (
    <img className="cover" src={t.cover} alt="" />
  ) : (
    <div className="cover">
      <Disc3 size="55%" />
    </div>
  );
}
function Btn({ name, act, Icon, on }) {
  return (
    <button
      title={name}
      aria-label={name}
      className={on ? "on" : ""}
      onClick={act}
    >
      <Icon />
    </button>
  );
}
function App() {
  const [tracks, setTracks] = useState([]),
    [page, go] = useState("Home"),
    [query, search] = useState(""),
    [msg, tell] = useState(""),
    [full, show] = useState(""),
    [list, choose] = useState(""),
    [s, set] = useState({ time: 0, d: 0 });
  const [prefs, change] = stored("prefs", {
    speed: 1,
    link: false,
    eq: [0, 0, 0, 0, 0],
    fade: 4,
    color: "#ff7a45",
  });
  const [events, history] = stored("history", []),
    [likes, like] = stored("likes", []),
    [lists, edit] = stored("lists", {}),
    [texts, write] = stored("lrc", {});
  const input = useRef(),
    line = useRef(),
    touch = useRef();
  const deck = useMemo(
    () =>
      new Deck(
        set,
        (id) => history((h) => [...h, { id, at: Date.now() }]),
        tell,
      ),
    [],
  );
  const [kind, category] = useState("songs"),
    [result, results] = useState([]),
    [albums, collections] = useState([]),
    [heading, label] = useState(""),
    [busy, working] = useState(false),
    [job, progress] = useState(null);
  const task = useRef(0),
    transfer = useRef(),
    [network, online] = useState(navigator.onLine);
  const offline = prefs.offline || !network;
  const [engine, connect] = useState("");
  useEffect(() => {
    const refresh = () => online(navigator.onLine);
    window.addEventListener("online", refresh);
    window.addEventListener("offline", refresh);
    if (available)
      endpoint()
        .then(connect)
        .catch(() => tell("Catalogue could not start"));
    return () => {
      window.removeEventListener("online", refresh);
      window.removeEventListener("offline", refresh);
    };
  }, []);
  deck.base = offline ? "" : engine;
  async function remember(items) {
    const d = await db;
    const tx = d.transaction("tracks", "readwrite");
    for (const t of items)
      if (!(await tx.store.getKey(t.id))) await tx.store.put(t);
    await tx.done;
    setTracks((prev) => [
      ...new Map([...items, ...prev].map((t) => [t.id, t])).values(),
    ]);
  }
  async function discover(action, term, title = term) {
    if (offline) return tell("Online discovery is off");
    if (!available)
      return tell("Online discovery needs the Android or desktop build.");
    const token = ++task.current;
    go("Search");
    working(true);
    results([]);
    collections([]);
    label(title);
    search(["related", "collection", "chart"].includes(action) ? "" : term);
    try {
      const response = await request(action, term);
      if (task.current !== token) return;
      const items = response.songs ?? response;
      collections(response.albums ?? items.filter((t) => t.url));
      const songs = items
        .filter((t) => t.id)
        .map((t) => ({ ...t, spoken: action === "spoken" }));
      if (songs.length) {
        await remember(songs);
        if (task.current === token) results(songs.map((t) => t.id));
      }
      const pending = items.filter((t) => t.match);
      let matched = 0;
      for (const [i, item] of pending.entries()) {
        if (task.current !== token) return;
        label(title + " · Matching " + (i + 1) + " / " + pending.length);
        const found = await request("match", JSON.stringify(item)).catch(
          () => [],
        );
        if (task.current !== token) return;
        if (found.length) {
          await remember(found);
          results((old) => [...old, found[0].id]);
          matched++;
        }
      }
      if (pending.length && task.current === token)
        label(title + " · " + matched + " of " + pending.length + " matched");
    } catch (e) {
      if (token === task.current) tell(e.message);
    } finally {
      if (token === task.current) working(false);
    }
  }
  async function getFiles(order) {
    if (transfer.current || offline)
      return tell("Check connection or wait for the current download.");
    const controller = new AbortController();
    transfer.current = controller;
    let failed = 0;
    try {
      for (const id of new Set(order)) {
        const t = track(id);
        if (!t || t.file || controller.signal.aborted) continue;
        try {
          progress(t.title + " · 0%");
          const file = await download(t, controller.signal, (n) =>
            progress(t.title + " · " + n + "%"),
          );
          const { format: f } = await parseBlob(file);
          if (!f.codec && !f.container) throw Error("Invalid audio");
          const item = {
            ...t,
            file,
            info: [
              f.codec,
              f.bitrate && Math.round(f.bitrate / 1000) + "K",
              f.sampleRate && f.sampleRate / 1000 + "kHz",
            ]
              .filter(Boolean)
              .join(" · "),
          };
          await (await db).put("tracks", item);
          const h = hydrate(item);
          setTracks((all) => all.map((x) => (x.id === id ? h : x)));
        } catch {
          failed++;
        }
      }
      tell(
        controller.signal.aborted
          ? "Cancelled"
          : failed
            ? failed + " downloads failed"
            : "Saved to Your music",
      );
    } finally {
      transfer.current = null;
      progress(null);
    }
  }
  async function restoreFile(file) {
    try {
      if (!file || file.size > 8388608)
        throw Error("Choose a Groovio backup under 8 MB");
      const data = restore(JSON.parse(await file.text()));
      await remember(data.tracks);
      like((prev) => [...new Set([...prev, ...data.likes])]);
      edit((prev) => {
        const merged = { ...prev };
        for (const [name, order] of Object.entries(data.lists)) {
          let key = name;
          while (Object.hasOwn(merged, key)) key += " (imported)";
          Object.defineProperty(merged, key, {
            value: order,
            enumerable: true,
            configurable: true,
            writable: true,
          });
        }
        return merged;
      });
      history((prev) =>
        [
          ...new Map(
            [...prev, ...data.events].map((e) => [e.id + ":" + e.at, e]),
          ).values(),
        ].sort((a, b) => a.at - b.at),
      );
      tell(
        data.tracks.length +
          " tracks restored. " +
          data.missing +
          " local files need reimporting.",
      );
    } catch (e) {
      tell("Restore failed. " + e.message);
    }
  }

  deck.tracks = tracks;
  const pref = (x) => change({ ...prefs, ...x });
  useEffect(() => deck.configure(prefs), [prefs]);
  useEffect(() => {
    db.then((d) => d.getAll("tracks"))
      .then((rows) => setTracks(rows.map(hydrate)))
      .catch(() => tell("Storage unavailable"));
    for (const [key, fn] of Object.entries({
      play: () => {
        if (deck.active.audio.paused) deck.toggle();
      },
      pause: () => {
        if (!deck.active.audio.paused) deck.toggle();
      },
      nexttrack: () => skip(1),
      previoustrack: () => skip(-1),
    }))
      try {
        navigator.mediaSession.setActionHandler(key, fn);
      } catch {}
  }, []);
  async function add(files) {
    for (const file of files) {
      const id = JSON.stringify([file.name, file.size, file.lastModified]);
      try {
        if (await (await db).get("tracks", id)) continue;
        tell("Importing " + file.name);
        const { common: c, format: f } = await parseBlob(file).catch(() => ({
          common: {},
          format: {},
        }));
        const art = c.picture?.find((p) =>
          /^image\/(jpeg|png|webp)$/.test(p.format),
        );
        const t = {
          id,
          file,
          title: c.title || file.name.replace(/\.[^.]*$/, ""),
          artist: c.artist || "Unknown artist",
          art: art && new Blob([art.data], { type: art.format }),
          info: [
            f.codec,
            f.bitrate && Math.round(f.bitrate / 1000) + "K",
            f.sampleRate && f.sampleRate / 1000 + "kHz",
          ]
            .filter(Boolean)
            .join(" · "),
        };
        await (await db).put("tracks", t);
        const item = hydrate(t);
        setTracks((a) => [...a, item]);
        tell("");
      } catch {
        tell("Could not store " + file.name);
        break;
      }
    }
  }
  const track = (id) => tracks.find((t) => t.id === id),
    now = track(s.id);
  const skip = (dir) =>
    deck.start(
      deck.queue,
      (deck.index + dir + deck.queue.length) % deck.queue.length,
    );
  const fav = (id) =>
    like(likes.includes(id) ? likes.filter((x) => x !== id) : [...likes, id]);
  const accessible = (id) => !!track(id) && (!offline || !!track(id).file);
  const recent = [...new Set(events.map((e) => e.id).reverse())].filter(
    accessible,
  );
  const local = tracks.filter((t) => t.file).map((t) => t.id);
  const ids = [
    ...new Set([...local, ...likes, ...Object.values(lists).flat(), ...recent]),
  ].filter(accessible);
  const [menu, more] = useState(null);
  function saveList(order) {
    const name = prompt("Playlist name");
    if (name?.trim())
      edit({
        ...lists,
        [name]: [...(Object.hasOwn(lists, name) ? lists[name] : []), ...order],
      });
  }

  const playMix = () => deck.start(mix(ids.map(track), events, likes));
  const [wall, wallpaper] = useState("");
  useEffect(() => {
    db.then((d) => d.get("appearance", "background"))
      .then((f) => {
        if (f) wallpaper(URL.createObjectURL(f));
      })
      .catch(() => tell("Background unavailable"));
  }, []);
  useEffect(
    () => () => {
      if (wall) URL.revokeObjectURL(wall);
    },
    [wall],
  );
  async function background(f) {
    try {
      const d = await db;
      if (f) {
        await d.put("appearance", f, "background");
        wallpaper(URL.createObjectURL(f));
      } else {
        await d.delete("appearance", "background");
        wallpaper("");
      }
    } catch {
      tell("Cannot save background");
    }
  }
  async function findLyrics() {
    const id = now.id;
    try {
      const params = new URLSearchParams({
        track_name: now.title,
        artist_name: now.artist,
        duration: String(Math.round(s.d)),
      });
      const response = await fetch("https://lrclib.net/api/get?" + params, {
        signal: AbortSignal.timeout(9000),
      });
      if (!response.ok) throw Error();
      const data = await response.json();
      if (!data.syncedLyrics || Math.abs(data.duration - s.d) > 4)
        throw Error();
      write((old) => ({ ...old, [id]: data.syncedLyrics }));
    } catch {
      tell("No matching timed lyrics available. Open an LRC file instead.");
    }
  }
  const lines = useMemo(() => lyrics(texts[s.id] || ""), [texts, s.id]);
  const active = lines.findLastIndex((l) => l.at <= s.time);
  useEffect(
    () => line.current?.scrollIntoView({ block: "center", behavior: "smooth" }),
    [active, full],
  );
  function rows(order, counts) {
    return order.map((id, i) => {
      const t = track(id);
      if (!t) return null;
      return (
        <div className="row" key={i}>
          <button className="song" onClick={() => deck.start(order, i)}>
            <Cover t={t} />
            <div>
              <b className={id === s.id ? "on" : ""}>{t.title}</b>
              <small>
                {t.artist}
                {counts ? " · " + counts.get(id) + " plays" : ""}
              </small>
            </div>
          </button>
          <Btn
            name="Like"
            Icon={Heart}
            on={likes.includes(id)}
            act={() => fav(id)}
          />
          <Btn
            name="Song actions"
            Icon={MoreHorizontal}
            act={() => more({ t, i, order })}
          />
        </div>
      );
    });
  }
  const year = new Date().getFullYear(),
    rank = stats(events, page === "Wrapped" ? year : null);
  const play = (
    <Btn
      name={s.playing ? "Pause" : "Play"}
      Icon={s.playing ? Pause : Play}
      act={() => deck.toggle()}
    />
  );
  const [filter, filterBy] = useState("All"),
    [spokenQuery, setSpokenQuery] = useState("");
  const homeIds = ids.filter((id) => filter === "All" || !track(id).spoken);
  const nav = [
    ["Home", Home],
    ["Search", Search],
    ["Your Library", Library],
    ["Create", Plus],
  ];
  return (
    <div className="app" style={{ "--accent": prefs.color }}>
      {wall && <img className="wall" src={wall} alt="" />}
      <nav>
        <strong>
          <Disc3 /> Groovio
        </strong>
        {nav.map(([n, I]) => (
          <button
            key={n}
            className={page === n ? "on" : ""}
            onClick={() => {
              task.current++;
              working(false);
              if (n === "Create") {
                saveList([]);
                go("Your Library");
              } else go(n);
              choose("");
            }}
          >
            <I />
            {n}
          </button>
        ))}
      </nav>
      <main>
        <header>
          {page === "Home" ? (
            <>
              <Disc3 className="on" size={30} />
              <h1>
                Good{" "}
                {new Date().getHours() < 12
                  ? "morning"
                  : new Date().getHours() < 18
                    ? "afternoon"
                    : "evening"}
              </h1>
              <Btn
                Icon={FolderOpen}
                act={() => {
                  choose("↓");
                  go("Your Library");
                }}
                name="Your music and downloads"
              />
              <Btn Icon={Settings} act={() => go("Settings")} name="Settings" />
            </>
          ) : (
            <>
              <h1>{page}</h1>
              {page === "Your Library" && (
                <button className="pill" onClick={() => input.current.click()}>
                  <Plus size={18} />
                  Import music
                </button>
              )}
              {page === "Settings" && (
                <button onClick={() => go("Stats")}>
                  <ChartNoAxesColumn />
                  Stats
                </button>
              )}
            </>
          )}
          <input
            ref={input}
            hidden
            multiple
            type="file"
            accept="audio/*"
            onChange={(e) => {
              add([...e.target.files]);
              e.target.value = "";
            }}
          />
        </header>
        {page === "Home" && (
          <>
            <div className="chips filters">
              {["All", "Music", "Podcasts", "Audiobooks"].map((k) => (
                <button
                  key={k}
                  className={filter === k ? "selected" : ""}
                  onClick={() => filterBy(k)}
                >
                  {k}
                </button>
              ))}
            </div>
            <div className="tiles">
              {[
                ["↓", "Your music"],
                ...(likes.length ? [["♥", "Liked songs"]] : []),
                ...Object.keys(lists).map((k) => [k, k]),
              ]
                .slice(0, 6)
                .map(([key, title]) => (
                  <button
                    key={key}
                    onClick={() => {
                      choose(key);
                      go("Your Library");
                    }}
                  >
                    {key === "↓" ? (
                      <FolderOpen className="shortcut" />
                    ) : key === "♥" ? (
                      <Heart className="shortcut" />
                    ) : (
                      <Cover t={track(lists[key][0])} />
                    )}
                    <b>{title}</b>
                  </button>
                ))}
            </div>
            {filter === "Podcasts" || filter === "Audiobooks" ? (
              <>
                <h2>{filter}</h2>
                {available && !offline && (
                  <form
                    onSubmit={(e) => {
                      e.preventDefault();
                      category("spoken");
                      discover("spoken", filter + " " + spokenQuery, filter);
                    }}
                  >
                    <input
                      placeholder={"Search " + filter.toLowerCase()}
                      value={spokenQuery}
                      onChange={(e) => setSpokenQuery(e.target.value)}
                    />
                    <button className="pill">
                      Explore {filter.toLowerCase()}
                    </button>
                  </form>
                )}
                {rows(ids.filter((id) => track(id).spoken))}
              </>
            ) : (
              <>
                {available && !offline && (
                  <button
                    className="daily"
                    onClick={() => discover("chart", "", "UK top songs")}
                  >
                    <ChartNoAxesColumn className="on" /> UK top songs
                  </button>
                )}
                {!homeIds.length ? (
                  <section>
                    <Disc3 size={80} />
                    <h2>Find any song</h2>
                    <p>Search songs and artists, or paste a Spotify link.</p>
                    <button
                      className="pill"
                      style={{ margin: "auto" }}
                      onClick={() => go("Search")}
                    >
                      Search
                    </button>
                  </section>
                ) : (
                  <>
                    <h2>Jump back in</h2>
                    <div className="shelf">
                      {[...new Set([...recent, ...homeIds])]
                        .filter((id) => homeIds.includes(id))
                        .slice(0, 6)
                        .map((id) => (
                          <button
                            key={id}
                            onClick={() => deck.start(ids, ids.indexOf(id))}
                          >
                            <Cover t={track(id)} />
                            <b>{track(id)?.title}</b>
                          </button>
                        ))}
                    </div>
                    {likes.some(accessible) && (
                      <>
                        <h2>Made from your favourites</h2>
                        <div className="shelf">
                          {likes
                            .filter(accessible)
                            .slice(0, 10)
                            .map((id) => (
                              <button
                                key={id}
                                onClick={() =>
                                  available && !offline && id.startsWith("yt:")
                                    ? discover(
                                        "related",
                                        id.slice(3),
                                        "More like " + track(id).title,
                                      )
                                    : deck.start([id])
                                }
                              >
                                <Cover t={track(id)} />
                                <b>{track(id).title}</b>
                                <small>{track(id).artist}</small>
                              </button>
                            ))}
                        </div>
                      </>
                    )}
                    <h2>Made for you</h2>
                    <button className="mix" onClick={playMix}>
                      <Radio /> Your DJ <Play />
                    </button>
                    {available &&
                      !offline &&
                      recent
                        .filter((id) => id.startsWith("yt:"))
                        .slice(0, 3)
                        .map((id, i) => (
                          <button
                            className="daily"
                            key={id}
                            onClick={() =>
                              discover(
                                "related",
                                id.slice(3),
                                "Daily Mix " + (i + 1),
                              )
                            }
                          >
                            <Cover t={track(id)} />
                            Daily Mix {i + 1} · {track(id).artist}
                          </button>
                        ))}
                    {recent.length > 0 && (
                      <>
                        <h2>Last Groove</h2>
                        {rows(recent.slice(0, 5))}
                      </>
                    )}
                    <h2>Your music</h2>
                    {rows(local)}
                  </>
                )}
              </>
            )}
          </>
        )}
        {page === "Search" && (
          <>
            <form
              onSubmit={(e) => {
                e.preventDefault();
                if (query.trim() && available && !offline)
                  discover(kind, query.trim());
              }}
            >
              <input
                autoFocus
                placeholder="Songs, artists or a link"
                value={query}
                onChange={(e) => {
                  search(e.target.value);
                  task.current++;
                  working(false);
                  results([]);
                  collections([]);
                  label("");
                }}
              />
              {available && !offline && (
                <>
                  <div className="chips">
                    {["songs", "artist", "albums", "playlists", "spoken"].map(
                      (k) => (
                        <button
                          key={k}
                          type="button"
                          className={k === kind ? "on" : ""}
                          onClick={() => {
                            category(k);
                            if (query.trim()) discover(k, query.trim());
                          }}
                        >
                          {k}
                        </button>
                      ),
                    )}
                  </div>
                  <button
                    className="pill"
                    type="submit"
                    disabled={!query.trim()}
                  >
                    Search online
                  </button>
                </>
              )}
            </form>
            {!offline && (
              <>
                <h2>{heading}</h2>
                {busy && (
                  <button
                    onClick={() => {
                      task.current++;
                      working(false);
                    }}
                  >
                    Loading… Cancel
                  </button>
                )}
                {albums.map((a) => (
                  <button
                    className="daily"
                    key={a.url}
                    onClick={() => discover("collection", a.url, a.title)}
                  >
                    <Cover t={a} />
                    <b>{a.title}</b>
                  </button>
                ))}
                {result.length > 0 && (
                  <>
                    <div className="chips">
                      <button onClick={() => deck.start(result)}>
                        Play all
                      </button>
                      <button onClick={() => saveList(result)}>
                        Save playlist
                      </button>
                      <button onClick={() => getFiles(result)}>
                        Download all
                      </button>
                    </div>
                    {rows(result)}
                  </>
                )}
                {heading && !busy && !result.length && !albums.length && (
                  <p>No matches</p>
                )}
              </>
            )}
            <h2>In your library</h2>
            {rows(
              ids.filter((id) =>
                (track(id).title + " " + track(id).artist)
                  .toLowerCase()
                  .includes(query.toLowerCase()),
              ),
            )}
          </>
        )}
        {page === "Your Library" && (
          <>
            <div className="chips">
              {["", "♥", "↓", "⌚", ...Object.keys(lists)].map((k) => (
                <button
                  key={k}
                  className={list === k ? "on" : ""}
                  onClick={() => choose(k)}
                >
                  {k === ""
                    ? "Your music"
                    : k === "♥"
                      ? "Liked songs"
                      : k === "↓"
                        ? "Downloads"
                        : k === "⌚"
                          ? "History"
                          : k}
                </button>
              ))}
            </div>
            <button onClick={() => saveList([])}>+ Create playlist</button>
            {Object.hasOwn(lists, list) && (
              <div className="chips">
                <button
                  onClick={() => deck.start(lists[list].filter(accessible))}
                >
                  Play all
                </button>
                {!offline && (
                  <button onClick={() => getFiles(lists[list])}>
                    Download all
                  </button>
                )}
                <button
                  onClick={() => {
                    if (confirm("Delete this playlist?")) {
                      const next = { ...lists };
                      delete next[list];
                      edit(next);
                      choose("");
                    }
                  }}
                >
                  Delete playlist
                </button>
              </div>
            )}
            {rows(
              (list === "♥"
                ? likes
                : list === "↓"
                  ? local
                  : list === "⌚"
                    ? recent
                    : list
                      ? lists[list]
                      : ids
              ).filter(accessible),
            )}
          </>
        )}
        {["Stats", "Wrapped"].includes(page) && (
          <>
            <button
              className="mix"
              onClick={() => go(page === "Stats" ? "Wrapped" : "Stats")}
            >
              {page === "Stats" ? year + " Wrapped" : "All time"}{" "}
              <ChartNoAxesColumn />
            </button>
            <h2>
              {rank.reduce((n, x) => n + x[1], 0)} plays · {rank.length} songs
            </h2>
            {rank.length > 0 && (
              <>
                <h3>Most played</h3>
                <div className="winner">
                  <Cover t={track(rank[0][0])} />
                  <h2>{track(rank[0][0])?.title}</h2>
                </div>
                {rows(
                  rank.map((x) => x[0]),
                  new Map(rank),
                )}
              </>
            )}
          </>
        )}
        {page === "Settings" && (
          <div className="settings">
            <button onClick={() => input.current.click()}>
              Import local music
            </button>
            <label>
              Offline only
              <input
                type="checkbox"
                checked={!!prefs.offline}
                onChange={(e) => {
                  pref({ offline: e.target.checked });
                  task.current++;
                  working(false);
                  transfer.current?.abort();
                }}
              />
            </label>
            <label>
              Restore Groovio library
              <input
                type="file"
                accept=".json"
                onChange={(e) => restoreFile(e.target.files[0])}
              />
            </label>
            <button
              onClick={() => {
                const a = document.createElement("a");
                a.href = URL.createObjectURL(
                  new Blob(
                    [
                      JSON.stringify(
                        backup(
                          tracks.filter(
                            (t) =>
                              likes.includes(t.id) ||
                              Object.values(lists).some((l) =>
                                l.includes(t.id),
                              ) ||
                              events.some((e) => e.id === t.id) ||
                              t.file,
                          ),
                          likes,
                          lists,
                          events,
                        ),
                      ),
                    ],
                    { type: "application/json" },
                  ),
                );
                a.download = "groovio-library.json";
                a.click();
                setTimeout(() => URL.revokeObjectURL(a.href), 30000);
              }}
            >
              Back up online library
            </button>
            <label>
              Wallpaper
              <input
                type="file"
                accept="image/gif,image/png,image/jpeg,image/webp"
                onChange={(e) => {
                  if (e.target.files[0]) background(e.target.files[0]);
                }}
              />
            </label>
            {wall && (
              <button onClick={() => background(null)}>Remove wallpaper</button>
            )}
            <label>
              Accent colour
              <input
                type="color"
                value={prefs.color}
                onChange={(e) => pref({ color: e.target.value })}
              />
            </label>
            <label>
              Crossfade · {prefs.fade}s
              <input
                type="range"
                min="0"
                max="12"
                value={prefs.fade}
                onChange={(e) => pref({ fade: +e.target.value })}
              />
            </label>
            <label>
              Speed · {prefs.speed}×
              <input
                type="range"
                min=".5"
                max="2"
                step=".05"
                value={prefs.speed}
                onChange={(e) => pref({ speed: +e.target.value })}
              />
            </label>
            <label>
              Link pitch to speed
              <input
                type="checkbox"
                checked={prefs.link}
                onChange={(e) => pref({ link: e.target.checked })}
              />
            </label>
            <label>
              Sleep timer
              <select
                value={deck.until || 0}
                onChange={(e) => {
                  deck.until = +e.target.value;
                  set({ ...s });
                }}
              >
                <option value={0}>Off</option>
                {deck.until > 0 && (
                  <option value={deck.until}>
                    Until {new Date(deck.until).toLocaleTimeString()}
                  </option>
                )}
                {[15, 30, 45, 60].map((m) => (
                  <option key={m} value={Date.now() + 60000 * m}>
                    {m} minutes
                  </option>
                ))}
              </select>
            </label>
            <h2>Equaliser</h2>
            {prefs.eq.map((v, i) => (
              <label key={i}>
                {["80Hz", "250Hz", "1kHz", "4kHz", "12kHz"][i]} · {v}dB
                <input
                  type="range"
                  min="-10"
                  max="10"
                  value={v}
                  onChange={(e) =>
                    pref({ eq: prefs.eq.with(i, +e.target.value) })
                  }
                />
              </label>
            ))}
            <button onClick={() => pref({ eq: [0, 0, 0, 0, 0] })}>
              Reset EQ
            </button>
          </div>
        )}
        <Room
          deck={deck}
          likes={likes}
          like={like}
          visible={page === "Settings"}
        />
      </main>
      {now && (
        <>
          <aside>
            <button className="song" onClick={() => show("Player")}>
              <Cover t={now} />
              <div>
                <b>{now.title}</b>
                <small>{now.artist}</small>
              </div>
            </button>
            {play}
            <Btn name="Next" Icon={SkipForward} act={() => skip(1)} />
          </aside>
          {full && (
            <article className={full === "Car" ? "car" : ""}>
              <header>
                <Btn name="Close" Icon={ChevronDown} act={() => show("")} />
                <b>{full}</b>
                <Btn
                  name="Car mode"
                  Icon={Car}
                  act={() => show(full === "Car" ? "Player" : "Car")}
                />
              </header>
              <div
                className="art"
                onTouchStart={(e) => (touch.current = e.touches[0].clientX)}
                onTouchEnd={(e) => {
                  const dx = e.changedTouches[0].clientX - touch.current;
                  if (Math.abs(dx) > 80) skip(dx < 0 ? 1 : -1);
                }}
              >
                {full === "Queue" ? (
                  rows(deck.queue)
                ) : full === "Lyrics" ? (
                  <>
                    <button onClick={findLyrics}>
                      Find timed lyrics on LRCLIB
                    </button>
                    <label className="pill">
                      Open timed LRC
                      <input
                        hidden
                        type="file"
                        accept=".lrc,.txt"
                        onChange={async (e) => {
                          const f = e.target.files[0];
                          if (f) {
                            if (f.size > 250000)
                              return tell("Lyrics file too large");
                            const raw = await f.text();
                            if (!lyrics(raw).length)
                              return tell("No timed lines found");
                            write((old) => ({ ...old, [now.id]: raw }));
                          }
                        }}
                      />
                    </label>
                    {lines.map((l, i) => (
                      <button
                        className={"line " + (i === active ? "current" : "")}
                        ref={i === active ? line : null}
                        key={i}
                        onClick={() => deck.seek(l.at)}
                      >
                        {l.words.length
                          ? l.words.map((w, j) => (
                              <span
                                key={j}
                                className={
                                  active === i && s.time >= w.at ? "on" : ""
                                }
                              >
                                {w.text}
                              </span>
                            ))
                          : l.text}
                      </button>
                    ))}
                  </>
                ) : (
                  <Cover t={now} />
                )}
              </div>
              <div className="row">
                <div style={{ minWidth: 0, flex: 1 }}>
                  <b>
                    {now.title}{" "}
                    <small style={{ display: "inline" }}>
                      {now.info || s.info}
                    </small>
                  </b>
                  <small>{now.artist}</small>
                </div>
                <Btn
                  name="Favourite"
                  Icon={Heart}
                  act={() => fav(s.id)}
                  on={likes.includes(s.id)}
                />
              </div>
              <input
                type="range"
                aria-label="Seek"
                max={s.d}
                step=".1"
                value={s.time}
                onChange={(e) => deck.seek(+e.target.value)}
              />
              <header>
                <small>{clock(s.time)}</small>
                <small>{clock(s.d)}</small>
              </header>
              <footer>
                <Btn name="Smart shuffle" Icon={Shuffle} act={playMix} />
                <Btn name="Previous" Icon={SkipBack} act={() => skip(-1)} />
                {play}
                <Btn name="Next" Icon={SkipForward} act={() => skip(1)} />
                <Btn
                  name="Repeat"
                  Icon={deck.repeat === 2 ? Repeat1 : Repeat}
                  on={deck.repeat}
                  act={() => {
                    deck.repeat = (deck.repeat + 1) % 3;
                    deck.seek(s.time);
                    if (deck.next >= 0) deck.load(deck.other, deck.next);
                  }}
                />
              </footer>
              <header>
                {[
                  ["Lyrics", Mic2],
                  ["Queue", ListMusic],
                ].map(([k, I]) => (
                  <button
                    key={k}
                    onClick={() => show(full === k ? "Player" : k)}
                  >
                    <I />
                    {k}
                  </button>
                ))}
              </header>
            </article>
          )}
        </>
      )}
      {menu && (
        <div className="shade" onClick={() => more(null)}>
          <div className="actions" onClick={(e) => e.stopPropagation()}>
            <b>{menu.t.title}</b>
            <small>{menu.t.artist}</small>
            <button
              onClick={() => {
                saveList([menu.t.id]);
                more(null);
              }}
            >
              Add to playlist
            </button>
            {Object.keys(lists).map((k) => (
              <button
                key={k}
                onClick={() => {
                  edit({ ...lists, [k]: [...lists[k], menu.t.id] });
                  more(null);
                }}
              >
                Add to {k}
              </button>
            ))}
            {page === "Your Library" && Object.hasOwn(lists, list) && (
              <button
                onClick={() => {
                  const copy = [...lists[list]];
                  copy.splice(copy.indexOf(menu.t.id), 1);
                  edit({ ...lists, [list]: copy });
                  more(null);
                }}
              >
                Remove from playlist
              </button>
            )}
            {now && (
              <>
                <button
                  onClick={() => {
                    deck.enqueue(menu.t.id, true);
                    more(null);
                  }}
                >
                  Play next
                </button>
                <button
                  onClick={() => {
                    deck.enqueue(menu.t.id, false);
                    more(null);
                  }}
                >
                  Add to queue
                </button>
              </>
            )}
            {menu.t.id.startsWith("yt:") && !offline && available && (
              <>
                {!menu.t.file && (
                  <button
                    onClick={() => {
                      getFiles([menu.t.id]);
                      more(null);
                    }}
                  >
                    Download
                  </button>
                )}
                <button
                  onClick={() => {
                    show("");
                    discover("artist", menu.t.artist);
                    more(null);
                  }}
                >
                  View artist
                </button>
                <button
                  onClick={() => {
                    show("");
                    discover(
                      "related",
                      menu.t.id.slice(3),
                      "More like " + menu.t.title,
                    );
                    more(null);
                  }}
                >
                  Start radio
                </button>
                <button
                  onClick={async () => {
                    const url = "https://youtu.be/" + menu.t.id.slice(3);
                    try {
                      if (navigator.share) await navigator.share({ url });
                      else await navigator.clipboard.writeText(url);
                    } catch {}
                    more(null);
                  }}
                >
                  Share
                </button>
              </>
            )}
            <button onClick={() => more(null)}>Close</button>
          </div>
        </div>
      )}
      {job && (
        <button className="msg" onClick={() => transfer.current?.abort()}>
          {job} · Cancel
        </button>
      )}
      {msg && (
        <button className="msg" onClick={() => tell("")}>
          {msg}
        </button>
      )}
    </div>
  );
}
createRoot(document.getElementById("root")).render(<App />);
