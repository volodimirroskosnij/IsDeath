package io.github.volodimirroskosnij.isdeath.module.cow;

import java.util.Objects;

/**
 * Placeholder vanilla-behavior stub modules for adult {@link net.minecraft.world.entity.animal.Cow}.
 */
public final class CowStubModule extends CowModule {

    public static final String STUB_1_ID = "cow.stub.1";
    public static final String STUB_2_ID = "cow.stub.2";

    private final String id;

    public CowStubModule(String id) {
        this.id = Objects.requireNonNull(id, "id");
    }

    @Override
    public String getId() {
        return this.id;
    }
}
