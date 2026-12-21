// functions/lib/common.js 单元测试：危机词、HMAC 令牌、限流、CORS/响应工具
import test from 'node:test';
import assert from 'node:assert/strict';

import {
  CRISIS_KEYWORDS,
  containsCrisisKeyword,
  issueToken,
  verifyToken,
  isRateLimited,
  corsHeaders,
  respond,
  readJson,
  clientIp,
  bearerToken,
} from '../functions/lib/common.js';
import { makeRequest, readResponse, forgeToken } from './helpers.mjs';

const SECRET = 'test-admin-password';
const TTL_MS = 24 * 60 * 60 * 1000;

test('containsCrisisKeyword 命中中文与英文关键词，且大小写不敏感', () => {
  assert.equal(containsCrisisKeyword('我最近总是想死'), true);
  assert.equal(containsCrisisKeyword('I want to KILL MYSELF'), true);
  assert.equal(containsCrisisKeyword('suicide'), true);
  assert.equal(containsCrisisKeyword('今天心情不错，想去看海'), false);
  assert.equal(containsCrisisKeyword(''), false);
  assert.equal(containsCrisisKeyword(null), false);
  assert.equal(containsCrisisKeyword(undefined), false);
});

test('CRISIS_KEYWORDS 均为非空字符串且无重复', () => {
  assert.ok(CRISIS_KEYWORDS.length > 0);
  for (const k of CRISIS_KEYWORDS) {
    assert.equal(typeof k, 'string');
    assert.ok(k.length > 0);
  }
  assert.equal(new Set(CRISIS_KEYWORDS).size, CRISIS_KEYWORDS.length);
});

test('issueToken 签发的令牌可通过 verifyToken 校验', async () => {
  const token = await issueToken(SECRET);
  assert.match(token, /^[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+$/);
  assert.equal(await verifyToken(token, SECRET), true);
});

test('verifyToken 拒绝错误密钥、篡改签名与格式异常', async () => {
  const token = await issueToken(SECRET);
  const [tsPart, sig] = token.split('.');

  assert.equal(await verifyToken(token, 'another-secret'), false);
  assert.equal(await verifyToken(`${tsPart}.${sig.slice(0, -2)}xx`, SECRET), false);
  assert.equal(await verifyToken('not-a-token', SECRET), false);
  assert.equal(await verifyToken('', SECRET), false);
  assert.equal(await verifyToken(null, SECRET), false);
  assert.equal(await verifyToken(token, ''), false);
});

test('verifyToken 接受未过期令牌，拒绝超过 24h 的令牌', async () => {
  const fresh = forgeToken(SECRET, Date.now());
  assert.equal(await verifyToken(fresh, SECRET), true);

  const expired = forgeToken(SECRET, Date.now() - TTL_MS - 1000);
  assert.equal(await verifyToken(expired, SECRET), false);

  // 边界：恰好未超时
  const almost = forgeToken(SECRET, Date.now() - TTL_MS + 5000);
  assert.equal(await verifyToken(almost, SECRET), true);
});

test('isRateLimited 在 60 秒窗口内阻断同一 IP，且不同 IP 互不影响', () => {
  assert.equal(isRateLimited('203.0.113.1'), false);
  assert.equal(isRateLimited('203.0.113.1'), true);
  assert.equal(isRateLimited('203.0.113.2'), false);
});

test('corsHeaders 覆盖 Toy/Pages 跨域所需的头', () => {
  const h = corsHeaders();
  assert.equal(h['Access-Control-Allow-Origin'], '*');
  assert.match(h['Access-Control-Allow-Methods'], /POST/);
  assert.match(h['Access-Control-Allow-Methods'], /DELETE/);
  assert.match(h['Access-Control-Allow-Headers'], /Authorization/);
});

test('respond 返回 JSON、CORS 头与指定状态码', async () => {
  const { status, json, headers } = await readResponse(respond(400, { error: 'x' }));
  assert.equal(status, 400);
  assert.deepEqual(json, { error: 'x' });
  assert.match(headers.get('content-type'), /application\/json/);
  assert.equal(headers.get('access-control-allow-origin'), '*');
});

test('readJson 解析合法 JSON，非法/空 body 退化为空对象', async () => {
  const ok = makeRequest('https://example.com/api/messages', { method: 'POST', body: { a: 1 } });
  assert.deepEqual(await readJson(ok), { a: 1 });

  const bad = new Request('https://example.com/api/messages', { method: 'POST', body: '{oops' });
  assert.deepEqual(await readJson(bad), {});

  const empty = new Request('https://example.com/api/messages', { method: 'POST' });
  assert.deepEqual(await readJson(empty), {});
});

test('clientIp 优先取 CF-Connecting-IP，缺省为 unknown', () => {
  const withIp = makeRequest('https://example.com', { headers: { 'CF-Connecting-IP': '198.51.100.7' } });
  assert.equal(clientIp(withIp), '198.51.100.7');

  const withoutIp = makeRequest('https://example.com');
  assert.equal(clientIp(withoutIp), 'unknown');
});

test('bearerToken 仅接受 Bearer 前缀', () => {
  const ok = makeRequest('https://example.com', { headers: { Authorization: 'Bearer abc123' } });
  assert.equal(bearerToken(ok), 'abc123');

  const basic = makeRequest('https://example.com', { headers: { Authorization: 'Basic abc123' } });
  assert.equal(bearerToken(basic), null);

  assert.equal(bearerToken(makeRequest('https://example.com')), null);
});
