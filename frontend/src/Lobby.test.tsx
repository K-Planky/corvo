import { describe, expect, it, vi, beforeEach } from 'vitest';
import { act, render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import Lobby from './Lobby';
import type { GameState, MatchmakingStatus, User } from './types';
import type { GameEvent } from './ws';

// Keep ApiError as a class so the lobby's instanceof check works.
vi.mock('./api', () => ({
  createGame: vi.fn(),
  getGame: vi.fn(),
  deleteGame: vi.fn(),
  joinQueue: vi.fn(),
  leaveQueue: vi.fn(),
  listGames: vi.fn(),
  ApiError: class ApiError extends Error {},
}));
import { deleteGame, getGame, joinQueue, leaveQueue, listGames } from './api';

// Control when the subscription is ready and when a match arrives.
let pushEvent: (event: GameEvent) => void = () => {};
let ready: (reconnecting?: boolean) => void = () => {};
const closeSub = vi.fn();
vi.mock('./ws', () => ({
  subscribeToNotifications: vi.fn(
    (onEvent: (event: GameEvent) => void, onReady: (reconnecting: boolean) => void) => {
      pushEvent = onEvent;
      ready = (reconnecting = false) => onReady(reconnecting);
      return { close: closeSub };
    },
  ),
}));

const USER: User = { id: 'u1', username: 'alice', guest: false, eloRating: 1000 };

function renderLobby(onOpenGame = vi.fn()) {
  return render(
    <Lobby user={USER} onSession={vi.fn()} onOpenGame={onOpenGame} onLogout={vi.fn()} />,
  );
}

function makeGame(id: string): GameState {
  return {
    id,
    opponentType: 'HUMAN_VS_HUMAN',
    pvpMode: 'QUICK_PLAY',
    blackPlayerId: 'u1',
    whitePlayerId: 'u2',
    botSide: null,
    botDifficulty: null,
    cells: '.'.repeat(64),
    currentTurn: 'BLACK',
    status: 'IN_PROGRESS',
    winnerId: null,
    moveCount: 0,
    blackDiscs: 2,
    whiteDiscs: 2,
    legalMoves: [],
    blackTimeRemainingMs: 300000,
    whiteTimeRemainingMs: 300000,
  };
}

function makeAiGame(id: string): GameState {
  return {
    ...makeGame(id),
    opponentType: 'HUMAN_VS_AI',
    pvpMode: null,
    botSide: 'WHITE',
    botDifficulty: 'EASY',
    whitePlayerId: null,
    blackTimeRemainingMs: null,
    whiteTimeRemainingMs: null,
  };
}

beforeEach(() => {
  vi.clearAllMocks();
  pushEvent = () => {};
  ready = () => {};
  vi.mocked(listGames).mockResolvedValue([]); // Lobby lists in-progress games on mount.
  vi.mocked(leaveQueue).mockResolvedValue(undefined);
});

describe('Lobby matchmaking', () => {
  it('subscribes then joins the queue and shows a waiting state', async () => {
    vi.mocked(joinQueue).mockResolvedValue({ status: 'QUEUED', gameId: null });
    renderLobby();

    await userEvent.click(screen.getByRole('button', { name: 'Quick Play' }));
    expect(screen.getByText(/waiting for an opponent/i)).toBeInTheDocument();

    await act(async () => {
      ready();
    });
    expect(joinQueue).toHaveBeenCalledTimes(1);
    expect(joinQueue).toHaveBeenCalledWith('QUICK_PLAY');
  });

  it('starts Ranked directly for an account and ignores Quick Play notifications', async () => {
    vi.mocked(joinQueue).mockResolvedValue({ status: 'QUEUED', gameId: null });
    const onOpenGame = vi.fn();
    renderLobby(onOpenGame);
    await userEvent.click(screen.getByRole('button', { name: 'Ranked' }));
    await act(async () => ready());
    expect(joinQueue).toHaveBeenCalledWith('RANKED');
    expect(screen.getByRole('status')).toHaveTextContent('Ranked');
    expect(screen.getByRole('button', { name: 'Start game' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Sign out' })).toBeDisabled();

    act(() => pushEvent({ type: 'MATCH_FOUND', state: makeGame('unrelated') }));
    expect(onOpenGame).not.toHaveBeenCalled();
    const ranked: GameState = { ...makeGame('ranked'), pvpMode: 'RANKED' };
    act(() => pushEvent({ type: 'MATCH_FOUND', state: ranked }));
    expect(onOpenGame).toHaveBeenCalledWith(ranked);
  });

  it('ignores a cancelled subscription becoming ready during a new search', async () => {
    vi.mocked(joinQueue).mockResolvedValue({ status: 'QUEUED', gameId: null });
    renderLobby();
    await userEvent.click(screen.getByRole('button', { name: 'Quick Play' }));
    const staleReady = ready;
    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }));
    await userEvent.click(screen.getByRole('button', { name: 'Ranked' }));
    await act(async () => staleReady());
    expect(joinQueue).not.toHaveBeenCalled();
    await act(async () => ready());
    expect(joinQueue).toHaveBeenCalledExactlyOnceWith('RANKED');
  });

  it('rejoins on reconnect unless a match was already made while offline', async () => {
    vi.mocked(joinQueue).mockResolvedValue({ status: 'QUEUED', gameId: null });
    const onOpenGame = vi.fn();
    renderLobby(onOpenGame);
    await userEvent.click(screen.getByRole('button', { name: 'Quick Play' }));
    await act(async () => ready());
    await act(async () => ready(true));
    expect(joinQueue).toHaveBeenCalledTimes(2);
    expect(joinQueue).toHaveBeenLastCalledWith('QUICK_PLAY');
    const matched = makeGame('missed');
    vi.mocked(listGames).mockResolvedValue([matched]);
    await act(async () => ready(true));
    expect(joinQueue).toHaveBeenCalledTimes(2);
    expect(onOpenGame).toHaveBeenCalledWith(matched);
  });

  it('opens the game from a MATCH_FOUND push after being QUEUED', async () => {
    vi.mocked(joinQueue).mockResolvedValue({ status: 'QUEUED', gameId: null });
    const onOpenGame = vi.fn();
    renderLobby(onOpenGame);

    await userEvent.click(screen.getByRole('button', { name: 'Quick Play' }));
    await act(async () => {
      ready();
    });
    expect(onOpenGame).not.toHaveBeenCalled();

    const matched = makeGame('g-push');
    act(() => pushEvent({ type: 'MATCH_FOUND', state: matched }));
    expect(onOpenGame).toHaveBeenCalledWith(matched);
  });

  it('opens immediately on a MATCHED response and does not double-open on the push', async () => {
    const matched = makeGame('g-sync');
    vi.mocked(joinQueue).mockResolvedValue({ status: 'MATCHED', gameId: 'g-sync' });
    vi.mocked(getGame).mockResolvedValue(matched);
    const onOpenGame = vi.fn();
    renderLobby(onOpenGame);

    await userEvent.click(screen.getByRole('button', { name: 'Quick Play' }));
    await act(async () => {
      ready();
    });
    await waitFor(() => expect(onOpenGame).toHaveBeenCalledWith(matched));
    expect(getGame).toHaveBeenCalledWith('g-sync');

    // The join response and the push refer to the same game. Open it once.
    act(() => pushEvent({ type: 'MATCH_FOUND', state: matched }));
    expect(onOpenGame).toHaveBeenCalledTimes(1);
  });

  it('falls back to the MATCH_FOUND push when the post-MATCHED fetch fails', async () => {
    const matched = makeGame('g-fetchfail');
    vi.mocked(joinQueue).mockResolvedValue({ status: 'MATCHED', gameId: 'g-fetchfail' });
    vi.mocked(getGame).mockRejectedValue(new Error('boom'));
    const onOpenGame = vi.fn();
    renderLobby(onOpenGame);

    await userEvent.click(screen.getByRole('button', { name: 'Quick Play' }));
    await act(async () => {
      ready();
    });
    await waitFor(() => expect(getGame).toHaveBeenCalledWith('g-fetchfail'));
    expect(onOpenGame).not.toHaveBeenCalled(); // fetch failed, not aborted, still waiting on the push.

    act(() => pushEvent({ type: 'MATCH_FOUND', state: matched }));
    expect(onOpenGame).toHaveBeenCalledWith(matched);
  });

  it('does not open a match that resolves after the user cancels', async () => {
    let resolveJoin!: (v: MatchmakingStatus) => void;
    vi.mocked(joinQueue).mockReturnValue(
      new Promise<MatchmakingStatus>((r) => {
        resolveJoin = r;
      }),
    );
    vi.mocked(getGame).mockResolvedValue(makeGame('g-late'));
    const onOpenGame = vi.fn();
    renderLobby(onOpenGame);

    await userEvent.click(screen.getByRole('button', { name: 'Quick Play' }));
    await act(async () => {
      ready(); // join POST is now in flight (pending).
    });
    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }));

    // A late match response must respect the cancellation.
    await act(async () => {
      resolveJoin({ status: 'MATCHED', gameId: 'g-late' });
    });
    expect(onOpenGame).not.toHaveBeenCalled();
    await waitFor(() => expect(leaveQueue).toHaveBeenCalled());
  });

  it('leaves the queue when the user cancels', async () => {
    vi.mocked(joinQueue).mockResolvedValue({ status: 'QUEUED', gameId: null });
    renderLobby();

    await userEvent.click(screen.getByRole('button', { name: 'Quick Play' }));
    await act(async () => {
      ready();
    });

    await userEvent.click(screen.getByRole('button', { name: 'Cancel' }));
    await waitFor(() => expect(leaveQueue).toHaveBeenCalledTimes(1));
    expect(screen.getByRole('button', { name: 'Quick Play' })).toBeInTheDocument();
  });

  it('leaves the queue when the screen unmounts while waiting', async () => {
    vi.mocked(joinQueue).mockResolvedValue({ status: 'QUEUED', gameId: null });
    const { unmount } = renderLobby();

    await userEvent.click(screen.getByRole('button', { name: 'Quick Play' }));
    await act(async () => {
      ready();
    });

    unmount();
    await waitFor(() => expect(leaveQueue).toHaveBeenCalledTimes(1));
  });
});

describe('Lobby Resume, delete', () => {
  it('deletes a single-player game after confirmation and removes its row', async () => {
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(true);
    vi.mocked(listGames).mockResolvedValue([makeAiGame('g1')]);
    vi.mocked(deleteGame).mockResolvedValue(undefined);
    renderLobby();

    const del = await screen.findByRole('button', { name: /delete match/i });
    await userEvent.click(del);

    expect(confirm).toHaveBeenCalled();
    await waitFor(() => expect(deleteGame).toHaveBeenCalledWith('g1'));
    await waitFor(() =>
      expect(screen.queryByRole('button', { name: /delete match/i })).not.toBeInTheDocument(),
    );
    expect(screen.queryByText('Resume')).not.toBeInTheDocument();
  });

  it('does nothing when the user cancels the confirmation', async () => {
    const confirm = vi.spyOn(window, 'confirm').mockReturnValue(false);
    vi.mocked(listGames).mockResolvedValue([makeAiGame('g1')]);
    renderLobby();

    const del = await screen.findByRole('button', { name: /delete match/i });
    await userEvent.click(del);

    expect(confirm).toHaveBeenCalled();
    expect(deleteGame).not.toHaveBeenCalled();
    expect(screen.getByRole('button', { name: /delete match/i })).toBeInTheDocument();
  });

  it('offers no delete control for a multiplayer game', async () => {
    vi.mocked(listGames).mockResolvedValue([makeGame('pvp1')]); // HUMAN_VS_HUMAN
    renderLobby();

    await screen.findByText(/Quick Play · move/i);
    expect(screen.queryByRole('button', { name: /delete match/i })).not.toBeInTheDocument();
  });
});
