package fr.terresbrisees.wildlife;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import fr.terresbrisees.TerresBrisees;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.AvoidEntityGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** A creature of the broken lands. Its temper, look and drop come from {@link Wildlife#SPECIES}. */
public class WildMob extends PathfinderMob implements GeoEntity {
    private static final EntityDataAccessor<String> KIND = SynchedEntityData.defineId(WildMob.class, EntityDataSerializers.STRING);
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
    private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("attack");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final Wildlife.Species own;

    public WildMob(EntityType<? extends WildMob> type, Level level) {
        super(type, level);
        xpReward = 4;
        // Each species has its own entity type, so a creature spawned by any means knows what it is.
        own = Wildlife.byId(BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath());
        if (!level.isClientSide()) {
            apply(own);
        }
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 16)
                .add(Attributes.MOVEMENT_SPEED, 0.28)
                .add(Attributes.ATTACK_DAMAGE, 4)
                .add(Attributes.FOLLOW_RANGE, 20)
                .add(Attributes.STEP_HEIGHT, 1.0);
    }

    public void apply(Wildlife.Species species) {
        entityData.set(KIND, species.id());
        var health = getAttribute(Attributes.MAX_HEALTH);
        var damage = getAttribute(Attributes.ATTACK_DAMAGE);
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (health != null) {
            health.setBaseValue(species.health());
        }
        if (damage != null) {
            damage.setBaseValue(species.damage());
        }
        if (speed != null) {
            speed.setBaseValue(species.speed());
        }
        setHealth(getMaxHealth());
        if (!hasCustomName()) {
            setCustomName(net.minecraft.network.chat.Component.translatable("entity.terres_brisees." + species.id()));
            setCustomNameVisible(false);
        }
    }

    public String kind() {
        String k = entityData.get(KIND);
        if (k != null && !k.isEmpty()) {
            return k;
        }
        return own != null ? own.id() : BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath();
    }

    public Wildlife.Species species() {
        return Wildlife.byId(kind());
    }

    public Identifier model() {
        return TerresBrisees.id(kind());
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(KIND, "");
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new PanicGoal(this, 1.4) {
            @Override
            public boolean canUse() {
                return !species().hostile() && super.canUse();
            }
        });
        goalSelector.addGoal(2, new AvoidEntityGoal<>(this, Player.class, 8, 1.1, 1.4) {
            @Override
            public boolean canUse() {
                return !species().hostile() && super.canUse();
            }
        });
        goalSelector.addGoal(3, new MeleeAttackGoal(this, 1.15, true) {
            @Override
            public boolean canUse() {
                return species().hostile() && super.canUse();
            }
        });
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.8));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 10));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true) {
            @Override
            public boolean canUse() {
                return species().hostile() && super.canUse();
            }
        });
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level().isClientSide() || !(level() instanceof ServerLevel level)) {
            return;
        }
        Wildlife.Species s = species();
        Item drop = BuiltInRegistries.ITEM.getValue(TerresBrisees.id(s.drop()));
        if (drop != null) {
            ItemEntity e = spawnAtLocation(level, new ItemStack(drop, 1 + level.getRandom().nextInt(2)));
            if (e != null) {
                e.setDefaultPickUpDelay();
            }
        }
        if (s.hostile() && level.getRandom().nextFloat() < 0.45f) {
            Item mark = BuiltInRegistries.ITEM.getValue(TerresBrisees.id("marque_gardien"));
            if (mark != null) {
                spawnAtLocation(level, new ItemStack(mark));
                if (source.getEntity() instanceof net.minecraft.server.level.ServerPlayer
                        || getKillCredit() instanceof net.minecraft.server.level.ServerPlayer) {
                    fr.terresbrisees.completion.AchievementProgress.count("s_marques");
                }
            }
        }
    }

    @Override
    public boolean removeWhenFarAway(double distSqr) {
        return true;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putString("Kind", kind());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        String kind = in.getStringOr("Kind", "");
        if (kind.equals(own.id())) {
            entityData.set(KIND, kind);
        } else {
            // Saved before 1.10.0 without a species, or summoned with data: give back the stats of its own species.
            apply(own);
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar registrar) {
        registrar.add(new AnimationController<WildMob>("move", 4, t -> t.setAndContinue(t.isMoving() ? WALK : IDLE)));
        registrar.add(new AnimationController<WildMob>("action", 2, t -> com.geckolib.animation.object.PlayState.STOP)
                .triggerableAnim("attack", ATTACK));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public boolean doHurtTarget(ServerLevel level, net.minecraft.world.entity.Entity target) {
        triggerAnim("action", "attack");
        return super.doHurtTarget(level, target);
    }
}
