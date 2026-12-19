import test from "node:test";
import assert from "node:assert/strict";
import { fade, mix, lyrics, stats } from "./music.js";
test("overlap clamps short tracks", () => {
  assert.equal(fade(9, 10, 2), 0.5);
  assert.equal(fade(2, 3, 9), 0);
  assert.equal(fade(3, 3, 0), 0);
});
test("enhanced and repeated LRC", () => {
  const l = lyrics("[00:02.5]<00:02.50>one <00:03.25>two\n[00:01][00:04]hey");
  assert.equal(l.length, 3);
  assert.equal(l[1].words[1].at, 3.25);
});
test("year boundaries", () =>
  assert.deepEqual(
    stats(
      [2024, 2025, 2025].map((y) => ({ id: "a", at: new Date(y, 5, 1) })),
      2025,
    ),
    [["a", 2]],
  ));
test("DJ separates artists and preserves songs", () =>
  assert.deepEqual(
    mix(
      ["a", "a", "b"].map((artist, id) => ({ artist, id })),
      [],
      [],
      () => 0.5,
    ),
    [0, 2, 1],
  ));
