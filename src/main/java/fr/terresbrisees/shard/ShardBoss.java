package fr.terresbrisees.shard;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import fr.terresbrisees.TerresBrisees;
import fr.terresbrisees.data.ShardDefinition;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.MoveTowardsRestrictionGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/** Generic shard boss. Its look, stats and abilities come from the shard definition. */
public class ShardBoss extends Monster implements GeoEntity {
    private static final EntityDataAccessor<String> MODEL = SynchedEntityData.defineId(ShardBoss.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> TEXTURE = SynchedEntityData.defineId(ShardBoss.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> ENRAGED = SynchedEntityData.defineId(ShardBoss.class, EntityDataSerializers.BOOLEAN);
    private static final String DEFAULT_MODEL = TerresBrisees.MOD_ID + ":gardien_vert";

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
    private static final RawAnimation ATTACK = RawAnimation.begin().thenPlay("attack");
    private static final RawAnimation SLAM = RawAnimation.begin().thenPlay("slam");
    private static final int SLAM_WINDUP = 15;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent bar = new ServerBossEvent(UUID.randomUUID(), Component.empty(),
            BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.NOTCHED_10);
    private Identifier shard;
    private int colors;
    private int slamTimer = 60;
    private int windup;
    private int abilityTimer = 100;
    private int strikeTimer;
    private net.minecraft.world.phys.Vec3 strikeAt;
    private boolean defeated;

    public ShardBoss(EntityType<? extends ShardBoss> type, Level level) {
        super(type, level);
        xpReward = 50;
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, 100)
                .add(Attributes.ATTACK_DAMAGE, 6)
                .add(Attributes.MOVEMENT_SPEED, 0.28)
                .add(Attributes.FOLLOW_RANGE, 32)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.8)
                .add(Attributes.ARMOR, 4);
    }

    public void setup(ShardDefinition def, int colors) {
        shard = def.id();
        this.colors = colors;
        ShardDefinition.Boss b = def.boss();
        entityData.set(MODEL, b.model().toString());
        entityData.set(TEXTURE, b.texture().toString());
        set(Attributes.SCALE, b.scale());
        applyStats(b);
        setHealth(getMaxHealth());
        setCustomName(Component.translatable(b.name()));
        setHomeTo(blockPosition(), optional() || finalBoss() ? 16 : 10);
        updateBar(def);
    }

    private void applyStats(ShardDefinition.Boss b) {
        if (echo()) {
            addTag("terres_brisees.echo");
        }
        set(Attributes.MAX_HEALTH, b.health() * (1 + b.scaling().health() * colors) * (echo() ? 1.5 : 1));
        set(Attributes.ATTACK_DAMAGE, b.damage() * damageFactor(b) * (enraged() ? 1.2 : 1));
        set(Attributes.MOVEMENT_SPEED, b.speed() * (enraged() ? 1.25 : 1));
        set(Attributes.ARMOR, b.armor() + colors * 0.5);
    }

    /** Brings an unhurt boss up to date when more colors have been obtained since it appeared. */
    public void rescale(ShardDefinition def, int now) {
        if ((now == colors && (!echo() || entityTags().contains("terres_brisees.echo"))) || enraged() || getHealth() < getMaxHealth()) {
            return;
        }
        colors = now;
        applyStats(def.boss());
        setHealth(getMaxHealth());
        TerresBrisees.LOGGER.info("Boss renforcé : {} ({} PV, {} autre(s) couleur(s) obtenue(s))", def.id(), (int) getMaxHealth(), colors);
    }

    /** After the Fracture, dungeon bosses grow stronger. */
    private boolean echo() {
        return getType() == TerresBrisees.SHARD_BOSS.get() && !level().isClientSide() && fr.terresbrisees.expansion.ExpansionManager.epilogue();
    }

    public int colors() {
        return colors;
    }

    private double damageFactor(ShardDefinition.Boss b) {
        return (1 + b.scaling().damage() * colors) * (echo() ? 1.3 : 1);
    }

    private void set(net.minecraft.core.Holder<Attribute> a, double v) {
        var inst = getAttribute(a);
        if (inst != null) {
            inst.setBaseValue(v);
        }
    }

    private void updateBar(ShardDefinition def) {
        bar.setName(Component.translatable(def.boss().name()));
        bar.setColor(switch (def.color()) {
            case VERT, VERT_CLAIR -> BossEvent.BossBarColor.GREEN;
            case ROUGE, ORANGE, MARRON -> BossEvent.BossBarColor.RED;
            case JAUNE -> BossEvent.BossBarColor.YELLOW;
            case BLEU, BLEU_CLAIR, CYAN -> BossEvent.BossBarColor.BLUE;
            case ROSE, MAGENTA -> BossEvent.BossBarColor.PINK;
            case VIOLET, NOIR -> BossEvent.BossBarColor.PURPLE;
            default -> BossEvent.BossBarColor.WHITE;
        });
    }

    public boolean finalBoss() {
        return getType() == TerresBrisees.FINAL_BOSS.get();
    }

    public boolean optional() {
        return getType() == TerresBrisees.OPTIONAL_BOSS.get();
    }

    private ShardDefinition definition() {
        if (shard == null) {
            return null;
        }
        if (finalBoss()) {
            return fr.terresbrisees.completion.CompletionManager.bossDefinition(shard);
        }
        return optional() ? fr.terresbrisees.activity.ActivityManager.bossDefinition(shard) : DungeonManager.definition(shard);
    }

    public Identifier shard() {
        return shard;
    }

    public Identifier model() {
        return Identifier.parse(entityData.get(MODEL));
    }

    public Identifier texture() {
        return Identifier.parse(entityData.get(TEXTURE));
    }

    public boolean enraged() {
        return entityData.get(ENRAGED);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(MODEL, DEFAULT_MODEL);
        b.define(TEXTURE, DEFAULT_MODEL);
        b.define(ENRAGED, false);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.0, true));
        goalSelector.addGoal(4, new MoveTowardsRestrictionGoal(this, 1.0));
        goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.6));
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 12));
        goalSelector.addGoal(8, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        bar.setProgress(getHealth() / getMaxHealth());
        if (tickCount % 10 == 0) {
            for (ServerPlayer p : level.players()) {
                if (p.distanceToSqr(this) < 28 * 28) {
                    bar.addPlayer(p);
                } else {
                    bar.removePlayer(p);
                }
            }
        }
        ShardDefinition def = definition();
        if (def == null) {
            return;
        }
        if (optional() && tickCount % 20 == 0 && !fr.terresbrisees.activity.ActivityManager.stillActive(this)) {
            bar.removeAllPlayers();
            discard();
            return;
        }
        ShardDefinition.Boss b = def.boss();
        if (!enraged() && getHealth() <= getMaxHealth() * b.enrageAt()) {
            enrage(level, def);
        }
        if (hasHome() && getHomePosition().distSqr(blockPosition()) > 24 * 24) {
            BlockPos h = getHomePosition();
            teleportTo(h.getX() + 0.5, h.getY(), h.getZ() + 0.5);
            setTarget(null);
        }
        LivingEntity target = getTarget();
        if (b.ability() != null) {
            tickAbility(level, def, target);
        }
        if (windup > 0) {
            getNavigation().stop();
            level.sendParticles(ParticleTypes.CRIT, getX(), getY() + 0.2, getZ(), 8, b.slamRadius() / 2, 0.1, b.slamRadius() / 2, 0.05);
            if (--windup == 0) {
                slam(level, b);
            }
        } else if (target != null && b.slamInterval() > 0 && --slamTimer <= 0 && distanceTo(target) < b.slamRadius() + 2) {
            windup = SLAM_WINDUP;
            slamTimer = (int) ((enraged() ? b.slamInterval() / 2 : b.slamInterval()) * Math.max(0.6, 1 - colors * 0.025));
            triggerAnim("action", "slam");
            playSound(SoundEvents.RAVAGER_ROAR, 1.2f, 1.1f);
        }
    }

    private void tickAbility(ServerLevel level, ShardDefinition def, LivingEntity target) {
        ShardDefinition.Boss b = def.boss();
        ShardDefinition.Ability a = b.ability();
        var dust = new net.minecraft.core.particles.DustParticleOptions(def.color().rgb, 2.0f);
        if (strikeTimer > 0) {
            level.sendParticles(dust, strikeAt.x, strikeAt.y + 0.2, strikeAt.z, 10, a.radius() / 2, 0.1, a.radius() / 2, 0);
            if (--strikeTimer == 0) {
                level.sendParticles(dust, strikeAt.x, strikeAt.y + 1, strikeAt.z, 60, a.radius() / 2, 1, a.radius() / 2, 0);
                playSound(SoundEvents.EVOKER_CAST_SPELL, 1.2f, 0.8f);
                hurtAround(level, def, strikeAt, a.radius(), a.power());
            }
            return;
        }
        if (target == null || !target.isAlive() || windup > 0 || distanceTo(target) > 20 || --abilityTimer > 0) {
            return;
        }
        abilityTimer = (int) (a.interval() * (enraged() ? 0.7 : 1) * Math.max(0.6, 1 - colors * 0.025));
        level.sendParticles(dust, getX(), getY() + getBbHeight() / 2, getZ(), 30, 0.8, 1, 0.8, 0);
        triggerAnim("action", "slam");
        var to = target.position().subtract(position());
        switch (a.kind()) {
            case LEAP -> {
                var dir = new net.minecraft.world.phys.Vec3(to.x, 0, to.z).normalize();
                setDeltaMovement(dir.x * 1.1, 0.7, dir.z * 1.1);
                playSound(SoundEvents.RAVAGER_ROAR, 1.0f, 1.4f);
                strikeAt = target.position();
                strikeTimer = 15;
            }
            case BLINK -> {
                var look = target.getLookAngle();
                randomTeleport(target.getX() - look.x * 2, target.getY(), target.getZ() - look.z * 2, true);
                playSound(SoundEvents.ENDERMAN_TELEPORT, 1.0f, 0.8f);
                hurtAround(level, def, position(), a.radius(), a.power());
            }
            case PULL -> {
                for (Player p : players(level, position(), a.radius())) {
                    var pull = position().subtract(p.position()).normalize().scale(1.0);
                    p.setDeltaMovement(pull.x, 0.4, pull.z);
                    p.hurtMarked = true;
                }
                playSound(SoundEvents.EVOKER_PREPARE_SUMMON, 1.0f, 0.7f);
                strikeAt = position();
                strikeTimer = 20;
            }
            case NOVA -> {
                strikeAt = position();
                strikeTimer = 20;
                playSound(SoundEvents.EVOKER_PREPARE_ATTACK, 1.0f, 0.8f);
            }
            case STRIKE -> {
                strikeAt = target.position();
                strikeTimer = 25;
                playSound(SoundEvents.EVOKER_PREPARE_ATTACK, 1.0f, 1.2f);
            }
            case HEAL -> {
                if (getHealth() >= getMaxHealth()) {
                    abilityTimer = 40;
                    break;
                }
                heal((float) (getMaxHealth() * a.power()));
                level.sendParticles(ParticleTypes.HEART, getX(), getY() + getBbHeight(), getZ(), 8, 0.8, 0.4, 0.8, 0);
                playSound(SoundEvents.EVOKER_CAST_SPELL, 1.0f, 1.3f);
            }
            case SUMMON -> {
                if (b.minion() != null && level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class, getBoundingBox().inflate(20)).size() < 12) {
                    for (int i = 0; i < (int) a.power() + colors / 5; i++) {
                        var m = DungeonManager.spawnMob(level, def, b.minion(), blockPosition());
                        if (m != null) {
                            m.setTarget(target);
                        }
                    }
                    playSound(SoundEvents.EVOKER_PREPARE_SUMMON, 1.0f, 1.0f);
                }
            }
            case VOLLEY -> {
                for (Player p : players(level, position(), a.radius())) {
                    if (!hasLineOfSight(p)) {
                        continue;
                    }
                    var d = p.position().subtract(position());
                    for (int i = 1; i < 10; i++) {
                        var at = position().add(d.scale(i / 10.0));
                        level.sendParticles(dust, at.x, at.y + 1.2, at.z, 3, 0.1, 0.1, 0.1, 0);
                    }
                    hit(level, def, p, a.power());
                }
                playSound(SoundEvents.BLAZE_SHOOT, 1.0f, 1.0f);
            }
        }
    }

    private static java.util.List<Player> players(ServerLevel level, net.minecraft.world.phys.Vec3 at, double r) {
        return level.getEntitiesOfClass(Player.class, new net.minecraft.world.phys.AABB(at, at).inflate(r, 3, r),
                p -> !p.isCreative() && !p.isSpectator() && p.position().distanceTo(at) <= r + 0.5);
    }

    private void hurtAround(ServerLevel level, ShardDefinition def, net.minecraft.world.phys.Vec3 at, double r, double power) {
        for (Player p : players(level, at, r)) {
            hit(level, def, p, power);
        }
    }

    private void hit(ServerLevel level, ShardDefinition def, Player p, double power) {
        if (p.hurtServer(level, damageSources().mobAttack(this), (float) (power * damageFactor(def.boss())))) {
            effect(def, p);
        }
    }

    private void effect(ShardDefinition def, LivingEntity l) {
        if (def.boss().onHitEffect() != null) {
            BuiltInRegistries.MOB_EFFECT.get(def.boss().onHitEffect())
                    .ifPresent(e -> l.addEffect(new MobEffectInstance(e, 80 + colors * 10, colors >= 8 ? 1 : 0), this));
        }
    }

    private void enrage(ServerLevel level, ShardDefinition def) {
        ShardDefinition.Boss b = def.boss();
        entityData.set(ENRAGED, true);
        set(Attributes.MOVEMENT_SPEED, b.speed() * 1.25);
        set(Attributes.ATTACK_DAMAGE, b.damage() * damageFactor(b) * 1.2);
        playSound(SoundEvents.RAVAGER_ROAR, 1.5f, 0.8f);
        level.sendParticles(ParticleTypes.ANGRY_VILLAGER, getX(), getY() + getBbHeight(), getZ(), 10, 0.8, 0.4, 0.8, 0);
        if (b.minion() != null) {
            for (int i = 0; i < b.minions() + colors / 4; i++) {
                var m = DungeonManager.spawnMob(level, def, b.minion(), blockPosition());
                if (m != null) {
                    m.setTarget(getTarget());
                }
            }
        }
    }

    private void slam(ServerLevel level, ShardDefinition.Boss b) {
        double r = b.slamRadius();
        level.sendParticles(ParticleTypes.EXPLOSION, getX(), getY() + 0.3, getZ(), 12, r / 2, 0.2, r / 2, 0);
        playSound(SoundEvents.GENERIC_EXPLODE.value(), 1.0f, 0.7f);
        float dmg = (float) (b.slamDamage() * damageFactor(b));
        for (Player p : level.getEntitiesOfClass(Player.class, getBoundingBox().inflate(r, 2, r))) {
            if (p.isCreative() || p.isSpectator() || distanceTo(p) > r + getBbWidth() / 2) {
                continue;
            }
            if (p.hurtServer(level, damageSources().mobAttack(this), dmg)) {
                p.knockback(1.0, getX() - p.getX(), getZ() - p.getZ());
                p.hurtMarked = true;
            }
        }
    }

    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        triggerAnim("action", "attack");
        boolean hit = super.doHurtTarget(level, target);
        ShardDefinition def = definition();
        if (hit && def != null && target instanceof LivingEntity l) {
            effect(def, l);
        }
        return hit;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (dead && !defeated && level() instanceof ServerLevel level && shard != null) {
            defeated = true;
            ShardDefinition def = definition();
            if (def != null && finalBoss()) {
                fr.terresbrisees.completion.CompletionManager.onBossDefeated(level, this, def);
            } else if (def != null && optional()) {
                fr.terresbrisees.activity.ActivityManager.onBossDefeated(level, this, def);
            } else if (def != null) {
                DungeonManager.onBossDefeated(level, this, def);
            }
        }
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bar.removePlayer(player);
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
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        if (shard != null) {
            out.putString("Shard", shard.toString());
        }
        out.putInt("Colors", colors);
        out.putBoolean("Enraged", enraged());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        String id = in.getStringOr("Shard", "");
        shard = id.isEmpty() ? null : Identifier.tryParse(id);
        colors = in.getIntOr("Colors", 0);
        entityData.set(ENRAGED, in.getBooleanOr("Enraged", false));
        ShardDefinition def = definition();
        if (def != null) {
            entityData.set(MODEL, def.boss().model().toString());
            entityData.set(TEXTURE, def.boss().texture().toString());
            updateBar(def);
        }
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar registrar) {
        registrar.add(new AnimationController<ShardBoss>("move", 5, t -> t.setAndContinue(t.isMoving() ? WALK : IDLE)));
        registrar.add(new AnimationController<ShardBoss>("action", 2, t -> com.geckolib.animation.object.PlayState.STOP)
                .triggerableAnim("attack", ATTACK)
                .triggerableAnim("slam", SLAM));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }
}
