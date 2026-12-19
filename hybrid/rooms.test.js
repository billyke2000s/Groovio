import test from "node:test";
import { spawn } from "node:child_process";
import assert from "node:assert/strict";
import { once } from "node:events";
import { WebSocket } from "ws";
test(
  "room membership, chat, sync and host transfer",
  { timeout: 6000 },
  async (t) => {
    const server = spawn(process.execPath, ["rooms.js"], {
      env: { ...process.env, PORT: 19877 },
    });
    t.after(() => server.kill());
    await new Promise((r) => setTimeout(r, 500));
    async function join(name) {
      const s = new WebSocket("ws://127.0.0.1:19877");
      t.after(() => s.terminate());
      const log = [];
      s.on("message", (raw) => log.push(JSON.parse(raw)));
      await once(s, "open");
      s.send(JSON.stringify({ type: "join", key: "x".repeat(32), name }));
      return { s, log };
    }
    const wait = async (fn) => {
      for (let n = 0; n < 80; n++) {
        if (fn()) return;
        await new Promise((r) => setTimeout(r, 20));
      }
      assert.fail("missing room event");
    };
    const a = await join("a"),
      b = await join("b");
    await wait(() => b.log.length === 2);
    assert.equal(b.log[1].host, a.log[0].id);
    b.s.send(JSON.stringify({ type: "state", song: "ignored", time: 0 }));
    b.s.send(JSON.stringify({ type: "chat", text: "hey" }));
    await wait(() => a.log.some((m) => m.text === "hey"));
    assert.ok(!a.log.some((m) => m.song === "ignored"));
    a.s.send(
      JSON.stringify({ type: "state", song: "song", time: 1, playing: true }),
    );
    await wait(() => b.log.some((m) => m.song === "song"));
    a.s.close();
    await wait(() => b.log.at(-1).host === b.log[0].id);
  },
);
