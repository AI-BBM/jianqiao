import { appendClientTypeQuery, detectClientType } from '../utils/members.js';

/**
 * Reconnecting SSE client supporting global (`/api/admin/events`, `/api/users/events`)
 * and single-room (`/api/rooms/{token}/events`) streams.
 */
export function createSseManager({
  onMessage,
  onMessageDeleted,
  onRead,
  onReadReceipt,
  onPresence,
  onStatusChange
}) {
  let es = null;
  let currentUrl = '';
  let reconnectTimer = null;
  let stopped = true;
  let retryDelayMs = 1500;

  function clearReconnect() {
    if (reconnectTimer) {
      clearTimeout(reconnectTimer);
      reconnectTimer = null;
    }
  }

  function closeCurrent() {
    if (es) {
      try {
        es.close();
      } catch {}
      es = null;
    }
  }

  function scheduleReconnect() {
    if (stopped || !currentUrl) return;
    clearReconnect();
    const wait = retryDelayMs;
    retryDelayMs = Math.min(15000, Math.round(retryDelayMs * 1.6));
    reconnectTimer = setTimeout(() => {
      if (!stopped && currentUrl) {
        openStream(currentUrl);
      }
    }, wait);
  }

  function openStream(url) {
    closeCurrent();
    if (typeof EventSource === 'undefined') return;
    try {
      es = new EventSource(url, { withCredentials: true });
    } catch {
      scheduleReconnect();
      return;
    }

    es.onopen = () => {
      retryDelayMs = 1500;
      onStatusChange?.('connected');
    };

    const handleMessageEvent = (ev) => {
      try {
        const parsed = JSON.parse(ev.data);
        onMessage?.(parsed);
      } catch {}
    };

    const handleReadEvent = (ev) => {
      try {
        const parsed = JSON.parse(ev.data);
        onRead?.(parsed);
      } catch {}
    };

    const handleReadReceiptEvent = (ev) => {
      try {
        const parsed = JSON.parse(ev.data);
        onReadReceipt?.(parsed);
      } catch {}
    };

    const handlePresenceEvent = (ev) => {
      try {
        const parsed = JSON.parse(ev.data);
        onPresence?.(parsed);
      } catch {}
    };

    const handleMessageDeletedEvent = (ev) => {
      try {
        const parsed = JSON.parse(ev.data);
        onMessageDeleted?.(parsed);
      } catch {}
    };

    es.addEventListener('message', handleMessageEvent);
    es.addEventListener('message_deleted', handleMessageDeletedEvent);
    es.addEventListener('read', handleReadEvent);
    es.addEventListener('read_receipt', handleReadReceiptEvent);
    es.addEventListener('presence', handlePresenceEvent);

    es.onerror = () => {
      onStatusChange?.('reconnecting');
      closeCurrent();
      scheduleReconnect();
    };
  }

  return {
    startGlobal(isAdmin) {
      const baseUrl = isAdmin ? '/api/admin/events' : '/api/users/events';
      const nextUrl = appendClientTypeQuery(baseUrl, detectClientType());
      stopped = false;
      currentUrl = nextUrl;
      retryDelayMs = 1500;
      clearReconnect();
      openStream(nextUrl);
    },
    startRoomFallback(roomToken, afterId = 0) {
      if (!roomToken) return;
      const suffix = afterId > 0 ? `?after_id=${encodeURIComponent(String(afterId))}` : '';
      const baseUrl = `/api/rooms/${encodeURIComponent(roomToken)}/events${suffix}`;
      const nextUrl = appendClientTypeQuery(baseUrl, detectClientType());
      stopped = false;
      currentUrl = nextUrl;
      retryDelayMs = 1500;
      clearReconnect();
      openStream(nextUrl);
    },
    stop() {
      stopped = true;
      currentUrl = '';
      clearReconnect();
      closeCurrent();
      onStatusChange?.('disconnected');
    }
  };
}
