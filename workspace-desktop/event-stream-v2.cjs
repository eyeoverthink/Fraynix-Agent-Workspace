'use strict';

/**
 * Lightweight loopback SSE client for /api/v2/events.
 * Streams live model tokens, compute updates, and model discovery events
 * from the Java control plane without polling.
 */
function createEventStreamV2({ getOrigin, getToken, getSessionId, onEvent, onError }) {
  let stopped = false;
  let controller = null;
  let reconnectTimer = null;

  function scheduleReconnect() {
    if (stopped || reconnectTimer) return;
    reconnectTimer = setTimeout(() => {
      reconnectTimer = null;
      connect();
    }, 1500);
  }

  async function connect() {
    if (stopped) return;
    const origin = getOrigin();
    const token = getToken();
    if (!origin || !token) {
      scheduleReconnect();
      return;
    }
    controller = new AbortController();
    try {
      const sessionId = getSessionId ? getSessionId() : '';
      const response = await fetch(`${origin}/api/v2/events`, {
        method: 'GET',
        headers: {
          Authorization: `Bearer ${token}`,
          Accept: 'text/event-stream',
          ...(sessionId ? { 'X-Fraynix-Interface': sessionId } : {}),
        },
        signal: controller.signal,
      });
      if (!response.ok || !response.body) {
        throw new Error(`SSE HTTP ${response.status}`);
      }
      const reader = response.body.getReader();
      const decoder = new TextDecoder('utf-8');
      let buffer = '';
      let eventType = 'message';
      let dataLines = [];

      const flush = () => {
        if (!dataLines.length) {
          eventType = 'message';
          return;
        }
        const raw = dataLines.join('\n');
        const type = eventType;
        eventType = 'message';
        dataLines = [];
        try {
          onEvent(type, JSON.parse(raw));
        } catch {
          onEvent(type, { raw });
        }
      };

      while (!stopped) {
        const { value, done } = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, { stream: true });
        let idx;
        while ((idx = buffer.indexOf('\n')) >= 0) {
          const line = buffer.slice(0, idx).replace(/\r$/, '');
          buffer = buffer.slice(idx + 1);
          if (line === '') {
            flush();
          } else if (line.startsWith(':')) {
            // heartbeat comment
          } else if (line.startsWith('event:')) {
            eventType = line.slice(6).trim() || 'message';
          } else if (line.startsWith('data:')) {
            dataLines.push(line.slice(5).trimStart());
          }
        }
      }
    } catch (error) {
      if (!stopped && error?.name !== 'AbortError' && onError) {
        onError(error);
      }
    } finally {
      controller = null;
      if (!stopped) scheduleReconnect();
    }
  }

  return {
    start() {
      stopped = false;
      connect();
    },
    stop() {
      stopped = true;
      if (reconnectTimer) {
        clearTimeout(reconnectTimer);
        reconnectTimer = null;
      }
      if (controller) {
        try { controller.abort(); } catch {}
        controller = null;
      }
    },
  };
}

module.exports = { createEventStreamV2 };
