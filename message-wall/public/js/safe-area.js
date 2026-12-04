/**
 * Toy 安全区适配（按官方 Toy JS SDK 容器状态能力实现）
 *
 * SDK 契约（提取自官方 toy-host.js）：
 *   toy.getContainerState() -> Promise<{
 *     deviceType: 'phone'|'tablet'|'desktop'|'unknown',
 *     viewport: { width, height },
 *     orientation: 'portrait'|'landscape',
 *     immersive: boolean,
 *     safeArea: { top, right, bottom, left },   // 安全区边距（px，含状态栏/胶囊）
 *     changedFields: string[]
 *   }>
 *   toy.onContainerChange(cb)                   // 容器状态变化时回调
 *
 * 逻辑：读到 safeArea.top 后写入 CSS 变量 --toy-safe-top，
 *       .container 顶部 padding 自动加上该值，保证标题区不被遮挡。
 * 非 Toy 环境（Cloudflare 站点 / 普通浏览器）自动降级为 no-op，
 * 由 CSS 的 env(safe-area-inset-top) 兜底。
 */
(function () {
  'use strict';

  function resolveSdk() {
    if (typeof window === 'undefined') return null;
    // 官方容器注入的 SDK 全局（兼容多种命名）
    var sdk = window.toy || window.biliToy || null;
    if (!sdk && window.toyHost && typeof window.toyHost.getContainerState === 'function') {
      sdk = window.toyHost;
    }
    return sdk;
  }

  function applySafeTop(inset) {
    var px = Math.max(0, Number(inset) || 0);
    if (document.documentElement) {
      document.documentElement.style.setProperty('--toy-safe-top', px + 'px');
    }
  }

  function readContainerState(sdk) {
    if (!sdk || typeof sdk.getContainerState !== 'function') return;
    try {
      var result = sdk.getContainerState();
      if (result && typeof result.then === 'function') {
        result.then(function (state) {
          if (state && state.safeArea) applySafeTop(state.safeArea.top);
        }).catch(function () { /* 忽略：环境不支持 */ });
      } else if (result && result.safeArea) {
        applySafeTop(result.safeArea.top);
      }
    } catch (e) { /* 忽略 */ }
  }

  function subscribeContainerChange(sdk) {
    if (!sdk || typeof sdk.onContainerChange !== 'function') return;
    try {
      sdk.onContainerChange(function (state) {
        if (state && state.safeArea) applySafeTop(state.safeArea.top);
      });
    } catch (e) { /* 忽略 */ }
  }

  var sdk = resolveSdk();
  if (sdk) {
    readContainerState(sdk);
    subscribeContainerChange(sdk);
  }

  // 暴露给测试/调试
  window.__toySafeArea = { apply: applySafeTop, sdkDetected: !!sdk };
})();
