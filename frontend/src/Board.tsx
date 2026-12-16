// Render the server's board and legal moves. GameView spaces out updates so each capture can
// animate.

import { useRef } from 'react';
import type { Player } from './types';

interface BoardProps {
  cells: string;
  legalMoves: number[];
  // Whose turn it is, used only to tint the legal-move hints with the side about to play.
  turn: Player;
  interactive: boolean;
  onPlay: (square: number) => void;
}

const FILES = ['a', 'b', 'c', 'd', 'e', 'f', 'g', 'h'];

export default function Board({
  cells,
  legalMoves,
  turn,
  interactive,
  onPlay,
}: BoardProps) {
  const legal = new Set(legalMoves);

  // Advance the previous board only when the cells change. A clock tick or busy-state update during
  // a flip must preserve the animated element until the next position.
  const prevRef = useRef(cells);
  const curRef = useRef(cells);
  if (cells !== curRef.current) {
    prevRef.current = curRef.current;
    curRef.current = cells;
  }
  const prev = prevRef.current;

  // Squares where a disc was just placed (empty -> disc). Captures cascade outward from these.
  const placed: number[] = [];
  for (let i = 0; i < 64; i++) {
    if (prev[i] === '.' && cells[i] !== '.') placed.push(i);
  }

  // Standard orientation: rank 8 on top, file a on the left. Square index is row*8+col with a1=0.
  const ranks = [7, 6, 5, 4, 3, 2, 1, 0];

  return (
    <div className="board-frame">
      <div className="board">
        {ranks.map((row) =>
          FILES.map((file, col) => {
            const square = row * 8 + col;
            const cell = cells[square];
            const playable = interactive && legal.has(square);
            return (
              <button
                key={square}
                type="button"
                className="square"
                aria-label={`${file}${row + 1}`}
                data-square={square}
                disabled={!playable}
                onClick={() => onPlay(square)}
              >
                {cell !== '.' && renderDisc(square, cell, prev[square], flipDelay(square, placed))}
                {cell === '.' && playable && (
                  <span
                    className={`hint hint-${turn.toLowerCase()}`}
                    aria-hidden="true"
                  />
                )}
              </button>
            );
          }),
        )}
      </div>
    </div>
  );
}

const CASCADE_STEP_MS = 70;

/**
 * Stagger captures outward from the nearest new disc. Chebyshev distance counts horizontal,
 * vertical and diagonal steps equally.
 */
function flipDelay(square: number, placed: number[]): number {
  if (placed.length === 0) return 0;
  const r = Math.floor(square / 8);
  const c = square % 8;
  let nearest = Infinity;
  for (const p of placed) {
    const chebyshev = Math.max(Math.abs(r - Math.floor(p / 8)), Math.abs(c - (p % 8)));
    nearest = Math.min(nearest, chebyshev);
  }
  return Math.max(0, nearest - 1) * CASCADE_STEP_MS;
}

function renderDisc(square: number, cell: string, before: string, delayMs: number) {
  const color = cell === 'B' ? 'black' : 'white';

  if (before !== '.' && before !== cell) {
    // Include the new colour in the key so another capture on this square restarts the flip.
    const from = before === 'B' ? 'black' : 'white';
    return (
      <span className="flip-wrap" key={`${square}-flip-${cell}`}>
        {/* Use the same delay so the shadow narrows as the disc turns edge-on. */}
        <span className="flip-shadow" style={{ animationDelay: `${delayMs}ms` }} aria-hidden="true" />
        <span className="flipper" style={{ animationDelay: `${delayMs}ms` }}>
          <span className={`disc face disc-${from}`} />
          <span className={`disc face face-back disc-${color}`} />
        </span>
      </span>
    );
  }
  if (before === '.') {
    return <span className={`disc disc-${color} disc-pop`} key={`${square}-place-${cell}`} />;
  }
  return <span className={`disc disc-${color}`} />;
}
