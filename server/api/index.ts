import { createStore } from '../src/db.js';
import { createHandler } from '../src/handler.js';

const url = process.env.DATABASE_URL;
const handler = createHandler(url ? createStore(url) : null);

export default handler;
