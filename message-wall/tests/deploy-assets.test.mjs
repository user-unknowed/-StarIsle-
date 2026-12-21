// 发布产物完整性测试：发布目录配置、静态资源引用、Toy 包与 API 基址
import test from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync, existsSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import path from 'node:path';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..');
const deploy = (dir) => path.join(ROOT, 'deploy', dir);

const wrangler = JSON.parse(readFileSync(path.join(ROOT, 'wrangler.jsonc'), 'utf8'));

const PAGE_ASSETS = [
  'index.html',
  'admin.html',
  'css/style.css',
  'js/app.js',
  'js/admin.js',
  'js/config.js',
  'js/safe-area.js',
];

test('wrangler 配置指向存在的 Pages 发布目录', () => {
  assert.equal(wrangler.name, 'little-trees-whiss');
  assert.ok(wrangler.pages_build_output_dir, '缺少 pages_build_output_dir');
  const publishDir = path.join(ROOT, wrangler.pages_build_output_dir);
  assert.ok(existsSync(publishDir), `发布目录不存在: ${wrangler.pages_build_output_dir}`);
});

test('Cloudflare 发布目录包含全部页面资源', () => {
  for (const asset of PAGE_ASSETS) {
    assert.ok(existsSync(path.join(ROOT, wrangler.pages_build_output_dir, asset)), `缺少 ${asset}`);
  }
});

test('Toy 发布包包含页面资源与封面图', () => {
  for (const asset of PAGE_ASSETS) {
    assert.ok(existsSync(path.join(deploy('toy'), asset)), `Toy 包缺少 ${asset}`);
  }
  assert.ok(existsSync(path.join(ROOT, 'deploy', 'toy-cover.jpg')), '缺少 Toy 封面图 toy-cover.jpg');
});

test('引用了 safe-area.js 的页面必须存在该文件（防止发布包缺文件）', () => {
  for (const dir of ['cf', 'toy', 'gh-pages']) {
    for (const page of ['index.html', 'admin.html']) {
      const file = path.join(deploy(dir), page);
      if (!existsSync(file)) continue;
      if (!readFileSync(file, 'utf8').includes('js/safe-area.js')) continue;
      assert.ok(
        existsSync(path.join(deploy(dir), 'js', 'safe-area.js')),
        `${dir}/${page} 引用了 js/safe-area.js 但文件缺失`,
      );
    }
  }
});

test('cf 构建使用同源 API，Toy 与 gh-pages 使用 Cloudflare 绝对地址', () => {
  const readConfig = (dir) => readFileSync(path.join(deploy(dir), 'js', 'config.js'), 'utf8');

  assert.match(readConfig('cf'), /API_BASE:\s*""/, 'cf 应与 Pages Functions 同源');
  assert.match(readConfig('toy'), /API_BASE:\s*"https:\/\/[^"]+"/, 'Toy 跨域访问需绝对 API 地址');
  assert.match(readConfig('gh-pages'), /API_BASE:\s*"https:\/\/[^"]+"/, 'gh-pages 跨域访问需绝对 API 地址');
});

test('页面标题保持 little-trees-whiss 品牌标识', () => {
  for (const dir of ['cf', 'toy']) {
    const html = readFileSync(path.join(deploy(dir), 'index.html'), 'utf8');
    assert.match(html, /<title>[^<]*little-trees-whiss/, `${dir}/index.html 缺少品牌标题`);
  }
});
