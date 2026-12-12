// Vercel serverless adapter: routes every request into the existing node:http handler.
// The CoinGecko key stays server-side in Vercel env vars; nothing is listened on here.
import { makeServer } from '../backend/server.mjs';

const server = makeServer({ key: process.env.COINGECKO_API_KEY });

export default function handler(req, res) {
  server.emit('request', req, res);
}
