import { createServer as createHttpServer } from 'node:http';
import { randomBytes, scrypt as scryptCallback, timingSafeEqual, createHash } from 'node:crypto';
import { promisify } from 'node:util';
import { pathToFileURL } from 'node:url';

const scrypt = promisify(scryptCallback);
const MAX_BODY_BYTES = 3 * 1024 * 1024;
const MAX_FILE_BYTES = 2 * 1024 * 1024;
const JSON_HEADERS = { 'content-type': 'application/json; charset=utf-8', 'cache-control': 'no-store' };

function json(res, status, value) {
  res.writeHead(status, JSON_HEADERS);
  res.end(JSON.stringify(value));
}

function readJson(req) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on('data', chunk => {
      size += chunk.length;
      if (size > MAX_BODY_BYTES) {
        reject(Object.assign(new Error('Request body is too large.'), { status: 413 }));
        req.destroy();
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      try { resolve(JSON.parse(Buffer.concat(chunks).toString('utf8') || '{}')); }
      catch { reject(Object.assign(new Error('Request body must be valid JSON.'), { status: 400 })); }
    });
    req.on('error', reject);
  });
}

const opaqueId = () => randomBytes(16).toString('hex');
const digest = value => createHash('sha256').update(value).digest('hex');

export function createCloudNestServer() {
  // Development-only repositories. Process restart clears all users, tokens and fake files.
  const users = new Map();
  const sessions = new Map();
  const folders = new Map();
  const files = new Map();

  async function passwordHash(password, salt = randomBytes(16).toString('hex')) {
    const derived = await scrypt(password, salt, 64);
    return `${salt}:${derived.toString('hex')}`;
  }

  async function passwordMatches(password, stored) {
    const [salt, expectedHex] = stored.split(':');
    const actual = await scrypt(password, salt, 64);
    const expected = Buffer.from(expectedHex, 'hex');
    return expected.length === actual.length && timingSafeEqual(expected, actual);
  }

  function authenticatedUser(req) {
    const match = /^Bearer ([A-Za-z0-9_-]+)$/.exec(req.headers.authorization ?? '');
    if (!match) return null;
    const userId = sessions.get(digest(match[1]));
    return userId ? users.get(userId) ?? null : null;
  }

  const server = createHttpServer(async (req, res) => {
    try {
      const url = new URL(req.url ?? '/', 'http://localhost');
      if (req.method === 'GET' && url.pathname === '/health') {
        return json(res, 200, { status: 'ok', mode: 'development-fake-storage' });
      }

      if (req.method === 'POST' && ['/v1/auth/register', '/v1/auth/login'].includes(url.pathname)) {
        const body = await readJson(req);
        const email = typeof body.email === 'string' ? body.email.trim().toLowerCase() : '';
        const password = typeof body.password === 'string' ? body.password : '';
        if (!/^\S+@\S+\.\S+$/.test(email) || password.length < 10 || password.length > 256) {
          return json(res, 400, { error: 'Use a valid email and a password of 10–256 characters.' });
        }

        let user = [...users.values()].find(item => item.email === email);
        if (url.pathname.endsWith('/register')) {
          if (user) return json(res, 409, { error: 'An account with that email already exists.' });
          user = { id: opaqueId(), email, passwordHash: await passwordHash(password), createdAt: new Date().toISOString() };
          users.set(user.id, user);
        } else if (!user || !(await passwordMatches(password, user.passwordHash))) {
          return json(res, 401, { error: 'Email or password is incorrect.' });
        }

        const token = randomBytes(32).toString('base64url');
        sessions.set(digest(token), user.id);
        return json(res, url.pathname.endsWith('/register') ? 201 : 200, {
          accessToken: token,
          user: { id: user.id, email: user.email }
        });
      }

      const user = authenticatedUser(req);
      if (!user) return json(res, 401, { error: 'Sign in to continue.' });
      if (req.method === 'GET' && url.pathname === '/v1/me') {
        return json(res, 200, { id: user.id, email: user.email });
      }

      if (req.method === 'POST' && url.pathname === '/v1/folders') {
        const body = await readJson(req);
        const name = typeof body.name === 'string' ? body.name.trim() : '';
        if (!name || name.length > 160) return json(res, 400, { error: 'Folder name must be 1–160 characters.' });
        const parentId = body.parentId ?? null;
        if (parentId && folders.get(parentId)?.userId !== user.id) return json(res, 404, { error: 'Parent folder not found.' });
        const folder = { id: opaqueId(), userId: user.id, parentId, name, createdAt: new Date().toISOString(), trashedAt: null };
        folders.set(folder.id, folder);
        return json(res, 201, { id: folder.id, parentId, name: folder.name, createdAt: folder.createdAt });
      }

      if (req.method === 'GET' && url.pathname === '/v1/files') {
        const parentId = url.searchParams.get('parentId');
        const folderId = parentId === 'root' || !parentId ? null : parentId;
        if (folderId && folders.get(folderId)?.userId !== user.id) return json(res, 404, { error: 'Folder not found.' });
        const result = [...files.values()]
          .filter(file => file.userId === user.id && file.folderId === folderId && !file.trashedAt)
          .map(({ content, userId, ...metadata }) => metadata);
        return json(res, 200, { items: result });
      }

      if (req.method === 'GET' && url.pathname === '/v1/photos') {
        const items = [...files.values()]
          .filter(file => file.userId === user.id && !file.trashedAt && ['image', 'video'].includes(file.mediaType))
          .map(({ content, userId, ...metadata }) => metadata)
          .sort((a, b) => b.createdAt.localeCompare(a.createdAt));
        return json(res, 200, { items });
      }

      if (req.method === 'POST' && url.pathname === '/v1/files') {
        const body = await readJson(req);
        const name = typeof body.name === 'string' ? body.name.trim() : '';
        if (!name || name.length > 255 || typeof body.contentBase64 !== 'string') {
          return json(res, 400, { error: 'A file name and base64 content are required.' });
        }
        if (body.qualityMode === 'storage-saver') {
          return json(res, 501, { error: 'Storage Saver processing is not implemented yet; upload as Original Quality.' });
        }
        const content = Buffer.from(body.contentBase64, 'base64');
        if (!content.length || content.length > MAX_FILE_BYTES || content.toString('base64') !== body.contentBase64) {
          return json(res, 400, { error: 'File content must be valid base64 and between 1 byte and 2 MiB.' });
        }
        const folderId = body.folderId ?? null;
        if (folderId && folders.get(folderId)?.userId !== user.id) return json(res, 404, { error: 'Folder not found.' });
        const mimeType = typeof body.mimeType === 'string' && body.mimeType.length <= 120 ? body.mimeType : 'application/octet-stream';
        const file = {
          id: opaqueId(), userId: user.id, folderId, name, mimeType, size: content.length,
          mediaType: mimeType.startsWith('image/') ? 'image' : mimeType.startsWith('video/') ? 'video' : 'file',
          qualityMode: 'original',
          provider: 'fake', createdAt: new Date().toISOString(), trashedAt: null, content
        };
        files.set(file.id, file);
        const { content: _content, userId: _userId, ...metadata } = file;
        return json(res, 201, metadata);
      }

      const fileRoute = /^\/v1\/files\/([a-f0-9]{32})(?:\/(content|restore))?$/.exec(url.pathname);
      if (fileRoute) {
        const [, id, action] = fileRoute;
        const file = files.get(id);
        if (!file || file.userId !== user.id) return json(res, 404, { error: 'File not found.' });
        if (req.method === 'GET' && action === 'content' && !file.trashedAt) {
          res.writeHead(200, { 'content-type': file.mimeType, 'content-length': file.size, 'content-disposition': `attachment; filename="${encodeURIComponent(file.name)}"`, 'cache-control': 'no-store', 'x-content-type-options': 'nosniff' });
          return res.end(file.content);
        }
        if (req.method === 'DELETE' && !action) {
          file.trashedAt = new Date().toISOString();
          return json(res, 200, { id: file.id, trashedAt: file.trashedAt });
        }
        if (req.method === 'POST' && action === 'restore') {
          file.trashedAt = null;
          return json(res, 200, { id: file.id, restored: true });
        }
      }

      return json(res, 404, { error: 'Route not found.' });
    } catch (error) {
      if (res.headersSent || res.destroyed) return;
      return json(res, error.status ?? 500, { error: error.status ? error.message : 'Unexpected server error.' });
    }
  });
  return server;
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  const port = Number(process.env.PORT ?? 8080);
  createCloudNestServer().listen(port, '127.0.0.1', () => {
    console.log(`CloudNest fake API listening on http://127.0.0.1:${port}`);
    console.log('Development only: all data is in memory and is cleared when the server stops.');
  });
}
