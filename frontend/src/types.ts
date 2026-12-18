// The server supplies the board, legal moves and outcomes for the client to render.

export type Player = 'BLACK' | 'WHITE';
export type BotSide = 'BLACK' | 'WHITE';
export type Difficulty = 'EASY' | 'MEDIUM' | 'HARD';
export type PvpMode = 'QUICK_PLAY' | 'RANKED';

export const modeLabels: Record<PvpMode, string> = {
  QUICK_PLAY: 'Quick Play',
  RANKED: 'Ranked',
};

export type GameStatus =
  | 'IN_PROGRESS'
  | 'BLACK_WON'
  | 'WHITE_WON'
  | 'DRAW'
  | 'ABANDONED';

export interface User {
  id: string;
  username: string;
  guest: boolean;
  eloRating: number | null;
}

export interface AuthResponse {
  token: string;
  user: User;
}

/** `gameId` is present only when another player was already waiting. */
export interface MatchmakingStatus {
  status: 'QUEUED' | 'MATCHED';
  gameId: string | null;
}

export interface GameState {
  id: string;
  opponentType: string;
  pvpMode: PvpMode | null;
  blackPlayerId: string | null;
  whitePlayerId: string | null;
  // Null for a human-vs-human game (no bot); set only for HUMAN_VS_AI.
  botSide: BotSide | null;
  botDifficulty: Difficulty | null;
  // Each of the 64 squares at row * 8 + col holds 'B', 'W' or '.'. JavaScript numbers cannot
  // represent every 64-bit bitboard exactly.
  cells: string;
  currentTurn: Player;
  status: GameStatus;
  winnerId: string | null;
  moveCount: number;
  blackDiscs: number;
  whiteDiscs: number;
  legalMoves: number[];
  // Time left in milliseconds. Only the active clock runs. Both values are null in untimed games.
  blackTimeRemainingMs: number | null;
  whiteTimeRemainingMs: number | null;
}

export interface RatingHistoryPoint {
  gameId: string;
  oldRating: number;
  newRating: number;
  delta: number;
  createdAt: string;
}

export interface UserStats {
  id: string;
  username: string;
  eloRating: number | null;
  gamesPlayed: number;
  wins: number;
  losses: number;
  draws: number;
  ratingHistory: RatingHistoryPoint[];
}

export function isOver(game: GameState): boolean {
  return game.status !== 'IN_PROGRESS';
}

/** Only valid for games against a bot. */
export function humanSide(game: GameState): Player {
  return game.botSide === 'BLACK' ? 'WHITE' : 'BLACK';
}

export function viewerSide(game: GameState, userId: string): Player {
  if (game.opponentType === 'HUMAN_VS_HUMAN') {
    return game.blackPlayerId === userId ? 'BLACK' : 'WHITE';
  }
  return humanSide(game);
}
