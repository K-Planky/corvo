// The HTTP upgrade is anonymous. The STOMP CONNECT frame carries the bearer token.

import { Client, type IMessage } from '@stomp/stompjs';
import { getToken } from './api';
import type { GameState } from './types';

export type GameEventType =
  | 'MOVE_MADE'
  | 'GAME_OVER'
  | 'YOUR_TURN'
  | 'MATCH_FOUND'
  | 'OPPONENT_DISCONNECTED'
  | 'OPPONENT_RECONNECTED';

export interface GameEvent {
  type: GameEventType;
  state: GameState;
}

/** Close the subscription on unmount to stop automatic reconnects. */
export interface GameSubscription {
  close(): void;
}

/**
 * Subscribe to the game topic and the player's personal queue. After a reconnect, `onReconnect`
 * lets the caller fetch moves missed while offline. The initial connection uses the snapshot
 * already loaded by the caller.
 */
export function subscribeToGame(
  gameId: string,
  onEvent: (event: GameEvent) => void,
  onReconnect?: () => void,
): GameSubscription {
  let connectedBefore = false;
  const client = new Client({
    brokerURL: socketUrl(),
    connectHeaders: { Authorization: `Bearer ${getToken() ?? ''}` },
    reconnectDelay: 2000,
    onConnect: () => {
      client.subscribe(`/topic/games/${gameId}`, (msg) => deliver(msg, onEvent));
      client.subscribe('/user/queue/notifications', (msg) => deliver(msg, onEvent));
      if (connectedBefore) onReconnect?.();
      connectedBefore = true;
    },
  });
  client.activate();
  return {
    close: () => {
      void client.deactivate();
    },
  };
}

/**
 * Subscribe before joining matchmaking so an immediate `MATCH_FOUND` has a listener. `onReady` runs
 * once because a disconnect leaves the player in the queue.
 *
 * Reconnecting restores the subscription, but the broker cannot replay a match announced while the
 * socket was down.
 */
export function subscribeToNotifications(
  onEvent: (event: GameEvent) => void,
  onReady?: () => void,
): GameSubscription {
  let readyFired = false;
  const client = new Client({
    brokerURL: socketUrl(),
    connectHeaders: { Authorization: `Bearer ${getToken() ?? ''}` },
    reconnectDelay: 2000,
    onConnect: () => {
      client.subscribe('/user/queue/notifications', (msg) => deliver(msg, onEvent));
      if (!readyFired) {
        readyFired = true;
        onReady?.();
      }
    },
  });
  client.activate();
  return {
    close: () => {
      void client.deactivate();
    },
  };
}

function deliver(message: IMessage, onEvent: (event: GameEvent) => void): void {
  onEvent(JSON.parse(message.body) as GameEvent);
}

/** Same-origin WebSocket URL (wss in prod behind the reverse proxy, ws in dev through the Vite proxy). */
function socketUrl(): string {
  const protocol = window.location.protocol === 'https:' ? 'wss' : 'ws';
  return `${protocol}://${window.location.host}/ws`;
}
