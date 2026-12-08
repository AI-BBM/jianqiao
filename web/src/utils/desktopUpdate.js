export function getDesktopVersionLabel(
  desktopBridge = typeof window !== 'undefined' ? window.jianqiaoDesktop : null
) {
  if (!desktopBridge) return 'Web 端';
  const ver =
    typeof desktopBridge.getVersion === 'function' ? String(desktopBridge.getVersion() || '').trim() : '';
  return ver ? `桌面版 v${ver}` : '桌面版';
}

export function formatUpdateCheckFeedback(state) {
  if (!state || typeof state !== 'object') {
    return '正在检查桌面端新版本…';
  }
  const status = String(state.status || '');
  const ver = String(state.version || '').trim();
  const cur = String(state.currentVersion || '').trim();
  if (status === 'checking') {
    return '正在检查桌面端新版本…';
  }
  if (status === 'downloading') {
    const pct = Math.max(0, Math.min(100, Math.round(Number(state.percent || 0))));
    return ver ? `正在后台下载新版本 v${ver}（${pct}%）…` : `正在后台下载新版本（${pct}%）…`;
  }
  if (status === 'downloaded') {
    return ver ? `新版本 v${ver} 已下载就绪，可立即重启更新` : '新版本已下载就绪，可立即重启更新';
  }
  if (status === 'up-to-date') {
    return cur ? `当前已是最新版本 (v${cur})` : '当前已是最新版本';
  }
  if (status === 'error') {
    return `检查更新失败：${String(state.error || '').trim() || '请稍后重试'}`;
  }
  return '正在检查桌面端新版本…';
}

export function shouldShowUpdateBanner(state, dismissedVersion = '') {
  if (!state || typeof state !== 'object') return false;
  if (state.status === 'downloading') {
    return true;
  }
  if (state.status === 'downloaded') {
    const ver = String(state.version || '').trim();
    return Boolean(ver) && dismissedVersion !== ver;
  }
  if (state.status === 'error' && state.manual) {
    return true;
  }
  return false;
}
