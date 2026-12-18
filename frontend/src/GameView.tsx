import { useCallback, useEffect, useRef, useState } from 'react';
import Board from './Board';
import { ApiError, getGame, getUserStats, submitMove } from './api';
import { subscribeToGame, type GameEvent } from './ws';
import { isOver, modeLabels, viewerSide, type GameState, type Player, type User } from './types';

// A fast reply can arrive before React paints our move. Leave time for the 450 ms disc flip and a
// brief pause before showing the next position.
export const STAGE_MS = 750;

interface GameViewProps {
  initial: GameState;
  user: User;
  onExit: () => void;
}

export default function GameView({ initial, user, onExit }: GameViewProps) {
  const [game, setGame] = useState<GameState>(initial);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const pvp = game.opponentType === 'HUMAN_VS_HUMAN';
  const [opponentName, setOpponentName] = useState<string | null>(null);
  const [oppOffline, setOppOffline] = useState(false);
  const [forfeit, setForfeit] = useState(false);
  // Hide stale move hints and the Pass button while a newer board waits to animate.
  const [staging, setStaging] = useState(false);

  // Start at negative infinity so the first update can appear immediately.
  const lastShownAt = useRef(Number.NEGATIVE_INFINITY);
  const shownMoveCount = useRef(initial.moveCount);
  const queue = useRef<GameState[]>([]);
  const stageTimer = useRef<ReturnType<typeof setTimeout> | null>(null);

  // A forfeit ends the game without advancing the move count. Remember the last live position so a
  // final MOVE_MADE and GAME_OVER for the same move cannot be mistaken for a forfeit.
  const lastLiveMoveCount = useRef(initial.moveCount);

  // Count down from the server's clock values when each position appears.
  const clockAnchor = useRef(performance.now());
  const [, setClockTick] = useState(0);

  // A WebSocket reply can beat the move response. Hold it until our own move is queued so both
  // positions animate in order.
  const moveInFlight = useRef(false);
  const heldPush = useRef<GameState | null>(null);

  // Use the latest callback when a delayed update fires.
  const flushRef = useRef<() => void>(() => {});
  const flush = useCallback(() => {
    if (stageTimer.current !== null || queue.current.length === 0) return;
    const wait = lastShownAt.current + STAGE_MS - performance.now();
    if (wait > 0) {
      setStaging(true);
      stageTimer.current = setTimeout(() => {
        stageTimer.current = null;
        flushRef.current();
      }, wait);
      return;
    }
    const next = queue.current.shift()!;
    lastShownAt.current = performance.now();
    shownMoveCount.current = next.moveCount;
    setGame(next);
    const more = queue.current.length > 0;
    setStaging(more);
    if (more) {
      stageTimer.current = setTimeout(() => {
        stageTimer.current = null;
        flushRef.current();
      }, STAGE_MS);
    }
  }, []);
  flushRef.current = flush;

  // Ignore older positions. Merge events for the same move so a status change like GAME_OVER can
  // update the board without replaying its animation.
  const showState = useCallback(
    (next: GameState) => {
      // Check for forfeits before merging events for the same move.
      if (next.status === 'IN_PROGRESS') {
        lastLiveMoveCount.current = Math.max(lastLiveMoveCount.current, next.moveCount);
      } else {
        setForfeit(next.moveCount === lastLiveMoveCount.current);
      }
      const tail = queue.current.length
        ? queue.current[queue.current.length - 1].moveCount
        : shownMoveCount.current;
      if (next.moveCount < tail) return;
      if (next.moveCount === tail) {
        if (queue.current.length) queue.current[queue.current.length - 1] = next;
        else setGame(next);
        return;
      }
      queue.current.push(next);
      flush();
    },
    [flush],
  );

  useEffect(
    () => () => {
      if (stageTimer.current !== null) clearTimeout(stageTimer.current);
    },
    [],
  );

  const you = viewerSide(game, user.id);
  const over = isOver(game);
  const yourTurn = !over && !staging && game.currentTurn === you;
  const mustPass = yourTurn && game.legalMoves.length === 0;
  const waiting = !over && !yourTurn;
  const clocks = game.blackTimeRemainingMs != null;

  // Only the active player's clock runs, and both stop at game over.
  function remainingMs(side: Player): number | null {
    const base = side === 'BLACK' ? game.blackTimeRemainingMs : game.whiteTimeRemainingMs;
    if (base == null) return null;
    if (!over && game.currentTurn === side) {
      return Math.max(0, base - (performance.now() - clockAnchor.current));
    }
    return base;
  }

  // Keep the newest position if multiple updates arrive during a move request.
  const applyIncoming = useCallback(
    (state: GameState) => {
      if (moveInFlight.current) {
        if (!heldPush.current || state.moveCount >= heldPush.current.moveCount) {
          heldPush.current = state;
        }
      } else {
        showState(state);
      }
    },
    [showState],
  );

  // Fetch a fresh snapshot after reconnecting to recover any missed moves.
  useEffect(() => {
    const sub = subscribeToGame(
      initial.id,
      (event: GameEvent) => {
        if (event.state.id !== initial.id) return;
        // Presence changes only affect the notice. Their snapshots can be stale.
        if (event.type === 'OPPONENT_DISCONNECTED') {
          setOppOffline(true);
          return;
        }
        if (event.type === 'OPPONENT_RECONNECTED') {
          setOppOffline(false);
          return;
        }
        applyIncoming(event.state);
      },
      () => {
        void getGame(initial.id).then(applyIncoming).catch(() => {});
      },
    );
    return () => sub.close();
  }, [initial.id, applyIncoming]);

  useEffect(() => {
    clockAnchor.current = performance.now();
  }, [game]);

  // Refresh the display between server updates.
  useEffect(() => {
    if (!clocks || over) return;
    const t = setInterval(() => setClockTick((n) => n + 1), 250);
    return () => clearInterval(t);
  }, [clocks, over]);

  // Keep the fallback label if the public profile lookup fails.
  useEffect(() => {
    if (!pvp) return;
    const opponentId = game.blackPlayerId === user.id ? game.whitePlayerId : game.blackPlayerId;
    if (!opponentId) return;
    let active = true;
    getUserStats(opponentId)
      .then((s) => {
        if (active) setOpponentName(s.username);
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [pvp, game.blackPlayerId, game.whitePlayerId, user.id]);

  async function play(move: { position: number } | { pass: true }) {
    if (busy) return;
    moveInFlight.current = true;
    setBusy(true);
    setError(null);
    try {
      showState(await submitMove(game.id, move));
    } catch (e) {
      setError(e instanceof ApiError ? e.message : 'Something went wrong.');
    } finally {
      setBusy(false);
      moveInFlight.current = false;
      if (heldPush.current) {
        const held = heldPush.current;
        heldPush.current = null;
        showState(held);
      }
    }
  }

  return (
    <section className="game">
      <header className="game-bar">
        {/* Players can leave a live bot game and resume it later. */}
        {!(pvp && !over) && (
          <button type="button" className="link" onClick={onExit}>
            ← Lobby
          </button>
        )}
        <span className="game-meta">
          {game.pvpMode && `${modeLabels[game.pvpMode]} · `}
          You play {sideLabel(you)} ·{' '}
          {pvp ? `vs ${opponentName ?? 'Opponent'}` : `${game.botDifficulty} bot`}
        </span>
      </header>

      <div className="scoreboard">
        <Score
          side="BLACK"
          discs={game.blackDiscs}
          active={!over && game.currentTurn === 'BLACK'}
          you={you === 'BLACK'}
          clock={remainingMs('BLACK')}
        />
        <Score
          side="WHITE"
          discs={game.whiteDiscs}
          active={!over && game.currentTurn === 'WHITE'}
          you={you === 'WHITE'}
          clock={remainingMs('WHITE')}
        />
      </div>

      {/* The turn clock keeps running during the reconnect grace period. */}
      {oppOffline && !over && (
        <p className="banner banner-warn">Opponent disconnected, waiting for them to reconnect…</p>
      )}

      <Banner
        game={game}
        you={you}
        waiting={waiting}
        waitingLabel={pvp ? 'Waiting for opponent…' : 'Bot is thinking…'}
        forfeit={pvp && forfeit}
      />

      <Board
        cells={game.cells}
        legalMoves={game.legalMoves}
        turn={game.currentTurn}
        interactive={yourTurn && !busy}
        onPlay={(square) => play({ position: square })}
      />

      {error && <p className="error">{error}</p>}

      <div className="actions">
        {mustPass && (
          <button
            type="button"
            className="btn"
            disabled={busy}
            onClick={() => play({ pass: true })}
          >
            No legal move, Pass
          </button>
        )}
        {over && (
          <button type="button" className="btn" onClick={onExit}>
            Back to lobby
          </button>
        )}
      </div>
    </section>
  );
}

function Score({
  side,
  discs,
  active,
  you,
  clock,
}: {
  side: Player;
  discs: number;
  active: boolean;
  you: boolean;
  clock: number | null;
}) {
  return (
    <div className={`score ${active ? 'score-active' : ''}`}>
      <span className={`disc disc-${side.toLowerCase()} disc-sm`} />
      <span className="score-count">{discs}</span>
      {clock != null && (
        <span className={`score-clock ${clock < 10_000 ? 'score-clock-low' : ''}`}>
          {formatClock(clock)}
        </span>
      )}
      {you && <span className="score-you">you</span>}
    </div>
  );
}

function Banner({
  game,
  you,
  waiting,
  waitingLabel,
  forfeit,
}: {
  game: GameState;
  you: Player;
  waiting: boolean;
  waitingLabel: string;
  forfeit: boolean;
}) {
  if (isOver(game)) {
    return (
      <p className={`banner banner-result ${resultClass(game, you)}`}>
        {resultText(game, you, forfeit)}
      </p>
    );
  }
  const label = waiting ? waitingLabel : 'Your move';
  return (
    <p className="banner">
      <span className={`turn-dot disc disc-${game.currentTurn.toLowerCase()}`} />
      <span className="banner-text">{label}</span>
    </p>
  );
}

function resultText(game: GameState, you: Player, forfeit: boolean): string {
  if (game.status === 'DRAW') return "It's a draw.";
  const winner: Player = game.status === 'BLACK_WON' ? 'BLACK' : 'WHITE';
  if (winner === you) return forfeit ? 'You win, opponent forfeited 🎉' : 'You win! 🎉';
  return forfeit ? 'You lose, forfeited' : 'You lose.';
}

function resultClass(game: GameState, you: Player): string {
  if (game.status === 'DRAW') return 'banner-draw';
  const winner: Player = game.status === 'BLACK_WON' ? 'BLACK' : 'WHITE';
  return winner === you ? 'banner-win' : 'banner-lose';
}

/** Format a remaining-time bank (ms) as m:ss, rounding up so a sub-second value still shows 0:01. */
function formatClock(ms: number): string {
  const totalSec = Math.ceil(ms / 1000);
  const min = Math.floor(totalSec / 60);
  const sec = totalSec % 60;
  return `${min}:${sec.toString().padStart(2, '0')}`;
}

function sideLabel(side: Player): string {
  return side === 'BLACK' ? 'Black' : 'White';
}
