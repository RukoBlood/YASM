package ru.progrevgoev.yasm.ai.goals;

import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import ru.progrevgoev.yasm.ai.BehaviorMode;
import ru.progrevgoev.yasm.entity.EntityGirl;

import java.util.Objects;

/**
 * Ordinary passive-NPC roaming while the girl is in
 * {@link BehaviorMode#AUTONOMOUS} mode.
 */
public final class GoalFreeRoam extends WaterAvoidingRandomStrollGoal {
    private final EntityGirl girl;

    public GoalFreeRoam(EntityGirl girl, double speed) {
        super(Objects.requireNonNull(girl, "girl"), speed);
        this.girl = girl;
    }

    @Override
    public boolean canUse() {
        return this.girl.getBehaviorMode() == BehaviorMode.AUTONOMOUS && super.canUse();
    }

    @Override
    public boolean canContinueToUse() {
        return this.girl.getBehaviorMode() == BehaviorMode.AUTONOMOUS && super.canContinueToUse();
    }
}
