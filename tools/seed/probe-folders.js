"use strict";
/* Probes folder-creation endpoints; prints status + body. Deletes anything it creates. */
const crypto = require("node:crypto");
const { ChomikujClient } = require("D:/projects/chomik-explorer/src/main/api.js");

const login = process.argv[2] || process.env.CHOMIK_LOGIN;
const password = process.argv[3] || process.env.CHOMIK_PASSWORD;

function signFor(pathStr, query, body) {
  let raw = pathStr.startsWith("/") ? pathStr.slice(1) : pathStr;
  if (query) raw += "?" + query;
  if (body != null) raw += body;
  raw += "wzrwYua$.DSe8suk!`'2";
  return crypto.createHash("md5").update(raw, "utf8").digest("hex");
}

async function main() {
  const client = new ChomikujClient();
  await client.login(login, password);
  const ua = "android/3.8.4 (probe; Google Pixel 6)";
  const tries = [
    ["POST", "/api/v3/folders/create", { FolderName: "probe_a", ParentId: 0 }],
    ["POST", "/api/v3/folders/create", { NewName: "probe_b", ParentId: 0 }],
    ["POST", "/api/v3/folders/create", { Title: "probe_c", ParentId: 0 }],
    ["POST", "/api/v3/folders/create", { FolderName: "probe_d", ParentId: 0, Name: "probe_d" }],
  ];
  for (const [method, path, body] of tries) {
    const qs = new URLSearchParams(body).toString();
    const bodyStr = method === "GET" ? null : JSON.stringify(body);
    const token = signFor(path, method === "GET" ? qs : null, bodyStr);
    const url = "https://mobile.chomikuj.pl" + path + (method === "GET" ? "?" + qs : "");
    const res = await fetch(url, {
      method,
      headers: {
        "User-Agent": ua,
        "Api-Key": client.apiKey,
        Token: token,
        "Content-Type": "application/json; charset=utf-8",
      },
      body: bodyStr,
    });
    const text = (await res.text()).slice(0, 300);
    console.log(`${method} ${path} -> ${res.status} ${text}`);
  }
  // Cleanup probes.
  const root = await client.listFolder(0, 1);
  const probes = root.folders.filter((f) => f.name.startsWith("probe_"));
  if (probes.length) {
    await client.deleteItems([], probes.map((f) => f.id));
    console.log("deleted probes:", probes.map((f) => f.name).join(", "));
  }
}

main().catch((e) => {
  console.error("probe failed:", e.message || e);
  process.exit(1);
});
