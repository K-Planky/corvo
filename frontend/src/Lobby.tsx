import { useEffect, useRef, useState } from 'react';
import { ApiError, createGame, deleteGame, getGame, joinQueue, leaveQueue, listGames } from './api';
import { subscribeToNotifications, type GameSubscription } from './ws';
import type { BotSide, Difficulty, GameState, User } from './types';

interface LobbyProps {
  user: User;
  onOpenGame: (game: GameState) => void;
  onLogout: () => void;
}

const DIFFICULTIES: Difficulty[] = ['EASY', 'MEDIUM', 'HARD'];

export default function Lobby({ user, onOpenGame, onLogout }: LobbyProps) {
  const [difficulty, setDifficulty] = useState<Difficulty>('EASY');
  const [botSide, setBotSide] = useState<BotSide>('WHITE');
  const [games, setGames] = useState<GameState[]>([]);
  const [busy, setBusy] = useState(false);
  const [matching, setMatching] = useState(false);
  const [error, setError] = useState<string | null>(null);

  // The join response and MATCH_FOUND can both open the same game. Share the settled flag across
  // callbacks so the first result or cancellation wins.
  const subRef = useRef<GameSubscription | null>(null);
  const joinRef = useRef<Promise<void> | null>(null);
  const settledRef = useRef(false);
  const queuedRef = useRef(false);

  useEffect(() => {
    listGames('IN_PROGRESS')
      .then(setGames)
      .catch(() => setGames([]));
  }, []);

  // Leave matchmaking on unmount to avoid pairing a player who left the lobby.
  useEffect(() => {
    return () => {
      settledRef.current = true; // Ignore late callbacks after unmount.
      subRef.current?.close();
      void leaveQueueWhenSettled();
    };
  }, []);

  function teardown() {
    subRef.current?.close();
    subRef.current = null;
  }

  // Wait for the join to finish so cancellation cannot reach the server before the enqueue.
  async function leaveQueueWhenSettled() {
    try {
      await joinRef.current;
    } catch {
      // Still attempt cleanup if the server may have received the join.
    }
    if (queuedRef.current) {
      queuedRef.current = false;
      void leaveQueue().catch(() => {});
    }
  }

  function openMatched(game: GameState) {
    if (settledRef.current) return;
    settledRef.current = true;
    queuedRef.current = false; // Matching already removed us from the queue.
    teardown();
    onOpenGame(game);
  }

  function findMatch() {
    if (matching || busy) return;
    setError(null);
    setMatching(true);
    settledRef.current = false;
    queuedRef.current = true;
    // Subscribe before joining because the broker does not replay missed matches.
    subRef.current = subscribeToNotifications(
      (event) => {
        if (event.type === 'MATCH_FOUND') openMatched(event.state);
      },
      () => {
        joinRef.current = joinAndOpen();
      },
    );
  }

  async function joinAndOpen() {
    try {
      const res = await joinQueue();
      if (res.status === 'MATCHED' && res.gameId) {
        try {
          openMatched(await getGame(res.gameId));
        } catch {
          // MATCH_FOUND also carries the new game and can still open it.
        }
      }
    } catch (e) {
      if (settledRef.current) return;
      settledRef.current = true;
      queuedRef.current = false;
      teardown();
      setMatching(false);
      setError(e instanceof ApiError ? e.message : 'Could not find a match.');
    }
  }

  function cancelMatch() {
    settledRef.current = true; // Ignore a late join response.
    teardown();
    setMatching(false);
    void leaveQueueWhenSettled();
  }

  async function start() {
    if (busy) return;
    setBusy(true);
    setError(null);
    try {
      onOpenGame(await createGame(difficulty, botSide));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not start a game.');
      setBusy(false);
    }
  }

  async function resume(id: string) {
    try {
      onOpenGame(await getGame(id));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not open that game.');
    }
  }

  async function remove(id: string) {
    if (!window.confirm('Delete this match? This cannot be undone.')) return;
    try {
      await deleteGame(id);
      setGames((gs) => gs.filter((g) => g.id !== id));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not delete that game.');
    }
  }

  return (
    <section className="lobby">
      <header className="topbar">
        <span className="brand">
          <img className="logo-mark-sm" src="/crow.svg" alt="" width="38" height="38" />
          <h1 className="logo logo-sm">Corvo</h1>
        </span>
        <span className="who">
          {user.username}
          <span className="rating">{user.eloRating} Elo</span>
          <button type="button" className="link" onClick={onLogout}>
            Sign out
          </button>
        </span>
      </header>

      <div className="card">
        <h2>New game</h2>

        <fieldset className="choice">
          <legend>Difficulty</legend>
          {DIFFICULTIES.map((d) => (
            <label key={d} className={`chip ${difficulty === d ? 'chip-on' : ''}`}>
              <input
                type="radio"
                name="difficulty"
                value={d}
                checked={difficulty === d}
                onChange={() => setDifficulty(d)}
              />
              {d.charAt(0) + d.slice(1).toLowerCase()}
            </label>
          ))}
        </fieldset>

        <fieldset className="choice">
          <legend>You play</legend>
          {/* The human takes the side the bot doesn't. Bot=White ⇒ you're Black and move first. */}
          <label className={`chip ${botSide === 'WHITE' ? 'chip-on' : ''}`}>
            <input
              type="radio"
              name="botSide"
              checked={botSide === 'WHITE'}
              onChange={() => setBotSide('WHITE')}
            />
            Black (first)
          </label>
          <label className={`chip ${botSide === 'BLACK' ? 'chip-on' : ''}`}>
            <input
              type="radio"
              name="botSide"
              checked={botSide === 'BLACK'}
              onChange={() => setBotSide('BLACK')}
            />
            White (second)
          </label>
        </fieldset>

        {error && <p className="error">{error}</p>}

        <button type="submit" className="btn btn-primary" disabled={busy} onClick={start}>
          {busy ? 'Starting…' : 'Start game'}
        </button>
      </div>

      <div className="card">
        <h2>Play a person</h2>
        {matching ? (
          <>
            <p className="waiting">Waiting for an opponent…</p>
            <button type="button" className="btn" onClick={cancelMatch}>
              Cancel
            </button>
          </>
        ) : (
          <button type="button" className="btn btn-primary" onClick={findMatch}>
            Find match
          </button>
        )}
      </div>

      {games.length > 0 && (
        <div className="card">
          <h2>Resume</h2>
          <ul className="game-list">
            {games.map((g) => (
              <li key={g.id} className="game-list-row">
                <button type="button" className="game-row" onClick={() => resume(g.id)}>
                  <span>
                    {g.opponentType === 'HUMAN_VS_HUMAN' ? 'vs opponent' : `vs ${g.botDifficulty} bot`} ·
                    move {g.moveCount}
                  </span>
                  <span className="score-mini">
                    {g.blackDiscs}–{g.whiteDiscs}
                  </span>
                </button>
                {/* A multiplayer game belongs to both players. */}
                {g.opponentType === 'HUMAN_VS_AI' && (
                  <button
                    type="button"
                    className="game-delete"
                    aria-label="Delete match"
                    onClick={() => remove(g.id)}
                  >
                    ✕
                  </button>
                )}
              </li>
            ))}
          </ul>
        </div>
      )}
    </section>
  );
}
