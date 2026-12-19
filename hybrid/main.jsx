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
const hydrate = (t) => ({
  ...t,
  url: URL.createObjectURL(t.file),
  cover: t.art && URL.createObjectURL(t.art),
});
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
  const ids = tracks.map((t) => t.id),
    recent = [...new Set(events.map((x) => x.id).reverse())];
  const playMix = () => deck.start(mix(tracks, events, likes));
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
            name="Add to playlist"
            Icon={Plus}
            act={() => {
              const k = prompt("Playlist name", list);
              if (k?.trim())
                edit({
                  ...lists,
                  [k]: [
                    ...new Set([
                      ...(Object.hasOwn(lists, k) ? lists[k] : []),
                      id,
                    ]),
                  ],
                });
            }}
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
  const nav = [
    ["Home", Home],
    ["Search", Search],
    ["Your Library", Library],
    ["Stats", ChartNoAxesColumn],
    ["Settings", Settings],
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
              go(n);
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
          <h1>{page}</h1>
          <button className="pill" onClick={() => input.current.click()}>
            <Plus size={18} />
            Import music
          </button>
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
            {!tracks.length ? (
              <section>
                <Disc3 size={80} />
                <h2>Your music</h2>
                <p>Import songs from your device to start listening offline.</p>
              </section>
            ) : (
              <>
                <h2>Jump back in</h2>
                <div className="tiles">
                  {[...new Set([...recent, ...ids])].slice(0, 6).map((id) => (
                    <button
                      key={id}
                      onClick={() => deck.start(ids, ids.indexOf(id))}
                    >
                      <Cover t={track(id)} />
                      <b>{track(id)?.title}</b>
                    </button>
                  ))}
                </div>
                <h2>Made for you</h2>
                <button className="mix" onClick={playMix}>
                  <Radio /> Your DJ <Play />
                </button>
                <h2>Your music</h2>
                {rows(ids)}
              </>
            )}
          </>
        )}
        {page === "Search" && (
          <>
            <input
              autoFocus
              placeholder="Songs and artists"
              value={query}
              onChange={(e) => search(e.target.value)}
            />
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
              {["", "♥", ...Object.keys(lists)].map((k) => (
                <button
                  key={k}
                  className={list === k ? "on" : ""}
                  onClick={() => choose(k)}
                >
                  {k === "" ? "Your music" : k === "♥" ? "Liked songs" : k}
                </button>
              ))}
            </div>
            {rows(list === "♥" ? likes : list ? lists[list] : ids)}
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
                    <small style={{ display: "inline" }}>{now.info}</small>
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
      {msg && (
        <button className="msg" onClick={() => tell("")}>
          {msg}
        </button>
      )}
    </div>
  );
}
createRoot(document.getElementById("root")).render(<App />);
