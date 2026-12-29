package fr.terresbrisees.expansion;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import fr.terresbrisees.TerresBrisees;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A familiar, a caravan or an allied boss. The expansion manager creates and removes them. */
public class Companion extends PathfinderMob implements GeoEntity {
    private static final EntityDataAccessor<String> MODEL = SynchedEntityData.defineId(Companion.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> TEXTURE = SynchedEntityData.defineId(Companion.class, EntityDataSerializers.STRING);
    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
    private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("attack");

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    public UUID owner;
    public String kind = "";
    public int life;
    public int timer;

    public Companion(EntityType<? extends Companion> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        // Companions are invulnerable and follow their own path: they never get in the way of building.
        blocksBuilding = false;
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 40).add(Attributes.MOVEMENT_SPEED, 0.32)
                .add(Attributes.ATTACK_DAMAGE, 4).add(Attributes.FOLLOW_RANGE, 32).add(Attributes.STEP_HEIGHT, 1.1);
    }

    public void look(String model, String texture) {
        entityData.set(MODEL, TerresBrisees.id(model).toString());
        entityData.set(TEXTURE, TerresBrisees.id(texture).toString());
    }

    public Identifier model() {
        return Identifier.parse(entityData.get(MODEL));
    }

    public Identifier texture() {
        return Identifier.parse(entityData.get(TEXTURE));
    }

    public boolean flying() {
        return kind.equals("eclaireur") || kind.equals("ondin") || kind.equals("passeur");
    }

    public void act() {
        triggerAnim("action", "attack");
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(MODEL, TerresBrisees.id("caravane").toString());
        b.define(TEXTURE, TerresBrisees.id("caravane").toString());
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        timer++;
        if (getType() == ExpansionRegistry.CARAVAN.get()) {
            if (!ExpansionManager.caravanAlive(this)) {
                discard();
            }
            return;
        }
        ServerPlayer p = owner == null ? null : level.getServer().getPlayerList().getPlayer(owner);
        if (p == null || p.level() != level || !p.isAlive()) {
            discard();
            return;
        }
        if (getType() == ExpansionRegistry.ALLY.get()) {
            ExpansionManager.allyStep(level, this, p);
        } else {
            Familiars.step(level, this, p);
        }
    }

    /** Walks or flies toward a point, teleporting when too far. */
    public void follow(Vec3 to, double near, double speed) {
        double d = position().distanceTo(to);
        if (d > 20) {
            teleportTo(to.x, to.y, to.z);
            getNavigation().stop();
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (flying()) {
            setNoGravity(true);
            Vec3 v = to.subtract(position());
            setDeltaMovement(d < near ? getDeltaMovement().scale(0.6) : v.normalize().scale(Math.min(0.6, 0.08 + d * 0.06)));
            if (d > 0.5) {
                float yaw = (float) (Math.toDegrees(Math.atan2(v.z, v.x)) - 90);
                setYRot(yaw);
                setYBodyRot(yaw);
                setYHeadRot(yaw);
            }
            return;
        }
        if (d <= near) {
            getNavigation().stop();
        } else if (timer % 5 == 0 || getNavigation().isDone()) {
            getNavigation().moveTo(to.x, to.y, to.z, d > 8 ? speed * 1.5 : speed);
        }
    }

    public void place(BlockPos at) {
        snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        return source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) && super.hurtServer(level, source, damage);
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distSqr) {
        return false;
    }

    @Override
    public boolean canBeLeashed() {
        return false;
    }

    @Override
    public boolean canUsePortal(boolean ignorePassenger) {
        return false;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar registrar) {
        registrar.add(new AnimationController<Companion>("move", 4, t -> t.setAndContinue(t.isMoving() ? WALK : IDLE)));
        registrar.add(new AnimationController<Companion>("action", 2, t -> com.geckolib.animation.object.PlayState.STOP)
                .triggerableAnim("attack", ATTACK));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
