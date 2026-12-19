const { contextBridge, ipcRenderer } = require("electron");
contextBridge.exposeInMainWorld("groovio", {
  endpoint: () => ipcRenderer.invoke("groovio-endpoint"),
});
