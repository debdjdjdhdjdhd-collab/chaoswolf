package com.chaos.wolf;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.passive.WolfEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.ActionResult;
import net.minecraft.util.math.Box;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

public class WolfExecutioner implements ModInitializer {
    private static final Random RNG = new Random();

    private static final int RIP_TICKS = 200;
    private static final int AFTER_TICKS = 50;

    private static final DustParticleEffect BLOOD_BIG = new DustParticleEffect(0x8B0000, 1.6f);
    private static final DustParticleEffect BLOOD_MID = new DustParticleEffect(0xB00000, 1.2f);
    private static final DustParticleEffect BLOOD_DRIP = new DustParticleEffect(0xFF1010, 0.9f);

    private static final Object[][] PARTS = {
        {Items.ROTTEN_FLESH, "Torn Arm"},
        {Items.ROTTEN_FLESH, "Torn Leg"},
        {Items.ROTTEN_FLESH, "Torn Arm"},
        {Items.BONE, "Rib Bone"},
        {Items.BONE, "Spine"},
        {Items.SPIDER_EYE, "Eyeball"},
        {Items.BEEF, "Raw Chunk"}
    };

    private static class Execution {
        final LivingEntity victim;
        final List<WolfEntity> wolves;
        int tick = 0;
        boolean killed = false;
        boolean arrived = false;
        int approach = 0;
        WolfEntity lead = null;
        double vx, vy, vz;
        float yaw;
        Map<WolfEntity, double[]> anchors = new HashMap<>();
        double cx, cy, cz;
        Execution(LivingEntity v, List<WolfEntity> w) {
            victim = v;
            wolves = w;
            cx = v.getX();
            cy = v.getY();
            cz = v.getZ();
        }
    }

    private static final List<Execution> RUNNING = new ArrayList<>();
    private static final Set<UUID> BUSY = new HashSet<>();

    @Override
    public void onInitialize() {
        AttackEntityCallback.EVENT.register((player, world, hand, target, hit) -> {
            if (world.isClient() || !(world instanceof ServerWorld sw)) return ActionResult.PASS;
            if (!(target instanceof LivingEntity victim)) return ActionResult.PASS;
            if (victim instanceof PlayerEntity) return ActionResult.PASS;
            if (victim instanceof TameableEntity t && t.isTamed()) return ActionResult.PASS;

            if (BUSY.contains(victim.getUuid())) return ActionResult.FAIL;

            List<WolfEntity> wolves = sw.getEntitiesByClass(WolfEntity.class,
                new Box(player.getBlockPos()).expand(25),
                w -> w.isTamed() && w.isOwner(player));
            if (wolves.isEmpty()) return ActionResult.PASS;

            BUSY.add(victim.getUuid());
            RUNNING.add(new Execution(victim, wolves));
            if (victim instanceof MobEntity mob) mob.setAiDisabled(true);
            sw.playSound(null, victim.getBlockPos(), SoundEvents.ENTITY_RAVAGER_ROAR, SoundCategory.NEUTRAL, 1.5f, 1.4f);
            player.sendMessage(Text.literal("§c🐺 WOLF ATTACK!"), true);
            return ActionResult.FAIL;
        });

        ServerTickEvents.END_SERVER_TICK.register(server -> {
            HorrorEffects.tick();

            Iterator<Execution> it = RUNNING.iterator();
            while (it.hasNext()) {
                Execution ex = it.next();
                boolean keep;
                try {
                    keep = step(ex);
                } catch (Exception e) {
                    keep = false;
                }
                if (!keep) {
                    if (ex.victim.isAlive()) {
                        if (ex.victim.hasVehicle()) ex.victim.stopRiding();
                        ex.victim.setInvulnerable(false);
                        ex.victim.setNoGravity(false);
                        ex.victim.setFrozenTicks(0);
                    }
                    for (WolfEntity w : ex.wolves) {
                        if (w.isAlive()) w.stopAnger();
                    }
                    BUSY.remove(ex.victim.getUuid());
                    it.remove();
                }
            }
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            if (!(entity.getEntityWorld() instanceof ServerWorld sw)) return;
            if (entity instanceof PlayerEntity) return;
            if (!(source.getAttacker() instanceof WolfEntity wolf) || !wolf.isTamed()) return;

            bloodBurst(sw, entity, 600);
            sw.spawnParticles(ParticleTypes.DAMAGE_INDICATOR, entity.getX(), entity.getY() + 1, entity.getZ(), 20, 0.5, 0.5, 0.5, 0.1);
            sw.playSound(null, entity.getBlockPos(), SoundEvents.ENTITY_RAVAGER_ROAR, SoundCategory.NEUTRAL, 1f, 1.2f);
            sw.playSound(null, entity.getBlockPos(), SoundEvents.ENTITY_PLAYER_ATTACK_CRIT, SoundCategory.NEUTRAL, 2f, 0.5f);

            int count = 8 + RNG.nextInt(4);
            for (int i = 0; i < count; i++) {
                Object[] p = PARTS[RNG.nextInt(PARTS.length)];
                spawnGib(sw, entity, (Item) p[0], entity.getName().getString() + " " + p[1], 0.8);
            }
            entity.dropStack(sw, headFor(entity));
            HorrorEffects.start(sw, entity.getX(), entity.getY(), entity.getZ());
        });
    }

    private static boolean step(Execution ex) {
        if (!(ex.victim.getEntityWorld() instanceof ServerWorld sw)) return false;
        LivingEntity v = ex.victim;
        ex.tick++;

        if (!ex.killed) {
            if (!v.isAlive()) return false;
            ex.cx = v.getX();
            ex.cy = v.getY();
            ex.cz = v.getZ();

            if (!ex.arrived) {
                ex.approach++;
                boolean allClose = true;
                for (WolfEntity w : ex.wolves) {
                    if (!w.isAlive()) continue;
                    if (ex.approach == 1) {
                        w.addStatusEffect(new StatusEffectInstance(StatusEffects.SPEED, 80, 2));
                    }
                    if (ex.approach % 10 == 1) w.setAngerDuration(60L);
                    w.getNavigation().startMovingTo(v, 1.6);
                    w.lookAtEntity(v, 60f, 60f);
                    if (w.distanceTo(v) > 1.8f) allClose = false;
                }
                if (allClose || ex.approach > 70) {
                    WolfEntity lead = null;
                    float best = Float.MAX_VALUE;
                    for (WolfEntity w : ex.wolves) {
                        if (w.isAlive() && w.distanceTo(v) < best) {
                            best = w.distanceTo(v);
                            lead = w;
                        }
                    }
                    if (lead == null) return false;
                    ex.lead = lead;
                    double lx = lead.getX(), ly = lead.getY(), lz = lead.getZ();
                    ex.yaw = (float) Math.toDegrees(Math.atan2(-(v.getX() - lx), v.getZ() - lz));
                    double rad = Math.toRadians(ex.yaw);
                    ex.vx = lx - Math.sin(rad) * 0.7;
                    ex.vy = ly + 0.6;
                    ex.vz = lz + Math.cos(rad) * 0.7;
                    ex.anchors.put(lead, new double[]{lx, ly, lz, ex.yaw});

                    int k = 0;
                    for (WolfEntity w : ex.wolves) {
                        if (w == lead || !w.isAlive()) continue;
                        double a = Math.toRadians(ex.yaw + (k % 2 == 0 ? 120 : -120) + (k / 2) * 40);
                        double ax = ex.vx + Math.sin(a) * -1.5;
                        double az = ex.vz + Math.cos(a) * 1.5;
                        float wy = (float) Math.toDegrees(Math.atan2(-(ex.vx - ax), ex.vz - az));
                        ex.anchors.put(w, new double[]{ax, ly, az, wy});
                        k++;
                    }
                    ex.arrived = true;
                    ex.tick = 0;
                    sw.playSound(null, v.getBlockPos(), SoundEvents.ENTITY_RAVAGER_ROAR, SoundCategory.NEUTRAL, 1.5f, 0.8f);
                }
                return true;
            }

            for (Map.Entry<WolfEntity, double[]> en : ex.anchors.entrySet()) {
                WolfEntity w = en.getKey();
                if (!w.isAlive()) continue;
                double[] an = en.getValue();
                double shake = 0;
                w.refreshPositionAndAngles(an[0] + shake, an[1], an[2], (float) an[3], 0f);
                w.setBodyYaw((float) an[3]);
                w.setHeadYaw((float) an[3]);
                w.setVelocity(0, 0, 0);
                w.getNavigation().stop();
                if (ex.tick % 10 == 1) w.setAngerDuration(60L);
            }

            double hx = ex.vx;
            double hy = ex.vy;
            double hz = ex.vz;
            double yawRad = Math.toRadians(ex.yaw);

            if (ex.lead != null && ex.lead.isAlive() && !v.hasVehicle()) {
                v.startRiding(ex.lead, true, true);
            }
            v.setInvulnerable(true);
            v.setFrozenTicks(200);

            double mx = ex.lead != null ? ex.lead.getX() - Math.sin(yawRad) * 0.6 : hx;
            double my = ex.lead != null ? ex.lead.getY() + 1.1 : hy + 1.0;
            double mz = ex.lead != null ? ex.lead.getZ() + Math.cos(yawRad) * 0.6 : hz;

            sw.spawnParticles(BLOOD_BIG, mx, my, mz, 14 + ex.tick / 8, 0.12, 0.12, 0.12, 0.12);
            if (ex.tick % 2 == 0) {
                sw.spawnParticles(BLOOD_DRIP, mx, my - 0.2, mz, 8, 0.1, 0.1, 0.1, 0.05);
            }
            if (ex.tick % 3 == 0) {
                sw.spawnParticles(BLOOD_MID, hx, hy + 0.9, hz, 18, 0.45, 0.5, 0.45, 0.05);
            }

            if (ex.tick % 5 == 0) {
                sw.sendEntityStatus(v, (byte) 2);
                sw.playSound(null, v.getBlockPos(), SoundEvents.ENTITY_PLAYER_ATTACK_CRIT, SoundCategory.NEUTRAL, 1.5f, 0.6f);
            }

            if (ex.tick >= 30 && ex.tick % 20 == 0 && ex.tick < RIP_TICKS - 10) {
                bloodBurst(sw, v, 120 + ex.tick);
                sw.playSound(null, v.getBlockPos(), SoundEvents.ENTITY_RAVAGER_ROAR, SoundCategory.NEUTRAL, 1f, 0.6f + RNG.nextFloat() * 0.4f);
                int k = RNG.nextInt(4);
                if (k == 0) spawnGib(sw, v, Items.ROTTEN_FLESH, v.getName().getString() + " Stomach", 0.5);
                else if (k == 1) spawnGib(sw, v, Items.STRING, v.getName().getString() + " Intestines", 0.5);
                else if (k == 2) spawnGib(sw, v, Items.BEEF, v.getName().getString() + " Liver", 0.5);
                else spawnGib(sw, v, Items.BONE, v.getName().getString() + " Rib Bone", 0.5);
            }

            if (ex.tick >= RIP_TICKS) {
                WolfEntity killer = null;
                for (WolfEntity w : ex.wolves) {
                    if (w.isAlive()) {
                        killer = w;
                        break;
                    }
                }
                if (killer == null) return false;
                if (v.hasVehicle()) v.stopRiding();
                v.setInvulnerable(false);
                v.setNoGravity(false);
                v.setFrozenTicks(0);
                v.damage(sw, sw.getDamageSources().mobAttack(killer), 100000f);
                ex.killed = true;
                ex.tick = 0;
            }
            return true;
        }

        sw.spawnParticles(BLOOD_MID, ex.cx, ex.cy + 0.15, ex.cz, 6, 0.6, 0.05, 0.6, 0.02);
        return ex.tick < AFTER_TICKS;
    }

    private static void bloodBurst(ServerWorld sw, LivingEntity e, int count) {
        sw.spawnParticles(BLOOD_BIG, e.getX(), e.getY() + e.getHeight() / 2, e.getZ(), count, 0.45, 0.5, 0.45, 0.2);
        sw.spawnParticles(BLOOD_MID, e.getX(), e.getY() + e.getHeight() / 2, e.getZ(), count / 2, 0.6, 0.6, 0.6, 0.15);
    }

    private static void spawnGib(ServerWorld sw, LivingEntity e, Item item, String name, double power) {
        ItemStack part = new ItemStack(item);
        part.set(DataComponentTypes.CUSTOM_NAME, Text.literal("§4" + name));
        ItemEntity ie = new ItemEntity(sw, e.getX(), e.getY() + e.getHeight() * 0.6, e.getZ(), part,
            (RNG.nextDouble() - 0.5) * power, 0.35 + RNG.nextDouble() * 0.35, (RNG.nextDouble() - 0.5) * power);
        ie.setPickupDelay(40);
        sw.spawnEntity(ie);
    }

    private static ItemStack headFor(LivingEntity e) {
        EntityType<?> t = e.getType();
        Item head = null;
        if (t == EntityType.ZOMBIE) head = Items.ZOMBIE_HEAD;
        else if (t == EntityType.SKELETON) head = Items.SKELETON_SKULL;
        else if (t == EntityType.CREEPER) head = Items.CREEPER_HEAD;
        else if (t == EntityType.WITHER_SKELETON) head = Items.WITHER_SKELETON_SKULL;
        else if (t == EntityType.PIGLIN) head = Items.PIGLIN_HEAD;
        else if (t == EntityType.ENDER_DRAGON) head = Items.DRAGON_HEAD;
        if (head != null) return new ItemStack(head);

        ItemStack trophy = new ItemStack(Items.PLAYER_HEAD);
        trophy.set(DataComponentTypes.CUSTOM_NAME,
            Text.literal("§c" + e.getName().getString() + " Head §7(Wolf Trophy)"));
        return trophy;
    }
}
