import { readFile } from 'node:fs/promises';
import { createServer } from 'node:http';
import { pathToFileURL } from 'node:url';
import { buildPaymentIntent } from './pay.mjs';
import { seekerSignals } from './seeker.mjs';

const landing = await readFile(new URL('./landing.html', import.meta.url));
const practiceQr = await readFile(new URL('../docs/evidence/live-devnet-payment-qr.png', import.meta.url));

const ALPHABET = '123456789ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnopqrstuvwxyz';
const SOURCE_DOC = 'https://docs.coingecko.com/reference/token-data-contract-address';
const API = 'https://pro-api.coingecko.com/api/v3/onchain';
const ENDPOINT = API + '/networks/solana/tokens/';
export const tokenUrl = (mint) => ENDPOINT + mint + '?include=top_pools';
export const infoUrl = (mint) => ENDPOINT + mint + '/info';
// Wider pool list (same CoinGecko ranking as include=top_pools, 20 per page) so spoofed pools can be skipped.
export const poolsUrl = (mint) => ENDPOINT + mint + '/pools?sort=h24_volume_usd_liquidity_desc&page=1';
export const changeUrl = (mint) => API + '/simple/networks/solana/token_price/' + mint +
  '?include_24hr_price_change=true&include_24hr_vol=true&include_total_reserve_in_usd=true';
const TTL_MS = 30_000;
const MAX_ACTIVE = 8;
const MAX_PER_MINUTE = 45;
const MAX_CACHE_SIZE = 128;
const MAX_BODY = 8_192;
const ATTRIBUTION = 'Data by CoinGecko API';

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

// CoinGecko returns very long decimal strings (e.g. total_reserve_in_usd with 100+ fractional digits).
// Keep short values exactly; for long ones keep every integer digit and truncate the fraction to 18 digits.
export function decimal(s) {
  if (typeof s !== 'string' || s.length > 400 || !/^\d+(\.\d+)?$/.test(s)) return null;
  if (s.length <= 120) return s;
  const [i, f] = s.split('.');
  if (i.length > 60) return null;
  return f ? i + '.' + f.slice(0, 18) : i;
}
// USD totals (reserves, volume, market cap) are shown to the cent; price keeps its precision.
export const usd = (s) => {
  const d = decimal(s);
  if (d === null) return null;
  const [i, f = ''] = d.split('.');
  return f ? i + '.' + (f + '00').slice(0, 2) : i;
};
const signed = (s) => {
  if (typeof s === 'number' && Number.isFinite(s)) s = String(s);
  if (typeof s !== 'string' || s.length > 60 || !/^-?\d+(\.\d+)?$/.test(s)) return null;
  const [i, f] = s.split('.');
  return f ? i + '.' + f.slice(0, 4) : i;
};
const text = (s, fallback) => typeof s === 'string' ? s.replace(/[\p{Cc}\p{Cf}]/gu, '').trim().slice(0, 80) || fallback : fallback;
const flag = (s) => s === 'yes' || s === 'no' || s === 'unknown' ? s : null;
const fail = (status, detail) => Object.assign(new Error(detail), { status });
const isBig = (usd, floor) => usd !== null && BigInt(usd.split('.')[0]) >= floor;

const POOL_YOUNG_MS = 30 * 24 * 3600 * 1000;
const POOL_SUSPECT_FLOOR_USD = 1_000_000;
// A pool created in the last 30 days that reports at least $1M in reserves but trades under 5% of that
// in 24h is treated as an inflated-liquidity listing (e.g. look-alike "MONERO / SOL" pools on wrapped SOL).
export function isSuspectPool(p, nowMs) {
  const a = p?.attributes || {};
  const reserve = Number(a.reserve_in_usd);
  const volume = Number(a.volume_usd?.h24);
  const created = Date.parse(a.pool_created_at);
  if (!Number.isFinite(reserve) || reserve < POOL_SUSPECT_FLOOR_USD) return false;
  if (!Number.isFinite(created) || !Number.isFinite(nowMs) || nowMs - created > POOL_YOUNG_MS) return false;
  return !(Number.isFinite(volume) && volume >= reserve * 0.05);
}

function topPools(payload, mint, extraPools, nowMs) {
  const ids = (payload?.data?.relationships?.top_pools?.data || []).map(p => p?.id);
  const byId = new Map((Array.isArray(payload?.included) ? payload.included : [])
    .filter(p => p?.type === 'pool').map(p => [p.id, p]));
  const ranked = ids.map(id => byId.get(id)).filter(Boolean);
  const seen = new Set(ranked.map(p => p.id));
  for (const p of Array.isArray(extraPools?.data) ? extraPools.data : []) {
    if (p?.type === 'pool' && !seen.has(p.id)) { seen.add(p.id); ranked.push(p); }
  }
  const hidden = ranked.filter(p => isSuspectPool(p, nowMs));
  const pools = ranked.filter(p => !isSuspectPool(p, nowMs)).slice(0, 3).map(p => {
    const a = p.attributes || {};
    const rel = p.relationships || {};
    return {
      address: text(a.address, null),
      name: text(a.name, 'Pool'),
      dex: text(rel.dex?.data?.id, null),
      reserveUsd: usd(a.reserve_in_usd),
      volume24hUsd: usd(a.volume_usd?.h24),
      tokenIsBase: rel.base_token?.data?.id === 'solana_' + mint,
    };
  });
  return { pools, hidden: hidden.map(p => text(p.attributes?.name, 'Pool')) };
}

function safetyFrom(info, mint) {
  const a = info?.data?.attributes;
  if (!a || a.address !== mint) return null;
  const score = typeof a.gt_score === 'number' && Number.isFinite(a.gt_score) ? Math.round(a.gt_score * 10) / 10 : null;
  const holders = a.holders && typeof a.holders === 'object' ? a.holders : null;
  return {
    mintAuthority: flag(a.mint_authority),
    freezeAuthority: flag(a.freeze_authority),
    honeypot: flag(a.is_honeypot),
    gtScore: score,
    gtVerified: typeof a.gt_verified === 'boolean' ? a.gt_verified : null,
    holderCount: Number.isSafeInteger(holders?.count) ? holders.count : null,
    top10HolderPct: signed(holders?.distribution_percentage?.top_10),
  };
}

export function toScreenData(payload, mint, fetchedAt, extras = {}) {
  const d = payload?.data;
  const a = d?.attributes;
  if (d?.type !== 'token' || a?.address !== mint) throw fail(502, 'The provider returned a different token.');
  const simple = extras.simple?.data?.attributes;
  const priceUsd = decimal(a.price_usd);
  const reserveUsd = usd(a.total_reserve_in_usd);
  const volume24hUsd = usd(a.volume_usd?.h24) ?? usd(simple?.h24_volume_usd?.[mint]);
  const priceChange24hPct = signed(simple?.h24_price_change_percentage?.[mint]);
  const { pools, hidden } = topPools(payload, mint, extras.pools, Date.parse(fetchedAt));
  const safety = safetyFrom(extras.info, mint);
  const flags = [];
  if (safety?.mintAuthority === 'yes') flags.push('Mint authority is still active (supply can change).');
  if (safety?.freezeAuthority === 'yes') flags.push('Freeze authority is still active (balances can be frozen).');
  if (safety?.honeypot === 'yes') flags.push('CoinGecko flags this token as a possible honeypot.');
  if (safety?.honeypot === 'unknown') flags.push('CoinGecko has not assessed sell restrictions (honeypot) for this token.');
  if (safety?.top10HolderPct !== null && safety?.top10HolderPct !== undefined && Number(safety.top10HolderPct) > 50)
    flags.push('Top 10 holders own ' + safety.top10HolderPct + '% of supply.');
  if (safety === null) flags.push('CoinGecko security data is unavailable for this mint.');
  if (hidden.length > 0)
    flags.push('Skipped ' + hidden.length + ' new pool' + (hidden.length === 1 ? '' : 's') + ' (' + [...new Set(hidden)].slice(0, 2).join(', ') +
      ') whose reported reserves are far above 24h volume. Total reserves may include them.');
  const decision = priceUsd === null || reserveUsd === null ? 'Incomplete market data' :
    /^0+(\.0+)?$/.test(priceUsd) ? 'No reported price' :
    !isBig(reserveUsd, 10_000n) ? 'Low reported reserves' :
    safety?.honeypot === 'yes' ? 'Possible honeypot: do not pay with this token' :
    safety?.mintAuthority === 'yes' || safety?.freezeAuthority === 'yes' ? 'Authority still active: review before paying' :
    'Review the market data';
  const unavailable = Object.entries({ priceUsd, reserveUsd, volume24hUsd, priceChange24hPct, safety, topPool: pools[0] ?? null })
    .filter(([, v]) => v === null).map(([k]) => k);
  return {
    mode: 'live', network: 'solana', mint, fetchedAt,
    name: text(a.name, 'Solana token'), symbol: text(a.symbol, 'Unknown'),
    priceUsd, reserveUsd, volume24hUsd, priceChange24hPct,
    marketCapUsd: usd(a.market_cap_usd), fdvUsd: usd(a.fdv_usd),
    topPool: pools[0] ?? null, topPools: pools, hiddenPoolCount: hidden.length,
    safety, flags, decision,
    completeness: unavailable.length === 0 ? 'complete' : 'partial', unavailable,
    attribution: ATTRIBUTION,
    source: {
      provider: 'CoinGecko API', attribution: ATTRIBUTION,
      metric: 'token price, pool reserves, 24h volume and change, top pools, security and holder signals',
      endpoints: [
        '/onchain/networks/solana/tokens/{mint}?include=top_pools',
        '/onchain/networks/solana/tokens/{mint}/info',
        '/onchain/networks/solana/tokens/{mint}/pools',
        '/onchain/simple/networks/solana/token_price/{mint}',
      ],
      documentation: SOURCE_DOC,
    },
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
  seekerLookup = seekerSignals,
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
      const init = {
        headers: { 'x-cg-pro-api-key': key, accept: 'application/json' },
        redirect: 'error', signal: AbortSignal.timeout(6_000),
      };
      // Optional enrichments: a failure there marks fields unavailable, never invents them.
      const optional = (url) => fetcher(url, init)
        .then(res => res.ok ? res.json() : null).catch(() => null);
      const [primary, info, simple, pools] = await Promise.all([
        fetcher(tokenUrl(mint), init).then(res => ({ res }), () => ({ res: null })),
        optional(infoUrl(mint)),
        optional(changeUrl(mint)),
        optional(poolsUrl(mint)),
      ]);
      const r = primary.res;
      if (!r) throw fail(503, 'CoinGecko could not be reached.');
      if (r.status === 404) throw fail(404, 'No CoinGecko market data for this mint.');
      if (r.status === 429) throw fail(429, 'CoinGecko is busy. Try again shortly.');
      if (!r.ok) throw fail(502, 'CoinGecko data is unavailable.');
      let payload;
      try { payload = await r.json(); }
      catch { throw fail(502, 'CoinGecko returned an unexpected response.'); }
      const value = toScreenData(payload, mint, new Date(clock()).toISOString(), { info, simple, pools });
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
    const path = req.url?.split('?')[0];
    if (req.method === 'GET' || req.method === 'HEAD') {
      if (path === '/app') {
        res.writeHead(200, { 'content-type': 'text/html; charset=utf-8', 'x-content-type-options': 'nosniff' });
        return res.end(req.method === 'GET' ? landing : undefined);
      }
      if (path === '/live-devnet-payment-qr.png') {
        res.writeHead(200, { 'content-type': 'image/png', 'x-content-type-options': 'nosniff' });
        return res.end(req.method === 'GET' ? practiceQr : undefined);
      }
    }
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
    const seeker = /^\/api\/seeker\/([A-Za-z0-9]{32,44})$/.exec(req.url || '');
    if (seeker) {
      if (!isPubkey(seeker[1])) return respond(400, { error: 'Expected a Solana wallet address at /api/seeker/:owner.' });
      try { return respond(200, await seekerLookup(seeker[1])); }
      catch (err) { return respond(err.status || 502, { error: err.status ? err.message : 'Seeker signals are unavailable.' }); }
    }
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
