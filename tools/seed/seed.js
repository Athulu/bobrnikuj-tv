"use strict";
/*
 * Seeds the test chomikuj account with the Bobrnikuj TV demo structure:
 *   Filmy/                        3 movie files (2x mp4, 1x mkv with tracks)
 *   Seriale/Breaking Bad/Season 1|2  SxxEyy episodes
 *   Seriale/Chernobyl/            episodes without a season folder
 *
 * Usage:
 *   node seed.js            (uses CHOMIK_LOGIN / CHOMIK_PASSWORD env vars)
 *   node seed.js login pass
 *
 * Only newly created objects are touched; cleanup.js removes exactly those.
 */
const fs = require("node:fs");
const path = require("node:path");
const { execFileSync } = require("node:child_process");
const crypto = require("node:crypto");

const { ChomikujClient } = require("D:/projects/chomik-explorer/src/main/api.js");

const login = process.argv[2] || process.env.CHOMIK_LOGIN;
const password = process.argv[3] || process.env.CHOMIK_PASSWORD;
if (!login || !password) {
  console.error("Provide login/password via env CHOMIK_LOGIN/CHOMIK_PASSWORD or args.");
  process.exit(2);
}

const WORK = path.join(__dirname, "work");
fs.mkdirSync(WORK, { recursive: true });

function writeSrt(file, lines) {
  fs.writeFileSync(
    file,
    lines.map((l, i) => `${i + 1}\n00:00:0${i},000 --> 00:00:0${i + 2},000\n${l}\n`).join("\n")
  );
}

function makeClips() {
  const gen = (name, args) => {
    const out = path.join(WORK, name);
    execFileSync("ffmpeg", ["-y", ...args, out], { stdio: "pipe" });
    return out;
  };
  const movieArgs = (title) => [
    "-f", "lavfi", "-i", "testsrc=duration=6:size=1280x720:rate=25",
    "-f", "lavfi", "-i", "sine=frequency=440:duration=6",
    "-metadata", `title=${title}`,
    "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest",
  ];
  const movies = [
    gen("Gladiator (2000).mp4", movieArgs("Gladiator")),
    gen("Inception (2010).mp4", movieArgs("Inception")),
  ];

  const srtPl = path.join(WORK, "pl.srt");
  const srtEn = path.join(WORK, "en.srt");
  writeSrt(srtPl, ["Polski napis testowy", "Drugi wiersz polski"]);
  writeSrt(srtEn, ["English test subtitle", "Second English line"]);
  movies.push(gen("Dune (2021).mkv", [
    "-f", "lavfi", "-i", "testsrc=duration=6:size=1280x720:rate=25",
    "-f", "lavfi", "-i", "sine=frequency=440:duration=6",
    "-f", "lavfi", "-i", "sine=frequency=880:duration=6",
    "-i", srtPl, "-i", srtEn,
    "-map", "0:v", "-map", "1:a", "-map", "2:a", "-map", "3:s", "-map", "4:s",
    "-metadata", "title=Dune",
    "-c:v", "libx264", "-pix_fmt", "yuv420p",
    "-c:a", "aac", "-c:s", "srt",
    "-metadata:s:a:0", "language=pol", "-metadata:s:a:0", "title=Polish",
    "-metadata:s:a:1", "language=eng", "-metadata:s:a:1", "title=English",
    "-metadata:s:s:0", "language=pol", "-metadata:s:s:1", "language=eng",
    "-shortest",
  ]));

  const epArgs = (title) => [
    "-f", "lavfi", "-i", "testsrc=duration=5:size=1280x720:rate=25",
    "-f", "lavfi", "-i", "sine=frequency=330:duration=5",
    "-metadata", `title=${title}`,
    "-c:v", "libx264", "-pix_fmt", "yuv420p", "-c:a", "aac", "-shortest",
  ];
  const eps = {
    "Breaking Bad S01E01": gen("Breaking Bad S01E01.mp4", epArgs("Breaking Bad S01E01")),
    "Breaking Bad S01E02": gen("Breaking Bad S01E02.mp4", epArgs("Breaking Bad S01E02")),
    "Breaking Bad S02E01": gen("Breaking Bad S02E01.mp4", epArgs("Breaking Bad S02E01")),
    "Breaking Bad S02E02": gen("Breaking Bad S02E02.mp4", epArgs("Breaking Bad S02E02")),
    "Chernobyl S01E01": gen("Chernobyl S01E01.mp4", epArgs("Chernobyl S01E01")),
    "Chernobyl S01E02": gen("Chernobyl S01E02.mp4", epArgs("Chernobyl S01E02")),
  };
  return { movies, eps };
}

function crc32Hex(buf) {
  let crc = 0xffffffff;
  for (let n = 0; n < buf.length; n++) {
    let c = (crc ^ buf[n]) & 0xff;
    for (let k = 0; k < 8; k++) c = (c >>> 1) ^ (c & 1 ? 0xedb88320 : 0);
    crc = (crc >>> 8) ^ c;
  }
  return ((crc ^ 0xffffffff) >>> 0).toString(16);
}

async function sendChunk(url, filename, body, start, end) {
  const boundary = `***${Date.now() * 1000}***`;
  const head = Buffer.from(
    `--${boundary}\r\nContent-Disposition: form-data; name="files[]";filename="${filename}"\r\n\r\n`,
    "utf8"
  );
  const tail = Buffer.from(`\r\n--${boundary}--\r\n`, "utf8");
  const multipart = Buffer.concat([head, body, tail]);
  for (let attempt = 1; attempt <= 3; attempt++) {
    const res = await fetch(url, {
      method: "POST",
      headers: {
        "User-Agent": "android/3.8.4 (00000000-0000-0000-0000-000000000000; Google Pixel 6)",
        ENCTYPE: "multipart/form-data",
        "File-Range": `${start}-${end}`,
        "Content-Type": `multipart/form-data;boundary=${boundary}`,
        "Content-Length": String(multipart.length),
      },
      body: multipart,
    });
    if (res.status === 200 || res.status === 206) return res.status;
    if ([408, 410, 429].includes(res.status) || res.status >= 500) {
      await new Promise((r) => setTimeout(r, 500 * attempt));
      continue;
    }
    throw new Error(`Upload chunk failed: HTTP ${res.status} ${(await res.text()).slice(0, 200)}`);
  }
  throw new Error("Upload chunk failed after retries.");
}

async function uploadFile(client, folderId, filePath) {
  const buf = fs.readFileSync(filePath);
  const name = path.basename(filePath);
  const nego = await client.partialUpload(folderId, name, buf.length, crc32Hex(buf));
  console.log(`  nego ${name}: completed=${nego.completed} chunk=${nego.chunk} url=${nego.url ? "yes" : "no"}`);
  if (nego.completed) return;
  if (!nego.url) throw new Error(`No upload URL returned for ${name}`);
  const CHUNK = 512 * 1024;
  const startOffset = Math.max(0, Math.min(Number(nego.chunk) || 0, buf.length));
  let offset = startOffset;
  let completedEarly = false;
  while (offset < buf.length) {
    const slice = buf.subarray(offset, offset + CHUNK);
    const status = await sendChunk(nego.url, name, slice, offset, offset + slice.length);
    if (status === 200) {
      completedEarly = true;
      offset = buf.length;
      break;
    }
    if (status === 206) offset += slice.length;
  }
  if (!completedEarly) {
    await sendChunk(nego.url, name, Buffer.alloc(0), buf.length, buf.length);
  }
  console.log(`  uploaded: ${name} (${buf.length} B)`);
}

class WebSession {
  constructor() {
    this.cookies = new Map();
    this.token = null;
  }
  apply(res) {
    const setCookies = res.headers.getSetCookie ? res.headers.getSetCookie() : [];
    for (const line of setCookies) {
      const pair = line.split(";")[0];
      const idx = pair.indexOf("=");
      if (idx > 0) this.cookies.set(pair.slice(0, idx).trim(), pair.slice(idx + 1).trim());
    }
  }
  cookieHeader() {
    return [...this.cookies.entries()].map(([k, v]) => `${k}=${v}`).join("; ");
  }
  async get(url) {
    const res = await fetch(url, {
      headers: { "User-Agent": "Mozilla/5.0", Cookie: this.cookieHeader() },
      redirect: "manual",
    });
    this.apply(res);
    return res;
  }
  async post(url, form) {
    const body = new URLSearchParams(form).toString();
    const res = await fetch(url, {
      method: "POST",
      headers: {
        "User-Agent": "Mozilla/5.0",
        "Content-Type": "application/x-www-form-urlencoded",
        Cookie: this.cookieHeader(),
      },
      body,
      redirect: "manual",
    });
    this.apply(res);
    return res;
  }
}

async function extractToken(session) {
  const res = await session.get("https://chomikuj.pl/");
  const html = await res.text();
  const m = html.match(/name="__RequestVerificationToken"[^>]*value="([^"]+)"/);
  if (m) session.token = m[1];
  return session.token;
}

function signFor(pathStr, query, body) {
  let raw = pathStr.startsWith("/") ? pathStr.slice(1) : pathStr;
  if (query) raw += "?" + query;
  if (body != null) raw += body;
  raw += "wzrwYua$.DSe8suk!`'2";
  return crypto.createHash("md5").update(raw, "utf8").digest("hex");
}

async function findInFolder(client, parentId, name) {
  for (let page = 1; page <= 10; page++) {
    const result = await client.listFolder(parentId, page);
    const found = result.folders.find(
      (f) => f.name.toLowerCase() === name.toLowerCase()
    );
    if (found) return found;
    if (!result.hasNext) break;
  }
  return null;
}

async function createFolder(client, parentId, name) {
  const body = { FolderName: name, ParentId: Number(parentId) };
  const token = signFor("api/v3/folders/create", null, JSON.stringify(body));
  const res = await fetch("https://mobile.chomikuj.pl/api/v3/folders/create", {
    method: "POST",
    headers: {
      "User-Agent": "android/3.8.4 (seed; Google Pixel 6)",
      "Api-Key": client.apiKey,
      Token: token,
      "Content-Type": "application/json; charset=utf-8",
    },
    body: JSON.stringify(body),
  });
  const data = await res.json();
  const code = Number(data.Code ?? -1);
  if (res.ok && code === 0 && Number(data.FolderId) > 0) {
    return { id: Number(data.FolderId), name };
  }
  if (res.ok && code === 0) {
    const found = await findInFolder(client, parentId, name);
    if (found) return found;
  }
  throw new Error(`Folder creation failed for "${name}" (${res.status} ${JSON.stringify(data)})`);
}

async function main() {
  const client = new ChomikujClient();
  const account = await client.login(login, password);
  console.log(`Logged in as ${account.name} (id ${account.accountId})`);
  const clips = makeClips();
  const created = { folders: [] };

  let films = await findInFolder(client, 0, "Filmy");
  if (!films) {
    films = await createFolder(client, 0, "Filmy");
    created.folders.push(films.id);
    console.log("created folder: Filmy");
  }
  let seriale = await findInFolder(client, 0, "Seriale");
  if (!seriale) {
    seriale = await createFolder(client, 0, "Seriale");
    created.folders.push(seriale.id);
    console.log("created folder: Seriale");
  }

  for (const f of clips.movies) await uploadFile(client, films.id, f);

  async function ensure(parent, name) {
    let folder = await findInFolder(client, parent.id, name);
    if (!folder) {
      folder = await createFolder(client, parent.id, name);
      created.folders.push(folder.id);
      console.log(`created folder: ${name}`);
    }
    return folder;
  }

  const bb = await ensure(seriale, "Breaking Bad");
  const s1 = await ensure(bb, "Season 1");
  const s2 = await ensure(bb, "Season 2");
  await uploadFile(client, s1.id, clips.eps["Breaking Bad S01E01"]);
  await uploadFile(client, s1.id, clips.eps["Breaking Bad S01E02"]);
  await uploadFile(client, s2.id, clips.eps["Breaking Bad S02E01"]);
  await uploadFile(client, s2.id, clips.eps["Breaking Bad S02E02"]);

  const ch = await ensure(seriale, "Chernobyl");
  await uploadFile(client, ch.id, clips.eps["Chernobyl S01E01"]);
  await uploadFile(client, ch.id, clips.eps["Chernobyl S01E02"]);

  fs.writeFileSync(path.join(WORK, "created.json"), JSON.stringify(created, null, 2));
  console.log("Seeding complete.");
  console.log(`Filmy folder id: ${films.id}`);
  console.log(`Seriale folder id: ${seriale.id}`);
}

main().catch((e) => {
  console.error("Seeding failed:", e.message || e);
  process.exit(1);
});
