package io.github.volodimirroskosnij.isdeath.module.bee.pufik;

/**
 * Identifies the left or right cargo flank of a tamed {@link PufikBeeModule}.
 */
public enum PufikChestSide {
    LEFT("leftChests", "leftChestItems"),
    RIGHT("rightChests", "rightChestItems");

    private final String countTag;
    private final String itemsTag;

    PufikChestSide(String countTag, String itemsTag) {
        this.countTag = countTag;
        this.itemsTag = itemsTag;
    }

    public String getCountTag() {
        return this.countTag;
    }

    public String getItemsTag() {
        return this.itemsTag;
    }

    public String getTitleKey(int chestCount) {
        return chestCount >= 2 ? "container.chestDouble" : "container.chest";
    }

    public PufikChestSide opposite() {
        return this == LEFT ? RIGHT : LEFT;
    }
}
