const { spawn } = require("node:child_process");
const path = require("node:path");
const child = spawn(
  path.resolve(
    "runtime/bin",
    process.platform === "win32" ? "java.exe" : "java",
  ),
  [
    "-cp",
    path.resolve("catalogue/lib", "*"),
    "com.groovio.preview.CatalogueKt",
  ],
  { stdio: ["pipe", "pipe", "inherit"] },
);
const deadline = setTimeout(() => {
  child.kill();
  process.exitCode = 1;
}, 45000);
let received = false;
child.on("exit", () => {
  clearTimeout(deadline);
  if (!received) process.exitCode = 1;
});
require("node:readline")
  .createInterface({ input: child.stdout })
  .on("line", async (line) => {
    if (!line.startsWith("http://127.0.0.1:")) return;
    try {
      const response = await fetch(line + "health");
      if ((await response.json()).ready !== true)
        throw Error("Engine handshake failed");
      received = true;
      console.log("Local catalogue handshake passed");
      for (const test of ["chart", "songs?q=classical%20music"]) {
        try {
          const r = await fetch(line + test, {
            signal: AbortSignal.timeout(12000),
          });
          const items = await r.json();
          console.log(
            test.split("?")[0],
            Array.isArray(items) ? items.length : 0,
            "live results",
          );
        } catch {
          console.log(
            test.split("?")[0],
            "live request unavailable from runner",
          );
        }
      }
    } finally {
      child.stdin.end();
    }
  });
