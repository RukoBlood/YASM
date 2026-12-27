package ru.progrevgoev.yasm.ai.goals;

import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import ru.progrevgoev.yasm.ai.BehaviorMode;
import ru.progrevgoev.yasm.entity.EntityGirl;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;

/**
 * Follows the nearest player while the girl is in
 * {@link BehaviorMode#FOLLOW} mode.
 *
 * <p>The goal uses distance hysteresis: it starts when the player moves farther
 * than {@code startDistance} and stops once the girl is within
 * {@code stopDistance}. The path is recalculated periodically and immediately
 * whenever the current path ends while the player keeps moving.</p>
 */
public final class GoalFollowPlayer extends Goal {
    private static final int REPATH_INTERVAL_TICKS = 5;
    private static final double TARGET_MOVE_REPATH_SQR = 1.0D;

    private final EntityGirl girl;
    private final double speed;
    private final float startDistance;
    private final float stopDistance;

    @Nullable
    private Player target;
    private int repathTicks;
    private double lastPathX;
    private double lastPathY;
    private double lastPathZ;

    public GoalFollowPlayer(EntityGirl girl, double speed, float startDistance, float stopDistance) {
        this.girl = Objects.requireNonNull(girl, "girl");
        if (!Double.isFinite(speed) || speed <= 0.0D) {
            throw new IllegalArgumentException("speed must be finite and positive");
        }
        if (!Float.isFinite(startDistance) || !Float.isFinite(stopDistance)) {
            throw new IllegalArgumentException("follow distances must be finite");
        }
        if (stopDistance < 0.0F) {
            throw new IllegalArgumentException("stopDistance must not be negative");
        }
        if (startDistance <= stopDistance) {
            throw new IllegalArgumentException("startDistance must be greater than stopDistance");
        }

        this.speed = speed;
        this.startDistance = startDistance;
        this.stopDistance = stopDistance;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (this.girl.getBehaviorMode() != BehaviorMode.FOLLOW) {
            this.target = null;
            return false;
        }

        Player candidate = this.findNearestPlayer();
        if (candidate == null || this.girl.distanceToSqr(candidate) <= (double) (this.startDistance * this.startDistance)) {
            this.target = null;
            return false;
        }

        this.target = candidate;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (this.girl.getBehaviorMode() != BehaviorMode.FOLLOW || this.target == null) {
            return false;
        }
        if (!this.target.isAlive() || this.target.isSpectator() || this.target.level() != this.girl.level()) {
            return false;
        }

        double distanceSqr = this.girl.distanceToSqr(this.target);
        if (distanceSqr <= (double) (this.stopDistance * this.stopDistance)) {
            return false;
        }

        double followRange = this.getFollowRange();
        return distanceSqr <= followRange * followRange;
    }

    @Override
    public void start() {
        this.repathTicks = 0;
        this.repathToTarget();
    }

    @Override
    public void stop() {
        this.target = null;
        this.girl.getNavigation().stop();
    }

    @Override
    public void tick() {
        if (this.target == null) {
            return;
        }

        this.girl.getLookControl().setLookAt(
                this.target,
                10.0F,
                (float) this.girl.getMaxHeadXRot()
        );

        boolean pathFinished = this.girl.getNavigation().isDone();
        if (--this.repathTicks <= 0 || (pathFinished && this.targetMovedSinceLastPath())) {
            this.repathToTarget();
        }
    }

    private void repathToTarget() {
        if (this.target == null) {
            return;
        }
        this.girl.getNavigation().moveTo(this.target, this.speed);
        this.repathTicks = this.adjustedTickDelay(REPATH_INTERVAL_TICKS);
        this.lastPathX = this.target.getX();
        this.lastPathY = this.target.getY();
        this.lastPathZ = this.target.getZ();
    }

    private boolean targetMovedSinceLastPath() {
        if (this.target == null) {
            return false;
        }
        return this.target.position().distanceToSqr(this.lastPathX, this.lastPathY, this.lastPathZ)
                > TARGET_MOVE_REPATH_SQR;
    }

    @Nullable
    private Player findNearestPlayer() {
        double range = this.getFollowRange();
        List<Player> players = this.girl.level().getEntitiesOfClass(
                Player.class,
                this.girl.getBoundingBox().inflate(range),
                player -> player.isAlive() && !player.isSpectator()
        );

        Player nearest = null;
        double nearestDistanceSqr = range * range;
        for (Player player : players) {
            double distanceSqr = this.girl.distanceToSqr(player);
            if (distanceSqr <= nearestDistanceSqr) {
                nearest = player;
                nearestDistanceSqr = distanceSqr;
            }
        }
        return nearest;
    }

    private double getFollowRange() {
        double attributeRange = this.girl.getAttributeValue(Attributes.FOLLOW_RANGE);
        return Math.max(attributeRange, (double) this.startDistance + 1.0D);
    }

    public double getSpeed() {
        return this.speed;
    }

    public float getStartDistance() {
        return this.startDistance;
    }

    public float getStopDistance() {
        return this.stopDistance;
    }
}
