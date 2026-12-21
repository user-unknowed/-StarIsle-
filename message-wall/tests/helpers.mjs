// 测试辅助：构造 Pages Functions 的 context / Request，以及跨校验用的 token 伪造
import { createHmac } from 'node:crypto';

export function makeRequest(url, { method = 'GET', body, headers = {} } = {}) {
  const init = { method, headers: { ...headers } };
  if (body !== undefined) {
    init.body = typeof body === 'string' ? body : JSON.stringify(body);
    init.headers['Content-Type'] = 'application/json';
  }
  return new Request(url, init);
}

export function makeContext(request, { env = {}, params = {} } = {}) {
  return { request, env, params };
}

export async function readResponse(res) {
  const text = await res.text();
  let json = null;
  try { json = JSON.parse(text); } catch (e) { /* 非 JSON 响应 */ }
  return { status: res.status, json, text, headers: res.headers };
}

function b64url(buf) {
  return Buffer.from(buf).toString('base64').replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

// 按 common.js 的令牌格式独立实现签名，用于交叉校验格式与过期逻辑
export function forgeToken(secret, ts) {
  const tsPart = b64url(String(ts));
  const sig = createHmac('sha256', secret).update(String(ts)).digest();
  return `${tsPart}.${b64url(sig)}`;
}
