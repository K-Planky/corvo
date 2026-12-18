import { useEffect, useRef, useState } from 'react';
import Auth from './Auth';
import {
  ApiError,
  createGame,
  deleteGame,
  getGame,
  joinQueue,
  leaveQueue,
  listGames,
  startGuestSession,
} from './api';
import { subscribeToNotifications, type GameSubscription } from './ws';
import {
  modeLabels,
  type BotSide,
  type Difficulty,
  type GameState,
  type MatchmakingStatus,
  type PvpMode,
  type User,
} from './types';

interface LobbyProps {
  user: User | null;
  onSession: (user: User) => void;
  onOpenGame: (game: GameState) => void;
  onLogout: () => void;
}

interface MatchSearch {
  subscription?: GameSubscription;
  join?: Promise<MatchmakingStatus>;
}

const DIFFICULTIES: Difficulty[] = ['EASY', 'MEDIUM', 'HARD'];

export default function Lobby({ user, onSession, onOpenGame, onLogout }: LobbyProps) {
  const [signingIn, setSigningIn] = useState(false);
  const [difficulty, setDifficulty] = useState<Difficulty>('EASY');
  const [botSide, setBotSide] = useState<BotSide>('WHITE');
  const [games, setGames] = useState<GameState[]>([]);
  const [busy, setBusy] = useState<'BOT' | 'RESUME' | 'CANCEL' | PvpMode | null>(null);
  const [matching, setMatching] = useState<PvpMode | null>(null);
  const [error, setError] = useState<string | null>(null);
  const searchRef = useRef<MatchSearch | null>(null);
  const guest = !user || user.guest;
  const disabled = !!busy || !!matching;
  const userId = user?.id;

  useEffect(() => {
    setGames([]);
    if (!userId) return;
    let active = true;
    listGames('IN_PROGRESS')
      .then((open) => {
        if (active) setGames(open);
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [userId]);

  useEffect(() => {
    return () => {
      void stopSearch();
    };
  }, []);

  // The push and HTTP response race each other. Only the active search can open a board.
  function findMatch(mode: PvpMode) {
    setMatching(mode);
    const search: MatchSearch = {};
    searchRef.current = search;

    function openMatched(game: GameState) {
      if (searchRef.current !== search || game.pvpMode !== mode) return;
      searchRef.current = null;
      search.subscription?.close();
      onOpenGame(game);
    }

    // Subscribe before joining because the broker does not replay missed matches.
    search.subscription = subscribeToNotifications(
      (event) => {
        if (event.type === 'MATCH_FOUND') openMatched(event.state);
      },
      async (reconnecting) => {
        if (searchRef.current !== search) return;
        try {
          if (reconnecting) {
            const open = await listGames('IN_PROGRESS');
            if (searchRef.current !== search) return;
            const missed = open.find((game) => game.pvpMode === mode);
            if (missed) {
              openMatched(missed);
              return;
            }
          }
          search.join = joinQueue(mode);
          const res = await search.join;
          if (res.status === 'MATCHED' && res.gameId && searchRef.current === search) {
            // MATCH_FOUND can still open the board if the snapshot request fails.
            void getGame(res.gameId).then(openMatched).catch(() => {});
          }
        } catch (e) {
          if (searchRef.current !== search) return;
          searchRef.current = null;
          search.subscription?.close();
          setMatching(null);
          setError(e instanceof ApiError ? e.message : 'Could not find a match.');
        }
      },
    );
  }

  async function stopSearch() {
    const search = searchRef.current;
    if (!search) return;
    searchRef.current = null;
    search.subscription?.close();
    if (search.join) {
      // Finish the join before leaving, and leave before another mode can be selected.
      await search.join.catch(() => {});
      await leaveQueue().catch(() => {});
    }
  }

  async function cancelMatch() {
    setBusy('CANCEL');
    await stopSearch();
    setMatching(null);
    setBusy(null);
  }

  async function start(mode: 'BOT' | PvpMode) {
    if (disabled || (mode === 'RANKED' && guest)) return;
    setError(null);
    setBusy(mode);
    try {
      if (!user) {
        const session = await startGuestSession();
        onSession(session.user);
      }
      if (mode === 'BOT') {
        onOpenGame(await createGame(difficulty, botSide));
      } else {
        findMatch(mode);
      }
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not start a game.');
    } finally {
      setBusy(null);
    }
  }

  async function resume(id: string) {
    setBusy('RESUME');
    try {
      onOpenGame(await getGame(id));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Could not open that game.');
    } finally {
      setBusy(null);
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

  if (signingIn) {
    return (
      <Auth
        onCancel={() => setSigningIn(false)}
        onAuthenticated={(account) => {
          onSession(account);
          setSigningIn(false);
        }}
      />
    );
  }

  return (
    <section className="lobby">
      <header className="topbar">
        <span className="brand">
          <img className="logo-mark-sm" src="/crow.svg" alt="" width="38" height="38" />
          <h1 className="logo logo-sm">Corvo</h1>
        </span>
        <span className="who">
          <span className="player-name">{guest ? 'Guest' : user.username}</span>
          {!guest && <span className="rating">{user.eloRating} Elo</span>}
          <button
            type="button"
            className="link"
            disabled={disabled}
            onClick={guest ? () => setSigningIn(true) : onLogout}
          >
            {guest ? 'Sign in' : 'Sign out'}
          </button>
        </span>
      </header>

      {error && <p className="error" role="alert">{error}</p>}

      <div className="card">
        <h2>New game</h2>

        <fieldset className="choice" disabled={disabled}>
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

        <fieldset className="choice" disabled={disabled}>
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

        <button
          type="button"
          className="btn btn-primary"
          disabled={disabled}
          onClick={() => start('BOT')}
        >
          {busy === 'BOT' ? 'Starting…' : 'Start game'}
        </button>
      </div>

      <div className="card">
        <h2>Multiplayer</h2>
        {matching ? (
          <>
            <p className="waiting" role="status">
              {modeLabels[matching]} · Waiting for an opponent…
            </p>
            <button type="button" className="btn" disabled={!!busy} onClick={cancelMatch}>
              {busy === 'CANCEL' ? 'Cancelling…' : 'Cancel'}
            </button>
          </>
        ) : (
          <div className="match-options">
            <button
              type="button"
              className="btn btn-primary"
              disabled={disabled}
              onClick={() => start('QUICK_PLAY')}
            >
              {busy === 'QUICK_PLAY' ? 'Connecting…' : 'Quick Play'}
            </button>
            {/* Disabled buttons cannot take focus, so let keyboard users focus the wrapper. */}
            <span
              className="ranked-option"
              tabIndex={guest ? 0 : undefined}
              aria-describedby={guest ? 'ranked-tip' : undefined}
            >
              <button
                type="button"
                className="btn btn-primary"
                disabled={guest || disabled}
                aria-describedby={guest ? 'ranked-tip' : undefined}
                onClick={() => start('RANKED')}
              >
                Ranked
              </button>
              {guest && <span id="ranked-tip" role="tooltip">Sign in to play Ranked.</span>}
            </span>
          </div>
        )}
      </div>

      {user && games.length > 0 && (
        <div className="card">
          <h2>Resume</h2>
          <ul className="game-list">
            {games.map((g) => (
              <li key={g.id} className="game-list-row">
                <button
                  type="button"
                  className="game-row"
                  disabled={disabled}
                  onClick={() => resume(g.id)}
                >
                  <span>
                    {g.pvpMode ? modeLabels[g.pvpMode] : `vs ${g.botDifficulty} bot`} · move {g.moveCount}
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
                    disabled={disabled}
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
