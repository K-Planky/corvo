import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import App from './App';
import { getToken, logout } from './api';
import type { User } from './types';

// Exercise the real lobby, sign-in forms, token storage and REST client together.
vi.mock('./ws', () => ({
  subscribeToNotifications: vi.fn((_, ready) => {
    ready();
    return { close: vi.fn() };
  }),
  subscribeToGame: vi.fn(() => ({ close: vi.fn() })),
}));

const guest: User = { id: 'visitor', username: 'Guest', guest: true, eloRating: null };
const account: User = { id: 'account', username: 'alice', guest: false, eloRating: 1200 };
const fetchApi = vi.fn();

beforeEach(() => {
  vi.stubGlobal('fetch', fetchApi);
  fetchApi.mockReset().mockImplementation(async (url: string) => {
    switch (url) {
      case '/api/auth/guest':
        return Response.json({ user: guest, token: 'guest-token' });
      case '/api/auth/login':
      case '/api/auth/register':
        return Response.json({ user: account, token: 'account-token' });
      case '/api/games?status=IN_PROGRESS':
        return Response.json([]);
      case '/api/matchmaking/queue?mode=QUICK_PLAY':
      case '/api/matchmaking/queue?mode=RANKED':
        return Response.json({ status: 'QUEUED', gameId: null });
      case '/api/matchmaking/queue':
        return new Response(null, { status: 204 });
      case '/api/games':
        return Response.json({
          id: 'bot-game', opponentType: 'HUMAN_VS_AI', pvpMode: null,
          blackPlayerId: guest.id, whitePlayerId: null, botSide: 'WHITE', botDifficulty: 'EASY',
          status: 'IN_PROGRESS', currentTurn: 'BLACK', moveCount: 0, winnerId: null,
          cells: '.'.repeat(64), legalMoves: [19], blackDiscs: 2, whiteDiscs: 2,
          blackTimeRemainingMs: null, whiteTimeRemainingMs: null,
        });
      default:
        throw new Error(`Unexpected request to ${url}`);
    }
  });
});

afterEach(() => {
  logout();
  sessionStorage.clear();
  vi.unstubAllGlobals();
});

function expectPost(path: string, token: string) {
  expect(fetchApi).toHaveBeenCalledWith(
    `/api/${path}`,
    expect.objectContaining({
      method: 'POST',
      headers: expect.objectContaining({ Authorization: `Bearer ${token}` }),
    }),
  );
}

describe('Guest lobby', () => {
  it('browses freely and reuses one guest identity across Quick Play and bot games', async () => {
    const user = userEvent.setup();
    render(<App />);
    expect(screen.getByRole('heading', { name: 'Multiplayer' })).toBeInTheDocument();
    expect(screen.getByText('Guest')).toBeInTheDocument();
    expect(screen.queryByText(/\d+ Elo/)).not.toBeInTheDocument();
    expect(fetchApi).not.toHaveBeenCalled();

    await user.click(screen.getByRole('button', { name: 'Quick Play' }));
    expect(await screen.findByRole('status')).toHaveTextContent('Quick Play');
    expectPost('matchmaking/queue?mode=QUICK_PLAY', 'guest-token');
    expect(getToken()).toBe('guest-token');
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(screen.getByRole('button', { name: 'Ranked' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'Start game' }));
    expectPost('games', 'guest-token');
    expect(await screen.findByText('Your move')).toBeInTheDocument();
    expect(fetchApi.mock.calls.filter(([url]) => url === '/api/auth/guest')).toHaveLength(1);
  });

  it('keeps the original card order and disables Ranked for guests with a sign-in hint', async () => {
    render(<App />);
    expect(screen.getAllByRole('heading', { level: 2 }).map((h) => h.textContent))
      .toEqual(['New game', 'Multiplayer']);
    const ranked = screen.getByRole('button', { name: 'Ranked' });
    expect(ranked).toBeDisabled();
    expect(ranked).toHaveAccessibleDescription('Sign in to play Ranked.');
    await userEvent.click(ranked);
    expect(screen.queryByLabelText('Username')).not.toBeInTheDocument();
    expect(fetchApi).not.toHaveBeenCalled();
  });

  it('can return from sign-in without joining or creating a session', async () => {
    render(<App />);
    await userEvent.click(screen.getByRole('button', { name: 'Sign in' }));
    await userEvent.click(screen.getByRole('button', { name: /Back to lobby/ }));
    expect(screen.getByRole('button', { name: 'Quick Play' })).toBeEnabled();
    expect(fetchApi).not.toHaveBeenCalled();
  });

  it('only joins Ranked after successfully signing in with an account', async () => {
    const user = userEvent.setup();
    render(<App />);
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    await user.type(screen.getByLabelText('Username'), 'alice');
    await user.type(screen.getByLabelText('Password'), 'correcthorse');
    expect(fetchApi).not.toHaveBeenCalled();
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    expect(screen.queryByRole('tooltip')).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Ranked' })).toBeEnabled();
    expect(fetchApi.mock.calls.some(([url]) => url.includes('matchmaking'))).toBe(false);
    await user.click(screen.getByRole('button', { name: 'Ranked' }));
    expect(await screen.findByRole('status')).toHaveTextContent('Ranked');
    expectPost('matchmaking/queue?mode=RANKED', 'account-token');
    expect(screen.getByText('1200 Elo')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    await user.click(screen.getByRole('button', { name: 'Sign out' }));
    expect(screen.getByText('Guest')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Ranked' })).toBeDisabled();
    expect(getToken()).toBeNull();
  });

  it('allows registration from the header without entering a queue', async () => {
    const user = userEvent.setup();
    render(<App />);
    await user.click(screen.getByRole('button', { name: 'Sign in' }));
    await user.click(screen.getByRole('button', { name: 'Create one' }));
    await user.type(screen.getByLabelText('Username'), 'alice');
    await user.type(screen.getByLabelText('Password'), 'correcthorse');
    await user.type(screen.getByLabelText('Confirm password'), 'correcthorse');
    await user.click(screen.getByRole('button', { name: 'Create account' }));
    expect(await screen.findByText('1200 Elo')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Ranked' })).toBeEnabled();
    expect(fetchApi.mock.calls.some(([url]) => url.includes('matchmaking'))).toBe(false);
  });
});
