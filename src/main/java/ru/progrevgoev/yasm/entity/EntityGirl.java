package ru.progrevgoev.yasm.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import ru.progrevgoev.yasm.ai.BehaviorMode;
import ru.progrevgoev.yasm.ai.goals.GoalFollowPlayer;
import ru.progrevgoev.yasm.ai.goals.GoalFreeRoam;
import ru.progrevgoev.yasm.ai.goals.GoalStay;
import ru.progrevgoev.yasm.scene.SceneManager;

import java.util.Objects;

public abstract class EntityGirl extends PathfinderMob {
    private final SceneManager sceneManager = new SceneManager(this);
    private BehaviorMode behaviorMode = BehaviorMode.FOLLOW;

    public boolean isAnchored; //FLAG: is girl anchored to bed.
    public static boolean hasSexWithPlayer; //FLAG: is girl having sex with player
    public boolean isNaked; //FLAG: is Naked (Clothes material and/or model parts hidden)

    protected EntityGirl(EntityType<? extends EntityGirl> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.25D)
                .add(Attributes.FOLLOW_RANGE, 24.0D);
    }

    @Override
    protected void registerGoals() {
        // Mode-gated movement goals share the MOVE flag; only the goal matching
        // the current BehaviorMode becomes active. Scene-specific goals can be
        // added later without changing the spawnable entity.
        this.goalSelector.addGoal(0, new FloatGoal(this));
        this.goalSelector.addGoal(2, new GoalStay(this));
        this.goalSelector.addGoal(3, new GoalFollowPlayer(this, 1.0D, 10.0F, 3.0F));
        this.goalSelector.addGoal(5, new GoalFreeRoam(this, 1.0D));
        this.goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.level().isClientSide) {
            sceneManager.tick();
        }
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("YasmBehavior", behaviorMode.name());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.contains("YasmBehavior")) {
            behaviorMode = BehaviorMode.fromId(tag.getString("YasmBehavior"));
        }
    }

    public SceneManager getSceneManager() {
        return sceneManager;
    }

    public BehaviorMode getBehaviorMode() {
        return behaviorMode;
    }

    /**
     * Short description shown in the girl's actions menu. The translation key
     * is derived from the entity type's description id; subclasses can override
     * this method if a more specific description is needed.
     */
    public Component getMenuDescription() {
        return Component.translatableWithFallback(
                this.getType().getDescriptionId() + ".description",
                "A YASM companion."
        );
    }

    public void setBehaviorMode(BehaviorMode behaviorMode) {
        BehaviorMode newMode = Objects.requireNonNull(behaviorMode, "behaviorMode");
        if (this.behaviorMode == newMode) {
            return;
        }
        this.behaviorMode = newMode;
        if (!this.level().isClientSide) {
            // Mode-gated goals stop themselves on the next selector tick; stop
            // the current path immediately so a stale path cannot keep moving
            // the girl after switching to STAY or AUTONOMOUS.
            this.getNavigation().stop();
        }
    }

    public abstract ResourceLocation getModelId();
}
