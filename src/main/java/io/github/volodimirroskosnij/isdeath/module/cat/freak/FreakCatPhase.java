package io.github.volodimirroskosnij.isdeath.module.cat.freak;

/**
 * Sequential phases of {@link FreakCatModule}'s single-scene horror execution cutscene:
 * {@code RISING -> APPROACHING -> FLIPPING -> RIPPING -> RETURNING}.
 */
public enum FreakCatPhase {
    DISGUISED(0, 0),
    RISING(1, 24),
    APPROACHING(2, 22),
    FLIPPING(3, 18),
    RIPPING(4, 30),
    RETURNING(5, 22);

    private static final FreakCatPhase[] BY_ID = values();

    private final int id;
    private final int durationTicks;

    FreakCatPhase(int id, int durationTicks) {
        this.id = id;
        this.durationTicks = durationTicks;
    }

    public int getId() {
        return this.id;
    }

    public int getDurationTicks() {
        return this.durationTicks;
    }

    public boolean isCutscene() {
        return this != DISGUISED;
    }

    public static FreakCatPhase byId(int id) {
        if (id < 0 || id >= BY_ID.length) {
            return DISGUISED;
        }
        return BY_ID[id];
    }
}
