import test from 'node:test';
import assert from 'node:assert/strict';
import { createCloudNestServer } from '../src/server.mjs';

async function withApi(run) {
  const server = createCloudNestServer();
  await new Promise(resolve => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address();
  try { await run(`http://127.0.0.1:${port}`); }
  finally { await new Promise((resolve, reject) => server.close(error => error ? reject(error) : resolve())); }
}

async function register(base, email) {
  const response = await fetch(`${base}/v1/auth/register`, {
    method: 'POST', headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ email, password: 'correct-horse-battery' })
  });
  assert.equal(response.status, 201);
  return (await response.json()).accessToken;
}

test('requires authentication and isolates user files', async () => withApi(async base => {
  assert.equal((await fetch(`${base}/v1/files`)).status, 401);
  const tokenA = await register(base, 'a@example.test');
  const tokenB = await register(base, 'b@example.test');
  const upload = await fetch(`${base}/v1/files`, {
    method: 'POST', headers: { authorization: `Bearer ${tokenA}`, 'content-type': 'application/json' },
    body: JSON.stringify({ name: 'note.txt', mimeType: 'text/plain', contentBase64: Buffer.from('hello').toString('base64') })
  });
  assert.equal(upload.status, 201);
  const file = await upload.json();
  const foreignDownload = await fetch(`${base}/v1/files/${file.id}/content`, { headers: { authorization: `Bearer ${tokenB}` } });
  assert.equal(foreignDownload.status, 404);
  const ownDownload = await fetch(`${base}/v1/files/${file.id}/content`, { headers: { authorization: `Bearer ${tokenA}` } });
  assert.equal(await ownDownload.text(), 'hello');
}));

test('supports folder-scoped files, Photos listing, trash and restore', async () => withApi(async base => {
  const token = await register(base, 'photos@example.test');
  const headers = { authorization: `Bearer ${token}`, 'content-type': 'application/json' };
  const folderResponse = await fetch(`${base}/v1/folders`, { method: 'POST', headers, body: JSON.stringify({ name: 'Camera' }) });
  assert.equal(folderResponse.status, 201);
  const folder = await folderResponse.json();
  const upload = await fetch(`${base}/v1/files`, {
    method: 'POST', headers,
    body: JSON.stringify({ name: 'photo.jpg', mimeType: 'image/jpeg', folderId: folder.id, contentBase64: Buffer.from('image-bytes').toString('base64') })
  });
  const file = await upload.json();
  assert.equal((await (await fetch(`${base}/v1/photos`, { headers })).json()).items.length, 1);
  assert.equal((await (await fetch(`${base}/v1/files?parentId=${folder.id}`, { headers })).json()).items[0].id, file.id);
  assert.equal((await fetch(`${base}/v1/files/${file.id}`, { method: 'DELETE', headers })).status, 200);
  assert.equal((await (await fetch(`${base}/v1/photos`, { headers })).json()).items.length, 0);
  assert.equal((await fetch(`${base}/v1/files/${file.id}/restore`, { method: 'POST', headers })).status, 200);
  assert.equal((await (await fetch(`${base}/v1/photos`, { headers })).json()).items.length, 1);
}));

test('rejects weak passwords and duplicate accounts', async () => withApi(async base => {
  const weak = await fetch(`${base}/v1/auth/register`, {
    method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ email: 'weak@example.test', password: 'short' })
  });
  assert.equal(weak.status, 400);
  await register(base, 'same@example.test');
  const duplicate = await fetch(`${base}/v1/auth/register`, {
    method: 'POST', headers: { 'content-type': 'application/json' }, body: JSON.stringify({ email: 'same@example.test', password: 'correct-horse-battery' })
  });
  assert.equal(duplicate.status, 409);
}));

test('does not claim to process Storage Saver uploads', async () => withApi(async base => {
  const token = await register(base, 'quality@example.test');
  const response = await fetch(`${base}/v1/files`, {
    method: 'POST',
    headers: { authorization: `Bearer ${token}`, 'content-type': 'application/json' },
    body: JSON.stringify({ name: 'photo.jpg', mimeType: 'image/jpeg', qualityMode: 'storage-saver', contentBase64: Buffer.from('unchanged').toString('base64') })
  });
  assert.equal(response.status, 501);
}));
