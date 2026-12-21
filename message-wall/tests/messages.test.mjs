// 公开留言 API 测试：入参校验、限流、错误兜底与预检
import test from 'node:test';
import assert from 'node:assert/strict';

import {
  onRequestGet as getMessages,
  onRequestPost as postMessage,
  onRequestOptions as messagesOptions,
} from '../functions/api/messages.js';
import { isRateLimited } from '../functions/lib/common.js';
import { makeRequest, makeContext, readResponse } from './helpers.mjs';

function post(body, headers = {}) {
  return postMessage(makeContext(
    makeRequest('https://example.com/api/messages', { method: 'POST', body, headers }),
    { env: {} },
  ));
}

test('POST：空内容与超长内容被拒绝', async () => {
  const empty = await post({ content: '' });
  assert.equal(empty.status, 400);
  assert.match((await readResponse(empty)).json.error, /不能为空/);

  const blank = await post({ content: '   ' });
  assert.equal(blank.status, 400);

  const tooLong = await post({ content: '字'.repeat(201) });
  const { status, json } = await readResponse(tooLong);
  assert.equal(status, 400);
  assert.match(json.error, /200/);
});

test('POST：缺失 body 时同样按空内容拒绝', async () => {
  const res = await postMessage(makeContext(
    new Request('https://example.com/api/messages', { method: 'POST' }),
    { env: {} },
  ));
  assert.equal(res.status, 400);
});

test('POST：同 IP 60 秒内重复提交返回 429', async () => {
  const ip = '198.51.100.42';
  // 预置限流窗口，避免测试依赖数据库写入
  assert.equal(isRateLimited(ip), false);

  const res = await post({ content: '这是一条测试留言' }, { 'CF-Connecting-IP': ip });
  const { status, json } = await readResponse(res);
  assert.equal(status, 429);
  assert.match(json.error, /频繁/);
});

test('POST：未配置 MONGODB_URI 时返回 500 而非抛出异常', async () => {
  const res = await post({ content: '正常长度的留言' }, { 'CF-Connecting-IP': '198.51.100.99' });
  const { status, json } = await readResponse(res);
  assert.equal(status, 500);
  assert.match(json.error, /稍后再试/);
});

test('GET：数据库不可用时返回 500 兜底', async () => {
  const res = await getMessages(makeContext(makeRequest('https://example.com/api/messages'), { env: {} }));
  const { status, json } = await readResponse(res);
  assert.equal(status, 500);
  assert.match(json.error, /加载失败/);
});

test('OPTIONS 预检返回 204 且允许跨域提交', async () => {
  const res = await messagesOptions();
  assert.equal(res.status, 204);
  assert.equal(res.headers.get('access-control-allow-origin'), '*');
  assert.match(res.headers.get('access-control-allow-methods'), /POST/);
});
