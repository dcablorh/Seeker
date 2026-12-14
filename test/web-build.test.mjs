import test from 'node:test';
import assert from 'node:assert/strict';
import { execFileSync } from 'node:child_process';
import { cpSync, mkdtempSync, readFileSync, rmSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

test('Vercel build emits the landing and practice QR at their public paths', t => {
  const config = JSON.parse(readFileSync(new URL('../vercel.json', import.meta.url)));
  const cwd = mkdtempSync(join(tmpdir(), 'seeker-web-build-'));
  t.after(() => rmSync(cwd, { recursive: true, force: true }));
  for (const path of ['web', 'backend', 'docs/evidence']) {
    cpSync(new URL('../' + path, import.meta.url), join(cwd, path), { recursive: true });
  }
  execFileSync('sh', ['-ec', config.buildCommand], { cwd });
  const read = file => readFileSync(join(cwd, config.outputDirectory, file));
  assert.equal(config.cleanUrls, true, '/app must resolve to app.html');
  assert.match(read('app.html').toString(), /src="\/live-devnet-payment-qr\.png"/);
  assert.deepEqual(read('live-devnet-payment-qr.png'),
    readFileSync(new URL('../docs/evidence/live-devnet-payment-qr.png', import.meta.url)));
  assert.ok(read('icon.png').length > 0);
  assert.equal(read('health.txt').toString().trim(), 'ok');
  assert.deepEqual(config.rewrites.map(({ source }) => source),
    ['/', '/health', '/api/token/:mint', '/api/pay/intent', '/api/seeker/:owner']);
  assert.ok(config.rewrites.every(({ destination }) => destination === '/api/index'));
});
