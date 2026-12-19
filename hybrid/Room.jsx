import React, { useRef, useState, useEffect } from "react";
const keyOf = (t) => JSON.stringify([t.title, t.artist]);
export default function Room({ deck, likes, like, visible }) {
  const [url, setUrl] = useState(localStorage.getItem("relay") || ""),
    [key, setKey] = useState(""),
    [name, setName] = useState(""),
    [people, setPeople] = useState([]),
    [host, setHost] = useState(false),
    [status, statusTo] = useState(""),
    [log, chat] = useState([]),
    [text, write] = useState(""),
    [pending, offer] = useState([]);
  const socket = useRef(),
    me = useRef(),
    leader = useRef(false);
  function send(m) {
    if (socket.current?.readyState === 1)
      socket.current.send(JSON.stringify(m));
  }
  useEffect(() => {
    const timer = setInterval(() => {
      const a = deck.active;
      if (leader.current && a.track)
        send({
          type: "state",
          song: keyOf(a.track),
          time: a.audio.currentTime,
          playing: !a.audio.paused,
        });
    }, 1500);
    return () => {
      clearInterval(timer);
      socket.current?.close();
    };
  }, []);
  function connect() {
    try {
      const address = new URL(url);
      if (
        address.protocol !== "wss:" &&
        !(
          address.protocol === "ws:" &&
          ["localhost", "127.0.0.1"].includes(address.hostname)
        )
      )
        throw Error();
      if (!name.trim() || !/^[-a-zA-Z0-9]{32,64}$/.test(key))
        return statusTo("Enter a name and create or paste an invite.");
      deck.init();
      const ws = new WebSocket(address);
      socket.current = ws;
      statusTo("Connecting…");
      ws.onopen = () => send({ type: "join", key, name });
      ws.onclose = () => {
        if (socket.current !== ws) return;
        socket.current = null;
        setPeople([]);
        leader.current = false;
        setHost(false);
        offer([]);
        chat([]);
        statusTo("Disconnected");
      };
      ws.onmessage = ({ data }) => {
        if (socket.current !== ws) return;
        try {
          const m = JSON.parse(data);
          if (m.type === "joined") {
            me.current = m.id;
            statusTo("Connected");
            localStorage.setItem("relay", address.origin);
          }
          if (m.type === "members") {
            setPeople(m.people);
            leader.current = m.host === me.current;
            setHost(leader.current);
          }
          if (m.type === "chat")
            chat((l) => [...l.slice(-49), m.name + " · " + m.text]);
          if (leader.current) return;
          if (m.type === "likes")
            offer(
              deck.tracks
                .filter((t) => m.songs.includes(keyOf(t)))
                .map((t) => t.id),
            );
          if (m.type === "state") {
            const t = deck.tracks.find((t) => keyOf(t) === m.song);
            if (!t) return statusTo("Missing local song · " + m.song);
            statusTo("Following · " + t.title);
            if (deck.active.track?.id !== t.id) deck.start([t.id]);
            const a = deck.active.audio;
            if (a.readyState && Math.abs(a.currentTime - m.time) > 1.25)
              deck.seek(Math.min(m.time, a.duration));
            if (m.playing === a.paused) deck.toggle();
          }
        } catch {
          statusTo("Invalid room update");
        }
      };
    } catch {
      statusTo("Use a secure wss:// relay URL.");
    }
  }
  return (
    <section hidden={!visible} className="room">
      <h2>Listen together</h2>
      <p>
        Everyone needs matching local songs. The relay and invite holders see
        names, messages and what the host plays.
      </p>
      {!people.length ? (
        <>
          <input
            placeholder="wss://your-relay"
            value={url}
            onChange={(e) => setUrl(e.target.value)}
          />
          <input
            placeholder="Display name"
            value={name}
            onChange={(e) => setName(e.target.value)}
          />
          <input
            placeholder="Private invite"
            value={key}
            onChange={(e) => setKey(e.target.value.trim())}
          />
          <button onClick={() => setKey(crypto.randomUUID())}>
            Generate invite
          </button>
          <button
            className="pill"
            disabled={!!socket.current}
            onClick={connect}
          >
            Join room
          </button>
        </>
      ) : (
        <>
          <p>{people.map((p) => p.name).join(" · ")}</p>
          <input readOnly value={key} onFocus={(e) => e.target.select()} />
          <button onClick={() => socket.current.close()}>Leave room</button>
          {host ? (
            <button
              onClick={() =>
                send({
                  type: "likes",
                  songs: deck.tracks
                    .filter((t) => likes.includes(t.id))
                    .slice(0, 250)
                    .map(keyOf),
                })
              }
            >
              Share up to 250 likes with room
            </button>
          ) : (
            pending.length > 0 && (
              <button
                onClick={() => {
                  like([...new Set([...likes, ...pending])]);
                  offer([]);
                }}
              >
                Merge {pending.length} matching favourites
              </button>
            )
          )}
          {log.map((m, i) => (
            <p key={i}>{m}</p>
          ))}
          <form
            onSubmit={(e) => {
              e.preventDefault();
              if (text.trim()) send({ type: "chat", text });
              write("");
            }}
          >
            <input
              placeholder="Message"
              maxLength={500}
              value={text}
              onChange={(e) => write(e.target.value)}
            />
            <button>Send</button>
          </form>
        </>
      )}
      <p>{status}</p>
    </section>
  );
}
