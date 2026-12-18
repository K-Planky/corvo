import { describe, expect, it, vi, beforeEach } from 'vitest';
import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import GameView, { STAGE_MS } from './GameView';
import type { GameState, User } from './types';
import type { GameEvent } from './ws';

vi.mock('./api', () => ({
  submitMove: vi.fn(),
  getGame: vi.fn(),
  getUserStats: vi.fn(),
  ApiError: class ApiError extends Error {},
}));
import { getGame, submitMove } from './api';

const USER: User = { id: 'u1', username: 'me', guest: false, eloRating: 1000 };

// Capture the socket callbacks so tests can deliver moves and trigger reconnects independently.
let pushEvent: (event: GameEvent) => void = () => {};
let reconnect: () => void = () => {};
const closeSub = vi.fn();
vi.mock('./ws', () => ({
  subscribeToGame: vi.fn(
    (_gameId: string, onEvent: (event: GameEvent) => void, onReconnect?: () => void) => {
      pushEvent = onEvent;
      reconnect = onReconnect ?? (() => {});
      return { close: closeSub };
    },
  ),
}));

// '.' x 64 with the four centre discs of the opening position set (index = row*8+col).
function emptyCells(): string[] {
  return Array.from({ length: 64 }, () => '.');
}

const OPENING: GameState = {
  id: 'g1',
  opponentType: 'HUMAN_VS_AI',
  pvpMode: null,
  blackPlayerId: 'u1',
  whitePlayerId: null,
  botSide: 'WHITE',
  botDifficulty: 'EASY',
  cells: (() => {
    const c = emptyCells();
    c[27] = 'W';
    c[28] = 'B';
    c[35] = 'B';
    c[36] = 'W';
    return c.join('');
  })(),
  currentTurn: 'BLACK', // the human (Black) moves first
  status: 'IN_PROGRESS',
  winnerId: null,
  moveCount: 0,
  blackDiscs: 2,
  whiteDiscs: 2,
  legalMoves: [19, 26, 37, 44], // d3, c4, f5, e6
  blackTimeRemainingMs: null, // vs-AI is unclocked
  whiteTimeRemainingMs: null,
};

// The move response places Black on d3 and flips d4. White's reply arrives separately.
const AFTER_HUMAN_D3: GameState = {
  ...OPENING,
  cells: (() => {
    const c = OPENING.cells.split('');
    c[19] = 'B';
    c[27] = 'B';
    return c.join('');
  })(),
  currentTurn: 'WHITE',
  moveCount: 1,
  blackDiscs: 4,
  whiteDiscs: 1,
  legalMoves: [], // not the human's turn
};

// White's reply returns the turn to Black.
const AFTER_BOT_REPLY: GameState = {
  ...AFTER_HUMAN_D3,
  cells: (() => {
    const c = AFTER_HUMAN_D3.cells.split('');
    c[20] = 'W'; // some bot placement
    c[19] = 'W'; // (illustrative flip, the client only renders what it's told)
    return c.join('');
  })(),
  currentTurn: 'BLACK',
  moveCount: 2,
  blackDiscs: 3,
  whiteDiscs: 3,
  legalMoves: [18, 34],
};

describe('GameView', () => {
  beforeEach(() => {
    vi.mocked(submitMove).mockReset();
    vi.mocked(getGame).mockReset();
    pushEvent = () => {};
    reconnect = () => {};
  });

  it('renders the board from the cells string', () => {
    const { container } = render(<GameView initial={OPENING} user={USER} onExit={() => {}} />);
    // Scope to the board so the scoreboard's mini discs aren't counted.
    expect(container.querySelectorAll('.board .disc-black')).toHaveLength(2);
    expect(container.querySelectorAll('.board .disc-white')).toHaveLength(2);
    expect(screen.getByText('Your move')).toBeInTheDocument();
  });

  it('submits a move, shows the bot thinking, then re-renders from the staged bot reply push', async () => {
    vi.mocked(submitMove).mockResolvedValue(AFTER_HUMAN_D3);
    render(<GameView initial={OPENING} user={USER} onExit={() => {}} />);

    // d3 is square 19; the Board labels squares with their algebraic coordinate.
    await userEvent.click(screen.getByLabelText('d3'));

    await waitFor(() => expect(submitMove).toHaveBeenCalledWith('g1', { position: 19 }));
    await waitFor(() => expect(screen.getByText('Bot is thinking…')).toBeInTheDocument());
    expect(screen.getByText('4')).toBeInTheDocument();

    // An immediate reply still has to wait for the human move to animate.
    act(() => pushEvent({ type: 'MOVE_MADE', state: AFTER_BOT_REPLY }));
    expect(screen.queryByText('Your move')).not.toBeInTheDocument();

    await waitFor(() => expect(screen.getByText('Your move')).toBeInTheDocument(), {
      timeout: STAGE_MS + 1000,
    });
    expect(screen.getAllByText('3')).toHaveLength(2);
  });

  it('shows the human move first even when a fast bot reply races ahead of the POST response', async () => {
    // An early WebSocket reply must still leave time for the player's move to animate.
    let resolveMove!: (s: GameState) => void;
    vi.mocked(submitMove).mockReturnValue(new Promise<GameState>((res) => (resolveMove = res)));
    render(<GameView initial={OPENING} user={USER} onExit={() => {}} />);

    await userEvent.click(screen.getByLabelText('d3'));
    await waitFor(() => expect(submitMove).toHaveBeenCalledWith('g1', { position: 19 }));

    // Hold the bot's reply until the POST resolves.
    act(() => pushEvent({ type: 'MOVE_MADE', state: AFTER_BOT_REPLY }));
    expect(screen.getAllByText('2')).toHaveLength(2);

    await act(async () => resolveMove(AFTER_HUMAN_D3));
    await waitFor(() => expect(screen.getByText('Bot is thinking…')).toBeInTheDocument());
    expect(screen.getByText('4')).toBeInTheDocument();
    expect(screen.queryByText('Your move')).not.toBeInTheDocument();

    await waitFor(() => expect(screen.getByText('Your move')).toBeInTheDocument(), {
      timeout: STAGE_MS + 1000,
    });
    expect(screen.getAllByText('3')).toHaveLength(2);
  });

  it('renders the terminal result from a GAME_OVER push', async () => {
    render(<GameView initial={OPENING} user={USER} onExit={() => {}} />);

    act(() =>
      pushEvent({
        type: 'GAME_OVER',
        state: { ...OPENING, status: 'BLACK_WON', legalMoves: [], blackDiscs: 40, whiteDiscs: 24 },
      }),
    );

    // An unchanged move count can indicate a forfeit only in PvP.
    await waitFor(() => expect(screen.getByText('You win! 🎉')).toBeInTheDocument());
    expect(screen.queryByText(/forfeit/i)).not.toBeInTheDocument();
    expect(screen.getByText('40')).toBeInTheDocument(); // final disc count from the push
  });

  it('re-GETs authoritative state on a socket reconnect, catching a move missed during the gap', async () => {
    // The bot moved while the socket was down. Only the reconnect fetch can restore its move.
    vi.mocked(getGame).mockResolvedValue(AFTER_BOT_REPLY);
    render(<GameView initial={OPENING} user={USER} onExit={() => {}} />);
    expect(screen.getAllByText('2')).toHaveLength(2); // opening board before reconnect

    await act(async () => reconnect());

    await waitFor(() => expect(getGame).toHaveBeenCalledWith('g1'));
    await waitFor(() => expect(screen.getByText('Your move')).toBeInTheDocument());
    expect(screen.getAllByText('3')).toHaveLength(2);
  });

  it('keeps the ← Lobby exit available for an in-progress vs-AI game (only PvP locks in)', () => {
    render(<GameView initial={OPENING} user={USER} onExit={() => {}} />);
    expect(screen.getByRole('button', { name: /lobby/i })).toBeInTheDocument();
  });

  it('offers a Pass action when the human has no legal move', () => {
    const stuck: GameState = { ...OPENING, legalMoves: [] };
    render(<GameView initial={stuck} user={USER} onExit={() => {}} />);
    expect(screen.getByRole('button', { name: /pass/i })).toBeInTheDocument();
  });

  it('shows the result when the game is over', () => {
    const won: GameState = {
      ...OPENING,
      status: 'BLACK_WON',
      legalMoves: [],
      blackDiscs: 40,
      whiteDiscs: 24,
    };
    render(<GameView initial={won} user={USER} onExit={() => {}} />);
    expect(screen.getByText(/you win/i)).toBeInTheDocument();
  });
});
