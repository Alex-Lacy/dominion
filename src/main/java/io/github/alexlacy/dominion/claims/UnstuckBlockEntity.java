package io.github.alexlacy.dominion.claims;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/** Who placed an Unstuck Block and when (game time), so only they (and the land's owner) can break it, and it knows when to crumble. */
public class UnstuckBlockEntity extends BlockEntity {
    private @Nullable UUID placer;
    private long placedAt;

    public UnstuckBlockEntity(BlockPos pos, BlockState state) {
        super(ClaimEvents.UNSTUCK_ENTITY.get(), pos, state);
    }

    void placed(@Nullable UUID who, long time) {
        placer = who;
        placedAt = time;
        setChanged();
    }

    /** For the game tests: as if placed by who at time. */
    public void placedForTest(@Nullable UUID who, long time) {
        placed(who, time);
    }

    public @Nullable UUID placer() {
        return placer;
    }

    public long placedAt() {
        return placedAt;
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        String p = in.getStringOr("placer", "");
        try {
            placer = p.isEmpty() ? null : UUID.fromString(p);
        } catch (IllegalArgumentException damaged) {
            placer = null;
        }
        placedAt = in.getLongOr("placed_at", 0);
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        if (placer != null) out.putString("placer", placer.toString());
        out.putLong("placed_at", placedAt);
    }
}
