import { createServer } from 'node:http';
import { pathToFileURL } from 'node:url';
import { buildPaymentIntent } from './pay.mjs';

const ALPHABET = '123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz';
const SOURCE_DOC = 'https://docs.coingecko.com/reference/token-data-contract-address';
const ENDPOINT = 'https://pro-api.coingecko.com/api/v3/onchain/networks/solana/tokens/';
const TTL_MS = 30_000;
const MAX_ACTIVE = 8;
const MAX_PER_MINUTE = 45;
const MAX_CACHE_SIZE = 128;
const MAX_BODY = 8_192;

export function isPubkey(value) {
  if (typeof value !== 'string' || value.length < 32 || value.length > 44) return false;
  let n = 0n;
  for (const x of value) {
    const d = ALPHABET.indexOf(x);
    if (d < 0) return false;
    n = n * 58n + BigInt(d);
  }
  let bytes = value.match(/^1*/)[0].length;
  for (; n > 0n; n >>= 8n) bytes++;
  return bytes === 32;
}

const decimal = (s) => typeof s === 'string' && s.length <= 120 && /^\d+(\.\d+)?$/.test(s) ? s : null;
const text = (s, fallback) => typeof s === 'string' ? s.replace(/[\p{Cc}\p{Cf}]/gu, '').trim().slice(0, 80) || fallback : fallback;
const fail = (status, detail) => Object.assign(new Error(detail), { status });

export function toScreenData(payload, mint, fetchedAt) {
  const d = payload?.data;
  const a = d?.attributes;
  if (d?.type !== 'token' || a?.address !== mint) throw fail(502, 'The provider returned a different token.');
  const priceUsd = decimal(a.price_usd);
  const reserveUsd = decimal(a.total_reserve_in_usd);
  const decision = priceUsd === null || reserveUsd === null ? 'Incomplete market data' :
    /^0+(\.0+)?$/.test(priceUsd) ? 'No reported price' :
    BigInt(reserveUsd.split('.')[0]) < 10_000n ? 'Low reported reserves' : 'Review the market data';
  return {
    mode: 'live', network: 'solana', mint, fetchedAt,
    name: text(a.name, 'Solana token'), symbol: text(a.symbol, 'Unknown'),
    priceUsd, reserveUsd, decision,
    source: { provider: 'CoinGecko API', metric: 'token price and reported pool reserves', documentation: SOURCE_DOC },
  };
}

async function readJson(req) {
  const chunks = [];
  let size = 0;
  for await (const chunk of req) {
    size += chunk.length;
    if (size > MAX_BODY) throw fail(413, 'Request body is too large.');
    chunks.push(chunk);
  }
  if (size === 0) throw fail(400, 'Expected a JSON body.');
  try {
    return JSON.parse(Buffer.concat(chunks).toString('utf8'));
  } catch {
    throw fail(400, 'Body must be JSON.');
  }
}

export function makeServer({
  key,
  fetcher = fetch,
  clock = Date.now,
  payBuilder = buildPaymentIntent,
  rpcUrl = process.env.SOLANA_RPC_URL || 'https://api.devnet.solana.com',
  network = process.env.SOLANA_NETWORK || 'devnet',
} = {}) {
  const cache = new Map();
  const inflight = new Map();
  let attempts = [];
  async function lookup(mint) {
    const saved = cache.get(mint);
    if (saved && saved.expires > clock()) return saved.value;
    if (inflight.has(mint)) return inflight.get(mint);
    attempts = attempts.filter(time => clock() - time < 60_000);
    if (inflight.size >= MAX_ACTIVE || attempts.length >= MAX_PER_MINUTE)
      throw fail(429, 'Market lookup is busy. Try again shortly.');
    attempts.push(clock());
    let read;
    read = Promise.resolve().then(async () => {
      let r;
      try {
        r = await fetcher(ENDPOINT + mint, {
          headers: { 'x-cg-pro-api-key': key, accept: 'application/json' },
          redirect: 'error', signal: AbortSignal.timeout(5_000),
        });
      } catch {
        throw fail(503, 'CoinGecko could not be reached.');
      }
      if (r.status === 404) throw fail(404, 'No CoinGecko market data for this mint.');
      if (r.status === 429) throw fail(429, 'CoinGecko is busy. Try again shortly.');
      if (!r.ok) throw fail(502, 'CoinGecko data is unavailable.');
      let payload;
      try { payload = await r.json(); }
      catch { throw fail(502, 'CoinGecko returned an unexpected response.'); }
      const value = toScreenData(payload, mint, new Date(clock()).toISOString());
      cache.delete(mint);
      cache.set(mint, { value, expires: clock() + TTL_MS });
      while (cache.size > MAX_CACHE_SIZE) cache.delete(cache.keys().next().value);
      return value;
    }).finally(() => { if (inflight.get(mint) === read) inflight.delete(mint); });
    inflight.set(mint, read);
    return read;
  }

  return createServer(async (req, res) => {
    const respond = (status, value) => {
      res.writeHead(status, {
        'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store',
        'x-content-type-options': 'nosniff',
        'access-control-allow-origin': process.env.CORS_ORIGIN || '*',
        'access-control-allow-methods': 'GET, POST, OPTIONS',
        'access-control-allow-headers': 'content-type, accept',
      });
      res.end(JSON.stringify(value));
    };
    if (req.method === 'OPTIONS') return respond(204, { ok: true });
    if ((req.url === '/health' || req.url === '/') && req.method === 'GET') {
      return respond(200, { status: 'ok', network, rpcConfigured: Boolean(rpcUrl) });
    }
    if (req.url === '/api/pay/intent' && req.method === 'POST') {
      try {
        const body = await readJson(req);
        respond(200, await payBuilder(body, { rpcUrl, network }));
      } catch (err) {
        respond(err.status || 502, { error: err.status ? err.message : 'Payment intent could not be built.' });
      }
      return;
    }
    if (req.method !== 'GET') return respond(405, { error: 'Unsupported method for this route.' });
    const match = /^\/api\/token\/([A-Za-z0-9]{32,44})$/.exec(req.url || '');
    if (!match || !isPubkey(match[1])) return respond(400, { error: 'Expected a Solana mint at /api/token/:mint.' });
    if (!key) return respond(503, { error: 'Server-side CoinGecko access is not configured.' });
    try { respond(200, await lookup(match[1])); }
    catch (err) {
      // Never send provider response bodies, request headers, or credentials downstream.
      respond(err.status || 502, { error: err.status ? err.message : 'CoinGecko data is unavailable.' });
    }
  });
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const port = Number(process.env.PORT || 8787);
  const host = process.env.HOST || '127.0.0.1';
  makeServer({ key: process.env.COINGECKO_API_KEY }).listen(port, host, () => {
    console.log('Seeker data proxy listening on ' + host + ':' + port);
  });
}
