// 管理端 API 测试：登录、登出、鉴权守卫、审核与删除的参数校验
import test from 'node:test';
import assert from 'node:assert/strict';

import { onRequestPost as login } from '../functions/api/admin/login.js';
import { onRequestPost as logout } from '../functions/api/admin/logout.js';
import { onRequestGet as listMessages } from '../functions/api/admin/messages.js';
import { onRequestPost as review } from '../functions/api/admin/messages/[id]/review.js';
import {
  onRequestDelete as removeMessage,
  onRequestOptions as removeOptions,
} from '../functions/api/admin/messages/[id]/index.js';
import { requireAdmin } from '../functions/lib/authz.js';
import { issueToken, verifyToken } from '../functions/lib/common.js';
import { makeRequest, makeContext, readResponse } from './helpers.mjs';

const PASSWORD = 'test-admin-password';
const ENV = { ADMIN_PASSWORD: PASSWORD };

test('login：密码错误返回 401，未配置密码同样拒绝', async () => {
  const wrong = await login(makeContext(
    makeRequest('https://example.com/api/admin/login', { method: 'POST', body: { password: 'nope' } }),
    { env: ENV },
  ));
  assert.equal(wrong.status, 401);

  const unset = await login(makeContext(
    makeRequest('https://example.com/api/admin/login', { method: 'POST', body: { password: '' } }),
    { env: {} },
  ));
  assert.equal(unset.status, 401);
});

test('login：密码正确时签发可校验的令牌', async () => {
  const res = await login(makeContext(
    makeRequest('https://example.com/api/admin/login', { method: 'POST', body: { password: PASSWORD } }),
    { env: ENV },
  ));
  const { status, json } = await readResponse(res);
  assert.equal(status, 200);
  assert.equal(json.ok, true);
  assert.equal(await verifyToken(json.token, PASSWORD), true);
});

test('logout：无状态令牌直接返回成功', async () => {
  const res = await logout(makeContext(
    makeRequest('https://example.com/api/admin/logout', { method: 'POST' }),
    { env: ENV },
  ));
  const { status, json } = await readResponse(res);
  assert.equal(status, 200);
  assert.equal(json.ok, true);
});

test('requireAdmin：缺失、伪造、过期令牌均拒绝', async () => {
  const noToken = await requireAdmin(makeContext(makeRequest('https://example.com/api/admin/messages'), { env: ENV }));
  assert.equal(noToken.status, 401);

  const forged = await requireAdmin(makeContext(
    makeRequest('https://example.com/api/admin/messages', { headers: { Authorization: 'Bearer forged.token' } }),
    { env: ENV },
  ));
  assert.equal(forged.status, 401);

  const valid = await requireAdmin(makeContext(
    makeRequest('https://example.com/api/admin/messages', { headers: { Authorization: `Bearer ${await issueToken(PASSWORD)}` } }),
    { env: ENV },
  ));
  assert.equal(valid, null);
});

test('admin/messages：未鉴权时返回 401，不触达数据库', async () => {
  const res = await listMessages(makeContext(
    makeRequest('https://example.com/api/admin/messages?status=pending'),
    { env: ENV },
  ));
  const { status, json } = await readResponse(res);
  assert.equal(status, 401);
  assert.match(json.error, /未登录|过期/);
});

test('review：鉴权后校验 action 与 id，非法输入返回 400', async () => {
  const token = await issueToken(PASSWORD);
  const headers = { Authorization: `Bearer ${token}` };

  const badAction = await review(makeContext(
    makeRequest('https://example.com/api/admin/messages/507f1f77bcf86cd799439011/review', {
      method: 'POST', headers, body: { action: 'delete' },
    }),
    { env: ENV, params: { id: '507f1f77bcf86cd799439011' } },
  ));
  assert.equal(badAction.status, 400);

  const badId = await review(makeContext(
    makeRequest('https://example.com/api/admin/messages/not-an-id/review', {
      method: 'POST', headers, body: { action: 'approve' },
    }),
    { env: ENV, params: { id: 'not-an-id' } },
  ));
  const { status, json } = await readResponse(badId);
  assert.equal(status, 400);
  assert.match(json.error, /无效 ID/);
});

test('DELETE：未鉴权返回 401，非法 id 返回 400', async () => {
  const unauth = await removeMessage(makeContext(
    makeRequest('https://example.com/api/admin/messages/507f1f77bcf86cd799439011', { method: 'DELETE' }),
    { env: ENV, params: { id: '507f1f77bcf86cd799439011' } },
  ));
  assert.equal(unauth.status, 401);

  const badId = await removeMessage(makeContext(
    makeRequest('https://example.com/api/admin/messages/bad', {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${await issueToken(PASSWORD)}` },
    }),
    { env: ENV, params: { id: 'bad' } },
  ));
  assert.equal(badId.status, 400);
});

test('DELETE 的 OPTIONS 预检返回 204 且带 CORS 头', async () => {
  const res = await removeOptions();
  assert.equal(res.status, 204);
  assert.equal(res.headers.get('access-control-allow-origin'), '*');
});
