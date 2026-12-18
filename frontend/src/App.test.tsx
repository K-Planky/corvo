import { describe, expect, it, vi, beforeEach } from 'vitest';
import { render, screen, waitFor } from '@testing-library/react';
import App from './App';
import type { GameState, User } from './types';

// Stub the API and screens to isolate session and game restoration.
vi.mock('./api', () => ({
  getToken: vi.fn(() => 'tok'),
  me: vi.fn(),
  listGames: vi.fn(),
  getGame: vi.fn(),
  logout: vi.fn(),
}));
import { getGame, getToken, listGames, logout, me } from './api';

vi.mock('./Lobby', () => ({ default: () => <div>LOBBY</div> }));
vi.mock('./GameView', () => ({
  default: ({ initial }: { initial: GameState }) => <div>GAMEVIEW:{initial.id}</div>,
}));

const USER: User = { id: 'me', username: 'me', guest: false, eloRating: 1000 };

function game(id: string, opponentType: GameState['opponentType']): GameState {
  return {
    id,
    opponentType,
    pvpMode: opponentType === 'HUMAN_VS_HUMAN' ? 'RANKED' : null,
    blackPlayerId: 'me',
    whitePlayerId: opponentType === 'HUMAN_VS_HUMAN' ? 'opp' : null,
    botSide: opponentType === 'HUMAN_VS_AI' ? 'WHITE' : null,
    botDifficulty: opponentType === 'HUMAN_VS_AI' ? 'EASY' : null,
    cells: '.'.repeat(64),
    currentTurn: 'BLACK',
    status: 'IN_PROGRESS',
    winnerId: null,
    moveCount: 0,
    blackDiscs: 2,
    whiteDiscs: 2,
    legalMoves: [],
    blackTimeRemainingMs: null,
    whiteTimeRemainingMs: null,
  };
}

beforeEach(() => {
  vi.mocked(getToken).mockReset().mockReturnValue('tok');
  vi.mocked(logout).mockClear();
  vi.mocked(me).mockReset().mockResolvedValue(USER);
  vi.mocked(listGames).mockReset();
  vi.mocked(getGame).mockReset();
  sessionStorage.clear();
});

describe('App boot routing', () => {
  it('opens the lobby immediately on a first visit without requesting a session', () => {
    vi.mocked(getToken).mockReturnValue(null);
    render(<App />);
    expect(screen.getByText('LOBBY')).toBeInTheDocument();
    expect(me).not.toHaveBeenCalled();
    expect(listGames).not.toHaveBeenCalled();
  });

  it('returns an expired session to the guest lobby', async () => {
    vi.mocked(me).mockRejectedValue(new Error('expired'));
    render(<App />);
    expect(await screen.findByText('LOBBY')).toBeInTheDocument();
    expect(logout).toHaveBeenCalledOnce();
    expect(listGames).not.toHaveBeenCalled();
  });

  it('restores a guest in Quick Play after refresh', async () => {
    vi.mocked(me).mockResolvedValue({ ...USER, username: 'Guest', guest: true, eloRating: null });
    const gameInProgress: GameState = { ...game('quick', 'HUMAN_VS_HUMAN'), pvpMode: 'QUICK_PLAY' };
    vi.mocked(listGames).mockResolvedValue([gameInProgress]);
    vi.mocked(getGame).mockResolvedValue(gameInProgress);
    render(<App />);
    expect(await screen.findByText('GAMEVIEW:quick')).toBeInTheDocument();
  });

  it('force-restores a live PvP match on refresh even without a marker (it is inescapable)', async () => {
    const pvp = game('p1', 'HUMAN_VS_HUMAN');
    vi.mocked(listGames).mockResolvedValue([pvp]);
    vi.mocked(getGame).mockResolvedValue(pvp);

    render(<App />);

    await waitFor(() => expect(screen.getByText('GAMEVIEW:p1')).toBeInTheDocument());
    expect(getGame).toHaveBeenCalledWith('p1');
    expect(screen.queryByText('LOBBY')).not.toBeInTheDocument();
  });

  it('prefers a live PvP match over a vs-AI game (that is the one you are locked into)', async () => {
    const ai = game('a1', 'HUMAN_VS_AI');
    const pvp = game('p1', 'HUMAN_VS_HUMAN');
    // Put the bot game first to verify that PvP takes priority over list order.
    vi.mocked(listGames).mockResolvedValue([ai, pvp]);
    vi.mocked(getGame).mockResolvedValue(pvp);

    render(<App />);

    await waitFor(() => expect(screen.getByText('GAMEVIEW:p1')).toBeInTheDocument());
    expect(getGame).toHaveBeenCalledWith('p1');
  });

  it('restores the vs-AI board you were on when a marker points at it', async () => {
    const ai = game('a1', 'HUMAN_VS_AI');
    sessionStorage.setItem('othello.activeGame', 'a1');
    vi.mocked(listGames).mockResolvedValue([ai]);
    vi.mocked(getGame).mockResolvedValue(ai);

    render(<App />);

    await waitFor(() => expect(screen.getByText('GAMEVIEW:a1')).toBeInTheDocument());
    expect(getGame).toHaveBeenCalledWith('a1');
  });

  it('stays in the lobby after leaving a vs-AI game (still IN_PROGRESS but no marker)', async () => {
    // Returning to the lobby clears the tab's marker while the bot game stays active.
    vi.mocked(listGames).mockResolvedValue([game('a1', 'HUMAN_VS_AI')]);

    render(<App />);

    await waitFor(() => expect(screen.getByText('LOBBY')).toBeInTheDocument());
    expect(getGame).not.toHaveBeenCalled();
  });

  it('clears a stale marker and lands on the lobby when the marked game has finished', async () => {
    sessionStorage.setItem('othello.activeGame', 'a1'); // game since finished, not in the list
    vi.mocked(listGames).mockResolvedValue([]);

    render(<App />);

    await waitFor(() => expect(screen.getByText('LOBBY')).toBeInTheDocument());
    expect(getGame).not.toHaveBeenCalled();
    expect(sessionStorage.getItem('othello.activeGame')).toBeNull();
  });

  it('lands on the lobby when there is no in-progress game', async () => {
    vi.mocked(listGames).mockResolvedValue([]);

    render(<App />);

    await waitFor(() => expect(screen.getByText('LOBBY')).toBeInTheDocument());
    expect(getGame).not.toHaveBeenCalled();
  });
});
