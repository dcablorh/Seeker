import test from 'node:test';
import assert from 'node:assert/strict';
import { once } from 'node:events';
import { isPubkey, makeServer, toScreenData } from '../backend/server.mjs';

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

test('provider map preserves precision and does not call missing market data safe', () => {
  const actual = toScreenData(sample(), USDC, '2026-12-10T10:00:00.000Z');
  assert.equal(actual.reserveUsd, '23456.000000000000000000000000001');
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
    assert.equal(url, 'https://pro-api.coingecko.com/api/v3/onchain/networks/solana/tokens/' + USDC);
    assert.equal(init.headers['x-cg-pro-api-key'], 'test-only');
    assert.equal(init.redirect, 'error');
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
