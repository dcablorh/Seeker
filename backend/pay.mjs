import {
  Connection,
  PublicKey,
  SystemProgram,
  Transaction,
  LAMPORTS_PER_SOL,
} from '@solana/web3.js';

const SYSTEM_PROGRAM = '11111111111111111111111111111111';
const DEFAULT_RPC = 'https://api.devnet.solana.com';
const DEFAULT_NETWORK = 'devnet';

const fail = (status, detail) => Object.assign(new Error(detail), { status });

function assertPubkey(value, label) {
  try {
    return new PublicKey(value);
  } catch {
    throw fail(400, `Invalid ${label}.`);
  }
}

/**
 * Build an unsigned native-SOL Solana Pay transfer for the configured network.
 * SPL / Jupiter settle is intentionally out of this first live path.
 */
export async function buildPaymentIntent(body, {
  rpcUrl = process.env.SOLANA_RPC_URL || DEFAULT_RPC,
  network = process.env.SOLANA_NETWORK || DEFAULT_NETWORK,
  connectionFactory = (url) => new Connection(url, 'confirmed'),
} = {}) {
  if (!body || typeof body !== 'object') throw fail(400, 'Expected a JSON payment body.');
  const { payer, recipient, amount, mint = null, label = null } = body;
  if (mint != null && mint !== '') {
    throw fail(501, 'Live SPL settle is not enabled yet. Use a native SOL Solana Pay request (no spl-token).');
  }
  if (typeof amount !== 'string' && typeof amount !== 'number') {
    throw fail(400, 'Expected a positive SOL amount.');
  }
  const amountText = String(amount);
  if (!/^\d+(\.\d{1,9})?$/.test(amountText)) throw fail(400, 'Invalid SOL amount.');
  const sol = Number(amountText);
  if (!(sol > 0) || !Number.isFinite(sol)) throw fail(400, 'Payment amount must be positive.');
  if (sol > 1) throw fail(400, 'Devnet demo payments are capped at 1 SOL.');

  const payerKey = assertPubkey(payer, 'payer');
  const recipientKey = assertPubkey(recipient, 'recipient');
  if (recipientKey.toBase58() === SYSTEM_PROGRAM) {
    throw fail(400, 'The offline demo recipient cannot receive live transfers. Use the live demo payment request.');
  }

  const lamports = Math.round(sol * LAMPORTS_PER_SOL);
  if (lamports < 1) throw fail(400, 'Amount is below one lamport.');

  const connection = connectionFactory(rpcUrl);
  let blockhash;
  let lastValidBlockHeight;
  try {
    ({ blockhash, lastValidBlockHeight } = await connection.getLatestBlockhash('confirmed'));
  } catch {
    throw fail(503, 'Solana RPC could not be reached for a recent blockhash.');
  }

  const tx = new Transaction({
    feePayer: payerKey,
    blockhash,
    lastValidBlockHeight,
  }).add(SystemProgram.transfer({
    fromPubkey: payerKey,
    toPubkey: recipientKey,
    lamports,
  }));

  const serialized = tx.serialize({
    requireAllSignatures: false,
    verifySignatures: false,
  });

  return {
    mode: 'live',
    network,
    rpcUrl,
    kind: 'sol-transfer',
    label: typeof label === 'string' ? label.slice(0, 80) : null,
    payer: payerKey.toBase58(),
    recipient: recipientKey.toBase58(),
    amountSol: amountText,
    lamports,
    recentBlockhash: blockhash,
    lastValidBlockHeight,
    transaction: Buffer.from(serialized).toString('base64'),
    disclaimer: 'Unsigned devnet transfer intent. Signing happens only in the wallet on device. No confirmation is claimed until the wallet returns a signature.',
  };
}
