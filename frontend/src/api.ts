// Attach the stored JWT to authenticated API requests.

import type {
  AuthResponse,
  Difficulty,
  GameState,
  BotSide,
  MatchmakingStatus,
  PvpMode,
  User,
  UserStats,
} from './types';

const TOKEN_KEY = 'othello.token';

let token: string | null = localStorage.getItem(TOKEN_KEY);

export function getToken(): string | null {
  return token;
}

function setToken(value: string | null): void {
  token = value;
  if (value) {
    localStorage.setItem(TOKEN_KEY, value);
  } else {
    localStorage.removeItem(TOKEN_KEY);
  }
}

export function logout(): void {
  setToken(null);
}

/** An API error carrying the HTTP status so callers can react to 401/403/409/422 distinctly. */
export class ApiError extends Error {
  constructor(
    readonly status: number,
    message: string,
  ) {
    super(message);
    this.name = 'ApiError';
  }
}

async function request<T>(
  path: string,
  options: { method?: string; body?: unknown; auth?: boolean } = {},
): Promise<T> {
  const { method = 'GET', body, auth = true } = options;
  const headers: Record<string, string> = {};
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
  }
  if (auth && token) {
    headers['Authorization'] = `Bearer ${token}`;
  }

  const res = await fetch(`/api${path}`, {
    method,
    headers,
    body: body === undefined ? undefined : JSON.stringify(body),
  });

  if (!res.ok) {
    throw new ApiError(res.status, await errorMessage(res));
  }
  // Successful DELETE responses can have an empty body.
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

async function errorMessage(res: Response): Promise<string> {
  try {
    const body = await res.json();
    if (body && typeof body.message === 'string') {
      return body.message;
    }
  } catch {
    // fall through to a status-based default
  }
  switch (res.status) {
    case 401:
      return 'Your session has expired, please sign in again.';
    case 403:
      return "You're not a participant in this game.";
    case 409:
      return "That move is no longer valid, it's not your turn.";
    case 422:
      return 'That move is illegal.';
    default:
      return `Request failed (HTTP ${res.status}).`;
  }
}

async function startSession(
  action: 'guest' | 'register' | 'login',
  credentials?: { username: string; password: string },
): Promise<AuthResponse> {
  const auth = await request<AuthResponse>(`/auth/${action}`, {
    method: 'POST',
    body: credentials,
    auth: false,
  });
  setToken(auth.token);
  return auth;
}

/** Create an identity only when a visitor starts playing. */
export function startGuestSession(): Promise<AuthResponse> {
  return startSession('guest');
}

export function register(username: string, password: string): Promise<AuthResponse> {
  return startSession('register', { username, password });
}

export function login(username: string, password: string): Promise<AuthResponse> {
  return startSession('login', { username, password });
}

/** Restore a guest or account after a reload or refresh a rating after a game. */
export function me(): Promise<User> {
  return request<User>('/auth/me');
}

export function createGame(
  difficulty: Difficulty,
  botSide: BotSide,
): Promise<GameState> {
  return request<GameState>('/games', {
    method: 'POST',
    body: { difficulty, botSide },
  });
}

export function getGame(id: string): Promise<GameState> {
  return request<GameState>(`/games/${id}`);
}

export function listGames(status?: string): Promise<GameState[]> {
  const query = status ? `?status=${status}` : '';
  return request<GameState[]>(`/games${query}`);
}

/** Only a participant can delete an unfinished single-player game. */
export function deleteGame(id: string): Promise<void> {
  return request<void>(`/games/${id}`, { method: 'DELETE' });
}

/** Fetch a public profile, including the username shown during a PvP match. */
export function getUserStats(id: string): Promise<UserStats> {
  return request<UserStats>(`/users/${id}/stats`);
}

/** An immediate match returns a game ID. Both players also receive `MATCH_FOUND`. */
export function joinQueue(mode: PvpMode): Promise<MatchmakingStatus> {
  return request<MatchmakingStatus>(`/matchmaking/queue?mode=${mode}`, { method: 'POST' });
}

/** Leaving the queue is idempotent. */
export function leaveQueue(): Promise<void> {
  return request<void>('/matchmaking/queue', { method: 'DELETE' });
}

/** Submit a placement or pass. The opponent's reply arrives separately over WebSocket. */
export function submitMove(
  id: string,
  move: { position: number } | { pass: true },
): Promise<GameState> {
  return request<GameState>(`/games/${id}/moves`, {
    method: 'POST',
    body: move,
  });
}
