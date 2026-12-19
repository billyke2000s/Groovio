import { Capacitor, registerPlugin } from "@capacitor/core";
const plugin = registerPlugin("GroovioCatalogue");
export const available =
  Capacitor.getPlatform() === "android" || !!window.groovio;
export async function endpoint() {
  if (window.groovio) return window.groovio.endpoint();
  return (await plugin.endpoint()).url;
}
export async function request(kind, q = "") {
  const r = await fetch(
    (await endpoint()) + kind + "?q=" + encodeURIComponent(q),
    { signal: AbortSignal.timeout(60000), referrerPolicy: "no-referrer" },
  );
  if (!r.ok) throw Error("Could not load this selection. Please retry.");
  return r.json();
}
export function stream(base, t) {
  return base + (t.spoken ? "speech" : "audio") + "?q=" + t.id.slice(3);
}
export async function download(t, signal, progress) {
  const url = stream(await endpoint(), t);
  let pos = 0,
    total = 0,
    type,
    parts = [];
  do {
    const r = await fetch(url, {
      headers: { Range: "bytes=" + pos + "-" + (pos + 1048575) },
      signal,
    });
    if (!r.ok || (pos && r.status !== 206)) throw Error("Download interrupted");
    const part = await r.blob();
    const range = r.headers
      .get("content-range")
      ?.match(/^bytes (\d+)-(\d+)\/(\d+)$/);
    if (
      !part.size ||
      (r.status === 206 &&
        (!range || +range[1] !== pos || +range[2] + 1 !== pos + part.size))
    )
      throw Error("Incomplete audio");
    total = range ? +range[3] : part.size;
    if (total > 512 * 1024 * 1024) throw Error("File exceeds 512 MB");
    type = part.type;
    parts.push(part);
    pos += part.size;
    progress(Math.floor((pos * 100) / total));
  } while (pos < total);
  return new Blob(parts, { type });
}
