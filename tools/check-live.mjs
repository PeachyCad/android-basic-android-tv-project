// Node 22+. Only run against a dedicated, already running Android TV emulator.
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { once } from 'node:events';

const serial = process.argv[2];
assert.match(serial ?? '', /^emulator-\d+$/, 'Expected an emulator serial');
const adb = (...args) => execFileSync('adb', ['-s', serial, ...args], {encoding: 'utf8'}).trim();
assert.equal(adb('shell', 'getprop', 'ro.kernel.qemu'), '1');
const code = readFileSync(0, 'utf8').trim();
assert.match(code, /^\d{8}$/, 'Expected the eight digits from the test screen on stdin');
const examples = JSON.parse(readFileSync(new URL('../contract/examples.json', import.meta.url)));
const port = adb('forward', 'tcp:0', 'tcp:8787');
const host = '127.0.0.1:' + port;
const clients = [];
function socket() {
  const ws = new WebSocket('ws://' + host + '/ws/' + code);
  clients.push(ws);
  return ws;
}
async function read(ws) {
  const [event] = await once(ws, 'message', {signal: AbortSignal.timeout(5000)});
  return JSON.parse(event.data);
}
async function update(sender, receiver, sensitivity) {
  const replies = Promise.all([read(sender), read(receiver)]);
  sender.send(JSON.stringify({type: 'patch', settings: {sensitivity}}));
  const [first, second] = await replies;
  assert.deepEqual(first, second);
  assert.equal(first.settings.sensitivity, sensitivity);
}

try {
  for (const path of ['/', '/flutter_bootstrap.js', '/main.dart.js', '/canvaskit/canvaskit.wasm']) {
    const res = await fetch('http://' + host + path, {signal: AbortSignal.timeout(15000)});
    assert.equal(res.status, 200, path);
    assert.ok((await res.arrayBuffer()).byteLength > 0, path);
  }
  const a = socket(), b = socket();
  const [initial, other] = await Promise.all([read(a), read(b)]);
  assert.equal(initial.type, 'snapshot');
  assert.deepEqual(initial, other);
  for (const [message, expected] of examples.invalid) {
    const reply = read(a);
    a.send(JSON.stringify(message));
    assert.deepEqual(await reply, {type:'error', code:expected});
  }
  const saved = initial.settings.sensitivity;
  try {
    await update(a, b, saved === 77 ? 76 : 77);
    await update(b, a, 63);
    const next = await read(socket());
    assert.deepEqual(next.settings, {...initial.settings, sensitivity:63});
  } finally {
    if (a.readyState === WebSocket.OPEN && b.readyState === WebSocket.OPEN) {
      await update(a, b, saved);
    }
  }
  assert.deepEqual(await read(socket()), initial);
  console.log('APK assets, invalid patches, two clients, reconnect and restored settings OK');
} finally {
  for (const ws of clients) ws.close();
  adb('forward', '--remove', 'tcp:' + port);
}
