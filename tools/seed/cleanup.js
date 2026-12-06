"use strict";
/* Removes only the folders created by seed.js (ids in work/created.json). */
const fs = require("node:fs");
const path = require("node:path");
const { ChomikujClient } = require("D:/projects/chomik-explorer/src/main/api.js");

const login = process.argv[2] || process.env.CHOMIK_LOGIN;
const password = process.argv[3] || process.env.CHOMIK_PASSWORD;
if (!login || !password) {
  console.error("Provide login/password via env CHOMIK_LOGIN/CHOMIK_PASSWORD or args.");
  process.exit(2);
}

const manifest = path.join(__dirname, "work", "created.json");
if (!fs.existsSync(manifest)) {
  console.error("No work/created.json — nothing to clean.");
  process.exit(1);
}
const created = JSON.parse(fs.readFileSync(manifest, "utf8"));

async function main() {
  const client = new ChomikujClient();
  await client.login(login, password);
  await client.deleteItems([], created.folders || []);
  console.log(`Deleted ${(created.folders || []).length} folders created by seed.js.`);
  fs.rmSync(path.join(__dirname, "work"), { recursive: true, force: true });
}

main().catch((e) => {
  console.error("Cleanup failed:", e.message || e);
  process.exit(1);
});
