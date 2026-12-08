import { chromium } from "playwright";
import { spawn } from "node:child_process";
import { mkdir, writeFile } from "node:fs/promises";
import assert from "node:assert/strict";
import { fileURLToPath } from "node:url";
import path from "node:path";

const root = path.dirname(path.dirname(fileURLToPath(import.meta.url)));
const artifacts = path.join(root, "tests", "artifacts");
await mkdir(artifacts, { recursive: true });
const server = spawn(
  process.execPath,
  [
    "node_modules/vite/bin/vite.js",
    "preview",
    "--host",
    "127.0.0.1",
    "--port",
    "1420",
    "--strictPort",
  ],
  { cwd: root, stdio: "pipe" },
);
let serverOutput = "";
server.stdout.on("data", (data) => {
  serverOutput += data;
});
server.stderr.on("data", (data) => {
  serverOutput += data;
});
const results = [];
let browser;
const pause = (ms) => new Promise((resolve) => setTimeout(resolve, ms));
try {
  for (let attempt = 0; attempt < 100; attempt++) {
    if (serverOutput.includes("127.0.0.1:1420")) break;
    if (server.exitCode !== null) throw new Error(serverOutput);
    await pause(100);
  }
  browser = await chromium.launch({
    executablePath: process.env.SPUDZWARE_BROWSER_PATH || undefined,
    headless: true,
    args: ["--no-sandbox"],
  });
  const page = await browser.newPage({
    viewport: { width: 1366, height: 900 },
  });
  const errors = [];
  page.on("pageerror", (error) => errors.push(error.message));
  await page.goto("http://127.0.0.1:1420", { waitUntil: "networkidle" });
  assert.equal(await page.title(), "SPUDZWARE Launcher");
  assert.equal(await page.locator("h1").innerText(), "Make yourself at home.");
  assert.match(await page.locator(".preview-strip").innerText(), /desktop/i);
  await page.screenshot({ path: path.join(artifacts, "home-1366.png") });
  results.push({
    check: "Production frontend, original artwork, and honest browser status",
    status: "passed",
  });
  await page.keyboard.press("Control+k");
  await page.getByRole("dialog", { name: "What’s next?" }).waitFor();
  await page
    .getByPlaceholder("Find an instance, server, or action…")
    .fill("VR");
  await page
    .getByRole("button", {
      name: "Set up Minecraft VR A dedicated PCVR instance",
    })
    .click();
  assert.equal(await page.locator("h1").innerText(), "Step inside your world.");
  await page.screenshot({ path: path.join(artifacts, "vr-1366.png") });
  results.push({
    check: "Keyboard command palette and VR navigation",
    status: "passed",
  });
  const nav = page.getByRole("navigation", { name: "Main navigation" });
  for (const label of [
    "Home",
    "Instances",
    "Discover",
    "Mods",
    "Modpacks",
    "VR",
    "Servers",
    "Local Hosting",
    "Downloads",
    "Screenshots",
    "Account",
    "Settings",
  ]) {
    await nav.getByRole("button", { name: label, exact: true }).click();
    assert.equal(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
      true,
      `${label} overflows`,
    );
  }
  await page
    .getByRole("navigation", { name: "Settings categories" })
    .getByRole("button", { name: "About", exact: true })
    .click();
  assert.equal(
    await page
      .locator(".about-brand img")
      .evaluate((img) => img.complete && img.naturalWidth > 0),
    true,
  );
  results.push({
    check: "All twelve pages and production branding asset",
    status: "passed",
  });
  for (const [width, height] of [
    [960, 640],
    [1920, 1080],
    [2560, 1440],
    [3840, 2160],
  ]) {
    await page.setViewportSize({ width, height });
    await nav.getByRole("button", { name: "Home", exact: true }).click();
    assert.equal(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
      true,
      `Home overflows at ${width}`,
    );
    const settingBounds = await nav
      .getByRole("button", { name: "Settings", exact: true })
      .boundingBox();
    assert.ok(
      settingBounds && settingBounds.y + settingBounds.height <= height,
      `Settings clipped at ${width}x${height}`,
    );
    if (width === 960)
      await page.screenshot({ path: path.join(artifacts, "home-960.png") });
    await nav.getByRole("button", { name: "VR", exact: true }).click();
    assert.equal(
      await page.evaluate(
        () => document.documentElement.scrollWidth <= innerWidth,
      ),
      true,
      `VR overflows at ${width}`,
    );
    results.push({
      check: `Layout and complete navigation at ${width}×${height}`,
      status: "passed",
    });
  }
  await page.setViewportSize({ width: 1366, height: 900 });
  await page.keyboard.press("Control+n");
  const wizard = page.getByRole("dialog", { name: "Choose your Minecraft" });
  await wizard.waitFor();
  assert.match(await wizard.innerText(), /Open the desktop application/);
  await page.keyboard.press("Escape");
  assert.equal(await wizard.count(), 0);
  results.push({
    check:
      "Create shortcut, desktop-only service message, and Escape dismissal",
    status: "passed",
  });
  await page.emulateMedia({ reducedMotion: "reduce" });
  const duration = await page
    .locator(".button")
    .first()
    .evaluate((el) => getComputedStyle(el).transitionDuration);
  assert.ok(parseFloat(duration) <= 0.001, duration);
  assert.deepEqual(errors, []);
  results.push({
    check: "Reduced motion and no uncaught frontend errors",
    status: "passed",
  });
  const report = {
    tested_at: new Date().toISOString(),
    backend:
      "Real browser interface preview; no mocked desktop bridge or fabricated instances",
    status: "passed",
    checks: results,
  };
  await writeFile(
    path.join(root, "tests", "ui-results.json"),
    JSON.stringify(report, null, 2) + "\n",
  );
  console.log(JSON.stringify(report, null, 2));
} finally {
  await browser?.close();
  server.kill("SIGTERM");
}
