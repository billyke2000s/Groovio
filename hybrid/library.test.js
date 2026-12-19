import { test } from "node:test";
import assert from "node:assert/strict";
import { backup, restore } from "./library.js";
test("v1 library keeps duplicate playlist entries, favourites and history, omits local paths", () => {
  const id = "yt:abcdefghijk",
    tracks = [
      { id, title: "Track", artist: "A" },
      { id: "content://one", title: "Local" },
    ];
  const saved = backup(tracks, [id], { Test: [id, id] }, [{ id, at: 1000 }]);
  saved.tracks.push(tracks[1]);
  const result = restore(saved);
  assert.deepEqual(result.lists.Test, [id, id]);
  assert.equal(result.missing, 1);
  assert.equal(result.events[0].at, 1000);
  assert.equal(result.likes[0], id);
  assert.throws(() => restore({ version: 2 }));
});
