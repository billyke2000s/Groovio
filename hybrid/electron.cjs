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
