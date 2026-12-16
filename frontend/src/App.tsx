import { useEffect, useState } from 'react';
import Auth from './Auth';
import Lobby from './Lobby';
import GameView from './GameView';
import { getGame, getToken, listGames, logout, me } from './api';
import type { GameState, User } from './types';

// A bot game stays active even after the user leaves the board. Remember the open board per tab so
// a refresh can distinguish it from a game left in the lobby.
const ACTIVE_GAME_KEY = 'othello.activeGame';

export default function App() {
  const [user, setUser] = useState<User | null>(null);
  const [game, setGame] = useState<GameState | null>(null);
  // Wait for the stored token check before showing the sign-in screen.
  const [booting, setBooting] = useState(getToken() !== null);

  function openGame(g: GameState): void {
    sessionStorage.setItem(ACTIVE_GAME_KEY, g.id);
    setGame(g);
  }

  function closeGame(): void {
    sessionStorage.removeItem(ACTIVE_GAME_KEY);
    setGame(null);
  }

  useEffect(() => {
    if (getToken() === null) return;
    let active = true;
    me()
      .then(async (u) => {
        if (!active) return;
        setUser(u);
        // Always restore a live PvP match. Resume a bot game only if this tab was showing it.
        try {
          const open = await listGames('IN_PROGRESS');
          if (!active) return;
          const savedId = sessionStorage.getItem(ACTIVE_GAME_KEY);
          const pick =
            open.find((g) => g.opponentType === 'HUMAN_VS_HUMAN') ??
            open.find((g) => g.id === savedId);
          if (!pick) {
            sessionStorage.removeItem(ACTIVE_GAME_KEY);
            return;
          }
          // Fetch current legal moves and clocks for this player.
          const full = await getGame(pick.id);
          if (active) openGame(full);
        } catch {
          // Keep the saved game ID so a later refresh can retry.
        }
      })
      .catch(() => active && logout())
      .finally(() => active && setBooting(false));
    return () => {
      active = false;
    };
  }, []);

  if (booting) {
    return <main className="app" />;
  }

  if (!user || !getToken()) {
    return (
      <main className="app">
        <Auth onAuthenticated={setUser} />
      </main>
    );
  }

  if (game) {
    return (
      <main className="app">
        <GameView
          key={game.id}
          initial={game}
          user={user}
          onExit={() => {
            closeGame();
            // A completed PvP match may have changed the player's rating.
            me().then(setUser).catch(() => {});
          }}
        />
      </main>
    );
  }

  return (
    <main className="app">
      <Lobby
        user={user}
        onOpenGame={openGame}
        onLogout={() => {
          logout();
          closeGame();
          setUser(null);
        }}
      />
    </main>
  );
}
