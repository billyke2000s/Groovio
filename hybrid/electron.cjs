const { app, BrowserWindow } = require("electron");
function open() {
  const w = new BrowserWindow({
    width: 1150,
    height: 790,
    minWidth: 360,
    autoHideMenuBar: true,
    backgroundColor: "#0f1115",
    webPreferences: {
      sandbox: true,
      preload: require("node:path").join(__dirname, "preload.cjs"),
      contextIsolation: true,
      nodeIntegration: false,
    },
  });
  w.webContents.setWindowOpenHandler(() => ({ action: "deny" }));
  w.webContents.on("will-navigate", (event) => event.preventDefault());
  w.loadFile("dist/index.html");
}
app.whenReady().then(() => {
  open();
  app.on("activate", () => {
    if (!BrowserWindow.getAllWindows().length) open();
  });
});
app.on("window-all-closed", () => {
  if (process.platform !== "darwin") app.quit();
});
const path = require("node:path");
const base = app.isPackaged ? process.resourcesPath : __dirname;
let proc, ready;
require("electron").ipcMain.handle("groovio-endpoint", (event) => {
  if (!event.senderFrame.url.startsWith("file:")) throw Error("Invalid caller");
  if (!ready)
    ready = new Promise((resolve, reject) => {
      const exe = process.platform === "win32" ? "java.exe" : "java";
      proc = require("node:child_process").spawn(
        app.isPackaged ? path.join(base, "runtime", "bin", exe) : "java",
        [
          "-cp",
          path.join(base, "catalogue", "lib", "*"),
          "com.groovio.preview.CatalogueKt",
        ],
        { windowsHide: true, stdio: ["pipe", "pipe", "ignore"] },
      );
      require("node:readline")
        .createInterface({ input: proc.stdout })
        .on("line", (line) => {
          if (/^http:\/\/127\.0\.0\.1:\d+\/[\da-f-]+\/$/.test(line))
            resolve(line);
        });
      proc.on("error", reject);
      proc.on("exit", () => {
        ready = null;
        reject(Error("Engine stopped"));
      });
    });
  return ready;
});
app.on("before-quit", () => proc?.kill());
