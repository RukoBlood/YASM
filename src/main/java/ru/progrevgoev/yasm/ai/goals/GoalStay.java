package ru.progrevgoev.yasm.ai.goals;

import net.minecraft.world.entity.ai.goal.Goal;
import ru.progrevgoev.yasm.ai.BehaviorMode;
import ru.progrevgoev.yasm.entity.EntityGirl;

import java.util.EnumSet;
import java.util.Objects;

/**
 * Holds the girl at her current position while she is in
 * {@link BehaviorMode#STAY} mode.
 */
public final class GoalStay extends Goal {
    private final EntityGirl girl;

    public GoalStay(EntityGirl girl) {
        this.girl = Objects.requireNonNull(girl, "girl");
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return this.girl.getBehaviorMode() == BehaviorMode.STAY;
    }

    @Override
    public boolean canContinueToUse() {
        return this.girl.getBehaviorMode() == BehaviorMode.STAY;
    }

    @Override
    public void start() {
        this.girl.getNavigation().stop();
    }

    @Override
    public void tick() {
        this.girl.getNavigation().stop();
    }
}
