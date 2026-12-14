// Seeker-native signals for a connected wallet, read from Solana mainnet (read-only, no keys).
// Seeker Genesis Token (SGT) check follows Solana Mobile's published verification rules:
// a Token-2022 mint whose mint authority is the SGT mint authority and whose token-group-member
// extension points at the SGT group, held with amount 1 by the owner.
export const SGT_MINT_AUTHORITY = 'GT2zuHVaZQYZSyQMgJPLzvkmyztfyXg2NJunqFp4p3A4';
export const SGT_GROUP = 'GT22s89nU4iWFkNXj1Bw6uYhJJWDRPpShHt4Bk8f99Te';
export const SKR_MINT = 'SKRbvo6Gf7GondiT3BbTfuRDPqLWei4j2Qy2NPGZhW3';
export const TOKEN_2022 = 'TokenzQdBNbLqP5VEhdkAS6EPFLC1PHnBqCXEpPxuEb';
const DEFAULT_MAINNET_RPC = 'https://api.mainnet-beta.solana.com';

const fail = (status, detail) => Object.assign(new Error(detail), { status });

async function rpc(fetcher, url, method, params) {
  let res;
  try {
    res = await fetcher(url, {
      method: 'POST', headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ jsonrpc: '2.0', id: 1, method, params }),
      redirect: 'error', signal: AbortSignal.timeout(8_000),
    });
  } catch { throw fail(503, 'Solana mainnet RPC could not be reached.'); }
  if (res.status === 429) throw fail(429, 'Solana mainnet RPC is busy. Try again shortly.');
  if (!res.ok) throw fail(502, 'Solana mainnet RPC returned an error.');
  const body = await res.json().catch(() => null);
  if (!body || body.error || !('result' in body)) throw fail(502, 'Solana mainnet RPC returned an unexpected response.');
  return body.result;
}

const ext = (info, name) => (info?.extensions || []).find(e => e?.extension === name)?.state ?? null;

export function isGenesisMint(mintAccount) {
  const data = mintAccount?.data?.parsed;
  if (mintAccount?.owner !== TOKEN_2022 || data?.type !== 'mint') return false;
  const info = data.info;
  return info?.mintAuthority === SGT_MINT_AUTHORITY && ext(info, 'tokenGroupMember')?.group === SGT_GROUP;
}

export async function seekerSignals(owner, { fetcher = fetch, rpcUrl = process.env.MAINNET_RPC_URL || DEFAULT_MAINNET_RPC, now = () => new Date().toISOString() } = {}) {
  const [t22, skr] = await Promise.all([
    rpc(fetcher, rpcUrl, 'getTokenAccountsByOwner', [owner, { programId: TOKEN_2022 }, { encoding: 'jsonParsed', commitment: 'confirmed' }]),
    rpc(fetcher, rpcUrl, 'getTokenAccountsByOwner', [owner, { mint: SKR_MINT }, { encoding: 'jsonParsed', commitment: 'confirmed' }]),
  ]);
  const nftMints = (t22?.value || []).map(a => a?.account?.data?.parsed?.info)
    .filter(i => i?.tokenAmount?.amount === '1' && i?.tokenAmount?.decimals === 0).map(i => i.mint).slice(0, 100);
  let genesisMint = null;
  if (nftMints.length > 0) {
    const mints = await rpc(fetcher, rpcUrl, 'getMultipleAccounts', [nftMints, { encoding: 'jsonParsed', commitment: 'confirmed' }]);
    const i = (mints?.value || []).findIndex(isGenesisMint);
    genesisMint = i >= 0 ? nftMints[i] : null;
  }
  let skrRaw = 0n; let skrDecimals = null;
  for (const a of skr?.value || []) {
    const amt = a?.account?.data?.parsed?.info?.tokenAmount;
    if (amt && /^\d+$/.test(amt.amount)) { skrRaw += BigInt(amt.amount); skrDecimals = amt.decimals; }
  }
  const skrUi = skrDecimals === null ? '0' : (() => {
    const s = skrRaw.toString().padStart(skrDecimals + 1, '0');
    const i = s.slice(0, s.length - skrDecimals); const f = s.slice(s.length - skrDecimals).replace(/0+$/, '');
    return f ? i + '.' + f : i;
  })();
  return {
    owner, network: 'mainnet-beta', checkedAt: now(),
    genesisToken: { held: genesisMint !== null, mint: genesisMint, group: SGT_GROUP, mintAuthority: SGT_MINT_AUTHORITY },
    skr: { mint: SKR_MINT, balance: skrUi },
    note: 'Read-only mainnet lookup of the same address. Payments in this app stay on Devnet.',
  };
}
