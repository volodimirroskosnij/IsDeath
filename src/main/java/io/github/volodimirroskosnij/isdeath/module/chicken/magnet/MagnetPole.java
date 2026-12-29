package io.github.volodimirroskosnij.isdeath.module.chicken.magnet;

/**
 * Polarity half of a paired {@link MagnetChickenModule} pair:
 * {@link #RED} (North pole) and {@link #BLUE} (South pole).
 */
public enum MagnetPole {

    RED(0),
    BLUE(1);

    private final int id;

    MagnetPole(int id) {
        this.id = id;
    }

    public int getId() {
        return this.id;
    }

    public MagnetPole opposite() {
        return this == RED ? BLUE : RED;
    }

    public static MagnetPole fromId(int id) {
        return id == 1 ? BLUE : RED;
    }
}
