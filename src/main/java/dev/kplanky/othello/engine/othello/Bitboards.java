package dev.kplanky.othello.engine.othello;

import java.util.function.LongUnaryOperator;

/**
 * Shifts bitboards one square at a time with {@code a1 = 0} and index {@code row * 8 + col}.
 * Eastward shifts can wrap an h-file disc onto the next row's a-file, so they mask the result with
 * {@link #NOT_A_FILE}. Westward shifts use {@link #NOT_H_FILE}. Vertical shifts discard bits beyond
 * the board naturally.
 */
final class Bitboards {

    private Bitboards() {
    }

    /** All squares except the a-file (col 0). */
    static final long NOT_A_FILE = 0xFEFEFEFEFEFEFEFEL;

    /** All squares except the h-file (col 7). */
    static final long NOT_H_FILE = 0x7F7F7F7F7F7F7F7FL;

    static long east(long b) {
        return (b << 1) & NOT_A_FILE;
    }

    static long west(long b) {
        return (b >>> 1) & NOT_H_FILE;
    }

    static long north(long b) {
        return b << 8;
    }

    static long south(long b) {
        return b >>> 8;
    }

    static long northeast(long b) {
        return (b << 9) & NOT_A_FILE;
    }

    static long northwest(long b) {
        return (b << 7) & NOT_H_FILE;
    }

    static long southeast(long b) {
        return (b >>> 7) & NOT_A_FILE;
    }

    static long southwest(long b) {
        return (b >>> 9) & NOT_H_FILE;
    }

    /** All eight directions, for iterating move generation and flipping uniformly. */
    static final LongUnaryOperator[] DIRECTIONS = {
        Bitboards::east,
        Bitboards::west,
        Bitboards::north,
        Bitboards::south,
        Bitboards::northeast,
        Bitboards::northwest,
        Bitboards::southeast,
        Bitboards::southwest,
    };
}
