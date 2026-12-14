import test from 'node:test';
import assert from 'node:assert/strict';
import { once } from 'node:events';
import { decimal, isPubkey, makeServer, toScreenData, tokenUrl, isSuspectPool } from '../backend/server.mjs';

const USDC = 'EPjFWdd5AufqSSqeM2qN1xzybapC8G4wEGGkZwyTDt1v';
const WSOL = 'So11111111111111111111111111111111111111112';
const sample = (address = USDC, values = {}) => ({
  data: { type: 'token', attributes: { address, name: 'USD Coin', symbol: 'USDC', price_usd: '1.00',
    total_reserve_in_usd: '23456.000000000000000000000000001', ...values } },
});
async function start(t, config) {
  const server = makeServer(config).listen(0, '127.0.0.1');
  t.after(() => new Promise(resolve => server.close(resolve)));
  if (!server.address()) await once(server, 'listening');
  return 'http://127.0.0.1:' + server.address().port;
}

test('validates the actual base58 decoded key length', () => {
  for (const a of [USDC, WSOL, '1'.repeat(32)]) assert.equal(isPubkey(a), true);
  for (const a of ['1'.repeat(44), 'z'.repeat(44), '0'.repeat(32), 'file:///dev/null', null])
    assert.equal(isPubkey(a), false);
});

test('provider map keeps USD totals to the cent and does not call missing market data safe', () => {
  const actual = toScreenData(sample(), USDC, '2026-12-10T10:00:00.000Z');
  assert.equal(actual.reserveUsd, '23456.00'); // USD totals are shown to the cent
  assert.equal(actual.source.provider, 'CoinGecko API');
  const partial = toScreenData(sample(USDC, { price_usd: null }), USDC, 'now');
  assert.equal(partial.decision, 'Incomplete market data');
  assert.equal(partial.priceUsd, null);
  assert.equal(toScreenData(sample(USDC, { total_reserve_in_usd: '123.0' }), USDC, 'now').decision, 'Low reported reserves');
  assert.equal(toScreenData(sample(USDC, { total_reserve_in_usd: '9999.99999999999999999' }), USDC, 'now').decision, 'Low reported reserves');
  assert.throws(() => toScreenData(sample(WSOL), USDC, 'now'), /different token/);
});

test('HTTP entry: mismatched data never becomes a token result', async t => {
  const base = await start(t, { key: 'test-only', fetcher: async () => Response.json(sample(WSOL)) });
  const r = await fetch(base + '/api/token/' + USDC);
  assert.equal(r.status, 502);
  assert.deepEqual(await r.json(), { error: 'The provider returned a different token.' });
});

test('HTTP entry: exact requests coalesce and refresh after TTL', async t => {
  let n = 0;
  let millis = Date.parse('2026-12-10T12:00:00Z');
  const base = await start(t, { key: 'test-only', clock: () => millis, fetcher: async (url, init) => {
    assert.ok(url.startsWith('https://pro-api.coingecko.com/api/v3/onchain/'));
    assert.equal(init.headers['x-cg-pro-api-key'], 'test-only');
    assert.equal(init.redirect, 'error');
    if (url !== tokenUrl(USDC)) return new Response('{}', { status: 404 });
    n++;
    await new Promise(resolve => setTimeout(resolve, 30));
    return Response.json(sample());
  }});
  const lookup = async () => {
    const r = await fetch(base + '/api/token/' + USDC);
    assert.equal(r.status, 200);
    const j = await r.json();
    assert.equal(j.mint, USDC);
    assert.ok(!JSON.stringify(j).includes('test-only'));
    return j.fetchedAt;
  };
  const [a, b] = await Promise.all([lookup(), lookup()]);
  assert.equal(a, b); assert.equal(n, 1); assert.equal(await lookup(), a); assert.equal(n, 1);
  millis += 31_000;
  assert.notEqual(await lookup(), a); assert.equal(n, 2);
});

test('HTTP entry: no key, invalid route and method are explicit', async t => {
  const base = await start(t, {});
  const health = await (await fetch(base + '/health')).json();
  assert.equal(health.status, 'ok');
  assert.equal(health.network, 'devnet');
  assert.equal((await fetch(base + '/api/token/' + USDC)).status, 503);
  assert.equal((await fetch(base + '/api/token/not-a-mint')).status, 400);
  assert.equal((await fetch(base + '/health', { method: 'POST' })).status, 405);
});

test('pay intent: builds unsigned SOL transfer from a real blockhash factory', async t => {
  const payer = '9t9X14iN9YaoiD4sYfPbRkyavjePDMK79bD1qZ6zo8ty';
  const recipient = 'So11111111111111111111111111111111111111112';
  const base = await start(t, {
    payBuilder: async (body) => {
      assert.equal(body.payer, payer);
      assert.equal(body.recipient, recipient);
      assert.equal(body.amount, '0.001');
      return {
        mode: 'live', network: 'devnet', kind: 'sol-transfer',
        payer, recipient, amountSol: '0.001', lamports: 1_000_000,
        recentBlockhash: '11111111111111111111111111111111',
        lastValidBlockHeight: 1,
        transaction: Buffer.from('deadbeef', 'hex').toString('base64'),
        disclaimer: 'test',
      };
    },
  });
  const r = await fetch(base + '/api/pay/intent', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ payer, recipient, amount: '0.001' }),
  });
  assert.equal(r.status, 200);
  const j = await r.json();
  assert.equal(j.mode, 'live');
  assert.equal(j.lamports, 1_000_000);
  assert.ok(j.transaction);
});

test('pay intent: offline system recipient and SPL are rejected without claiming success', async t => {
  const { buildPaymentIntent } = await import('../backend/pay.mjs');
  await assert.rejects(
    () => buildPaymentIntent({
      payer: '9t9X14iN9YaoiD4sYfPbRkyavjePDMK79bD1qZ6zo8ty',
      recipient: '11111111111111111111111111111111',
      amount: '0.001',
    }, { connectionFactory: () => ({ getLatestBlockhash: async () => ({ blockhash: 'x', lastValidBlockHeight: 1 }) }) }),
    /offline demo recipient/i,
  );
  await assert.rejects(
    () => buildPaymentIntent({
      payer: '9t9X14iN9YaoiD4sYfPbRkyavjePDMK79bD1qZ6zo8ty',
      recipient: '9t9X14iN9YaoiD4sYfPbRkyavjePDMK79bD1qZ6zo8ty',
      amount: '1',
      mint: USDC,
    }),
    /SPL settle/i,
  );
});

test('HTTP entry: provider errors do not echo upstream private response text', async t => {
  const base = await start(t, { key: 'test-only', fetcher: async () => new Response('private upstream', { status: 429 }) });
  const r = await fetch(base + '/api/token/' + USDC);
  assert.equal(r.status, 429);
  assert.match(await r.text(), /CoinGecko is busy/);
});

const BONK = 'DezXAZ8z7PnrnRJjz3wXBoRgixCa6xjnB7YaB1pPB263';
const longReserve = '1296277.' + '5729884138'.repeat(15);
const bonkToken = {
  data: { type: 'token', attributes: { address: BONK, name: 'Bonk', symbol: 'Bonk', price_usd: '0.000001912499738',
    total_reserve_in_usd: longReserve, volume_usd: { h24: '251653.492303144' }, market_cap_usd: '168288987.25916' },
    relationships: { top_pools: { data: [{ id: 'solana_POOL1', type: 'pool' }] } } },
  included: [{ id: 'solana_POOL1', type: 'pool', attributes: { address: 'POOL1', name: 'Bonk / SOL', reserve_in_usd: '183725.03',
    volume_usd: { h24: '101325.4' } }, relationships: { dex: { data: { id: 'orca' } }, base_token: { data: { id: 'solana_' + BONK } } } }],
};
const bonkInfo = { data: { attributes: { address: BONK, mint_authority: 'no', freeze_authority: 'yes', is_honeypot: 'unknown',
  gt_score: 54.51208, gt_verified: true, holders: { count: 1015301, distribution_percentage: { top_10: '40.3922' } } } } };
const bonkSimple = { data: { attributes: { h24_price_change_percentage: { [BONK]: '3.0898342833' } } } };

test('long CoinGecko reserve strings are kept (fraction truncated), not dropped as incomplete', () => {
  assert.equal(decimal(longReserve), '1296277.572988413857298841');
  assert.equal(decimal('1'.repeat(61) + '.' + '1'.repeat(80)), null);
  const a = toScreenData(bonkToken, BONK, 'now', { info: bonkInfo, simple: bonkSimple });
  assert.equal(a.reserveUsd, '1296277.57');
  assert.equal(a.volume24hUsd, '251653.49');
  assert.equal(a.priceChange24hPct, '3.0898');
  assert.equal(a.topPool.dex, 'orca');
  assert.equal(a.topPool.tokenIsBase, true);
  assert.equal(a.safety.freezeAuthority, 'yes');
  assert.equal(a.safety.gtScore, 54.5);
  assert.equal(a.decision, 'Authority still active: review before paying');
  assert.ok(a.flags.some(f => /Freeze authority/.test(f)));
  assert.equal(a.completeness, 'complete');
  assert.equal(a.attribution, 'Data by CoinGecko API');
});

test('missing enrichments are reported unavailable, never invented', () => {
  const a = toScreenData(bonkToken, BONK, 'now', {});
  assert.equal(a.safety, null);
  assert.equal(a.priceChange24hPct, null);
  assert.equal(a.completeness, 'partial');
  assert.deepEqual(a.unavailable.sort(), ['priceChange24hPct', 'safety']);
  assert.ok(a.flags.some(f => /security data is unavailable/.test(f)));
});

test('HTTP entry: enrichment endpoints feed one response; failures degrade to unavailable', async t => {
  const seen = [];
  const base = await start(t, { key: 'test-only', fetcher: async (url) => {
    seen.push(url);
    if (url === tokenUrl(BONK)) return Response.json(bonkToken);
    if (url.endsWith('/info')) return Response.json(bonkInfo);
    throw new Error('network down');
  }});
  const r = await fetch(base + '/api/token/' + BONK);
  assert.equal(r.status, 200);
  const j = await r.json();
  assert.equal(seen.length, 4); // token, info, price change, pools
  assert.equal(j.safety.mintAuthority, 'no');
  assert.equal(j.priceChange24hPct, null);
  assert.deepEqual(j.unavailable, ['priceChange24hPct']);
  assert.ok(!JSON.stringify(j).includes('test-only'));
});

test('recent pools with reserves far above 24h volume are skipped as top pools', () => {
  const now = '2026-12-14T20:00:00.000Z';
  const pool = (id, name, reserve, vol, created, dex = 'raydium-clmm') => ({ id: 'solana_' + id, type: 'pool',
    attributes: { address: id, name, reserve_in_usd: reserve, volume_usd: { h24: vol }, pool_created_at: created },
    relationships: { dex: { data: { id: dex } }, base_token: { data: { id: 'solana_FAKE' } } } });
  const fake = pool('P1', 'MONERO / SOL', '1667455282.49', '3330853.1', '2026-12-13T20:01:24Z');
  const token = { ...bonkToken, data: { ...bonkToken.data, relationships: { top_pools: { data: [{ id: 'solana_P1', type: 'pool' }] } } },
    included: [fake] };
  const extra = { data: [fake, pool('P2', 'SOL / USDC', '14224850.1', '64631296.2', '2026-05-01T00:00:00Z', 'orca'),
    pool('P3', 'Old / SOL', '50000000', '1000', '2025-01-01T00:00:00Z')] };
  const a = toScreenData(token, BONK, now, { info: bonkInfo, simple: bonkSimple, pools: extra });
  assert.equal(a.topPool.name, 'SOL / USDC');
  assert.equal(a.topPool.dex, 'orca');
  assert.deepEqual(a.topPools.map(p => p.name), ['SOL / USDC', 'Old / SOL']);
  assert.equal(a.hiddenPoolCount, 1);
  assert.ok(a.flags.some(f => /Skipped 1 new pool \(MONERO \/ SOL\)/.test(f)));
  assert.equal(isSuspectPool(fake, Date.parse(now)), true);
});

test('GET /api/seeker/:owner returns Genesis Token and SKR signals; bad addresses are rejected', async t => {
  const owner = '6cd32qbfkJJ8jWrt6XiGpnoLwh5HToxXhJ6Rz9Qs4zbN';
  const base = await start(t, { key: 'test-only', seekerLookup: async (o) => ({ owner: o, genesisToken: { held: true } }) });
  const r = await fetch(base + '/api/seeker/' + owner);
  assert.equal(r.status, 200);
  assert.equal((await r.json()).genesisToken.held, true);
  assert.equal((await fetch(base + '/api/seeker/' + '0'.repeat(40))).status, 400);
});

test('Genesis Token check requires Token-2022, the SGT mint authority and the SGT group', async () => {
  const { seekerSignals, isGenesisMint, SGT_GROUP, SGT_MINT_AUTHORITY, TOKEN_2022, SKR_MINT } = await import('../backend/seeker.mjs');
  const mintAcc = (authority, group, owner = TOKEN_2022) => ({ owner, data: { parsed: { type: 'mint', info: { mintAuthority: authority,
    extensions: [{ extension: 'tokenGroupMember', state: { group } }] } } } });
  assert.equal(isGenesisMint(mintAcc(SGT_MINT_AUTHORITY, SGT_GROUP)), true);
  assert.equal(isGenesisMint(mintAcc('Fake1111111111111111111111111111', SGT_GROUP)), false);
  assert.equal(isGenesisMint(mintAcc(SGT_MINT_AUTHORITY, 'OtherGroup')), false);
  assert.equal(isGenesisMint(mintAcc(SGT_MINT_AUTHORITY, SGT_GROUP, 'TokenkegQfeZyiNwAJbNbGKPFXCWuBvf9Ss623VQ5DA')), false);
  const nft = (mint) => ({ account: { data: { parsed: { info: { mint, tokenAmount: { amount: '1', decimals: 0 } } } } } });
  const fetcher = async (_url, init) => {
    const { method, params } = JSON.parse(init.body);
    if (method === 'getTokenAccountsByOwner' && params[1].programId) return Response.json({ result: { value: [nft('M1'), nft('M2')] } });
    if (method === 'getTokenAccountsByOwner' && params[1].mint === SKR_MINT)
      return Response.json({ result: { value: [{ account: { data: { parsed: { info: { tokenAmount: { amount: '1500000', decimals: 6 } } } } } }] } });
    if (method === 'getMultipleAccounts') return Response.json({ result: { value: [mintAcc('X', 'Y'), mintAcc(SGT_MINT_AUTHORITY, SGT_GROUP)] } });
    return new Response('no', { status: 500 });
  };
  const s = await seekerSignals('6cd32qbfkJJ8jWrt6XiGpnoLwh5HToxXhJ6Rz9Qs4zbN', { fetcher, rpcUrl: 'http://rpc.test' });
  assert.equal(s.genesisToken.held, true);
  assert.equal(s.genesisToken.mint, 'M2');
  assert.equal(s.skr.balance, '1.5');
});
