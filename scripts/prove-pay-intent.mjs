#!/usr/bin/env node
/**
 * Reproducible evidence: QR/payment request → live unsigned Solana Pay intent on devnet.
 * Does not invent wallet signatures. Run: node scripts/prove-pay-intent.mjs
 */
import { once } from 'node:events';
import { writeFileSync, mkdirSync } from 'node:fs';
import { makeServer } from '../backend/server.mjs';
import { Keypair } from '@solana/web3.js';

const MERCHANT = '9t9X14iN9YaoiD4sYfPbRkyavjePDMK79bD1qZ6zo8ty';
const LIVE_URI = `solana:${MERCHANT}?amount=0.001&label=Seeker%20devnet%20demo`;
const OFFLINE_URI = `solana:11111111111111111111111111111111?amount=12.50&spl-token=EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v&label=Demo%20merchant`;

function parseSolanaPay(uri) {
  if (!uri.startsWith('solana:')) throw new Error('not a solana pay uri');
  const rest = uri.slice(7);
  const q = rest.indexOf('?');
  const recipient = q < 0 ? rest : rest.slice(0, q);
  const params = Object.fromEntries(new URLSearchParams(q < 0 ? '' : rest.slice(q + 1)));
  return { recipient, amount: params.amount || null, mint: params['spl-token'] || null, label: params.label || null };
}

const payer = Keypair.generate().publicKey.toBase58();
const live = parseSolanaPay(LIVE_URI);
const offline = parseSolanaPay(OFFLINE_URI);

const server = makeServer({
  key: undefined,
  network: process.env.SOLANA_NETWORK || 'devnet',
  rpcUrl: process.env.SOLANA_RPC_URL || 'https://api.devnet.solana.com',
}).listen(0, '127.0.0.1');
if (!server.address()) await once(server, 'listening');
const base = `http://127.0.0.1:${server.address().port}`;

const health = await (await fetch(`${base}/health`)).json();

const liveRes = await fetch(`${base}/api/pay/intent`, {
  method: 'POST',
  headers: { 'content-type': 'application/json', accept: 'application/json' },
  body: JSON.stringify({
    payer,
    recipient: live.recipient,
    amount: live.amount,
    label: live.label,
  }),
});
const liveBody = await liveRes.json();

const offlineRes = await fetch(`${base}/api/pay/intent`, {
  method: 'POST',
  headers: { 'content-type': 'application/json', accept: 'application/json' },
  body: JSON.stringify({
    payer,
    recipient: offline.recipient,
    amount: '0.001',
  }),
});
const offlineBody = await offlineRes.json();

const splRes = await fetch(`${base}/api/pay/intent`, {
  method: 'POST',
  headers: { 'content-type': 'application/json', accept: 'application/json' },
  body: JSON.stringify({
    payer,
    recipient: MERCHANT,
    amount: '1',
    mint: 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v',
  }),
});
const splBody = await splRes.json();

server.close();

const evidence = {
  generatedAt: new Date().toISOString(),
  network: health.network,
  steps: [
    'Parse live Solana Pay QR/URI (native SOL, 0.001)',
    'POST /api/pay/intent against public Solana RPC for a recent blockhash',
    'Receive unsigned serialized transfer (base64) — no wallet signature claimed',
  ],
  liveUri: LIVE_URI,
  payerUsedForIntentOnly: payer,
  health,
  liveIntentHttpStatus: liveRes.status,
  liveIntent: liveBody,
  rejectedOfflineRecipientStatus: offlineRes.status,
  rejectedOfflineRecipient: offlineBody,
  rejectedSplStatus: splRes.status,
  rejectedSpl: splBody,
  honesty: 'No wallet connect or on-chain confirmation was performed in this script. Device MWA connect/sign requires Android SDK + Fake Wallet/emulator or hardware.',
};

const outDir = new URL('../docs/evidence/', import.meta.url);
mkdirSync(outDir, { recursive: true });
const outFile = new URL('pay-intent-devnet.json', outDir);
writeFileSync(outFile, JSON.stringify(evidence, null, 2) + '\n');

console.log(JSON.stringify({
  ok: liveRes.status === 200 && Boolean(liveBody.transaction) && Boolean(liveBody.recentBlockhash),
  network: liveBody.network,
  lamports: liveBody.lamports,
  recentBlockhash: liveBody.recentBlockhash,
  transactionBytesBase64Length: liveBody.transaction?.length ?? 0,
  rejectedOffline: offlineRes.status,
  rejectedSpl: splRes.status,
  evidenceFile: 'docs/evidence/pay-intent-devnet.json',
}, null, 2));

if (liveRes.status !== 200 || !liveBody.transaction || !liveBody.recentBlockhash) {
  process.exitCode = 1;
}
