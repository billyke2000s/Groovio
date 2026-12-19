import { WebSocketServer } from "ws";
import { randomUUID } from "node:crypto";
const server = new WebSocketServer({
  host: "127.0.0.1",
  port: Number(process.env.PORT || 8777),
  maxPayload: 32768,
});
const rooms = new Map();
server.on("connection", (client) => {
  client.on("error", () => client.terminate());
  const id = randomUUID();
  let room,
    key,
    name,
    windowStart = Date.now(),
    count = 0;
  const send = (peer, data) => {
    if (peer.readyState === 1 && peer.bufferedAmount < 65536)
      peer.send(JSON.stringify(data));
  };
  const broadcast = (data) => {
    for (const p of room.keys()) send(p, data);
  };
  const presence = () =>
    broadcast({
      type: "members",
      host: room.values().next().value.id,
      people: [...room.values()],
    });
  const timeout = setTimeout(() => {
    if (!room) client.close();
  }, 10000);
  client.on("message", (raw) => {
    if (Date.now() - windowStart > 10000) {
      count = 0;
      windowStart = Date.now();
    }
    if (++count > 40) return client.close();
    try {
      const m = JSON.parse(raw.toString());
      if (!room) {
        if (
          m.type !== "join" ||
          !/^[-a-zA-Z0-9]{32,64}$/.test(m.key) ||
          typeof m.name !== "string" ||
          !m.name.trim()
        )
          return client.close();
        key = m.key;
        name = m.name.trim().slice(0, 32);
        const group = rooms.get(key) || new Map();
        if (group.size >= 12 || server.clients.size > 500)
          return client.close();
        room = group;
        rooms.set(key, room);
        room.set(client, { id, name });
        send(client, { type: "joined", id });
        presence();
        return;
      }
      if (m.type === "chat" && typeof m.text === "string")
        broadcast({ type: "chat", name, text: m.text.slice(0, 500) });
      if (room.keys().next().value !== client) return;
      if (
        m.type === "state" &&
        typeof m.song === "string" &&
        Number.isFinite(m.time) &&
        m.time >= 0
      )
        broadcast({
          type: "state",
          song: m.song.slice(0, 512),
          time: m.time,
          playing: !!m.playing,
        });
      if (m.type === "likes" && Array.isArray(m.songs))
        broadcast({
          type: "likes",
          songs: m.songs.filter((s) => typeof s === "string").slice(0, 250),
        });
    } catch {
      client.close();
    }
  });
  client.on("close", () => {
    clearTimeout(timeout);
    if (room) {
      room.delete(client);
      if (!room.size) rooms.delete(key);
      else presence();
    }
  });
});
