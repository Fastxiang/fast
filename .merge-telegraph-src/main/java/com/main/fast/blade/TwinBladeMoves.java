package com.main.fast.blade;

import java.util.List;

/** The client plays the poses on the same ticks the server uses for contacts. */
final class TwinBladeMoves {
    static final int IDLE = 0, FIRST = 1, LAST = 4, STARBURST = 5;
    static final int SPECIAL_COOLDOWN = 160;
    enum Cut { IN, OUT, RISE, FALL, THRUST, CROSS }
    record Beat(int tick, int hand, Cut cut) { // 0 = main, 1 = off; CROSS uses both.
        boolean finisher() { return cut == Cut.CROSS; }
    }
    record Move(int duration, int link, List<Beat> beats) {}

    private static final Move[] MOVES = {
        new Move(0, 0, List.of()),
        new Move(12, 8, List.of(new Beat(5, 0, Cut.IN))),
        new Move(12, 8, List.of(new Beat(5, 1, Cut.RISE))),
        new Move(13, 9, List.of(new Beat(6, 0, Cut.THRUST))),
        new Move(17, 17, List.of(new Beat(8, 1, Cut.CROSS))),
        new Move(64, 64, List.of(
                new Beat(9, 0, Cut.IN), new Beat(12, 1, Cut.IN),
                new Beat(15, 0, Cut.RISE), new Beat(18, 1, Cut.FALL),
                new Beat(21, 0, Cut.OUT), new Beat(24, 1, Cut.OUT),
                new Beat(27, 0, Cut.THRUST), new Beat(30, 1, Cut.IN),
                new Beat(33, 0, Cut.FALL), new Beat(35, 1, Cut.RISE),
                new Beat(37, 0, Cut.IN), new Beat(39, 1, Cut.OUT),
                new Beat(41, 0, Cut.OUT), new Beat(43, 1, Cut.THRUST),
                new Beat(46, 0, Cut.RISE), new Beat(55, 1, Cut.CROSS)))
    };

    static Move of(int id) { return MOVES[id]; }
    static int next(int id) { return id >= FIRST && id < LAST ? id + 1 : FIRST; }
    private TwinBladeMoves() {}
}
