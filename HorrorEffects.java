package com.chaos.wolf;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.mob.VexEntity;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class HorrorEffects {
    private static final int GHOST_LIFE = 200;
    private static final int GHOST_COUNT = 6;
    private static final double RING_RADIUS = 3.5;
    private static final double PLAYER_RANGE_SQ = 40.0 * 40.0;

    private static final DustParticleEffect GHOST_GLOW = new DustParticleEffect(0xBFE8FF, 1.4f);

    private static final List<Haunt> HAUNTS = new ArrayList<>();

    private static final class Haunt {
        final ServerWorld world;
        final double x, y, z;
        final List<VexEntity> ghosts = new ArrayList<>();
        int tick = 0;

        Haunt(ServerWorld world, double x, double y, double z) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    private HorrorEffects() {}

    // Mob marne par call karo: andhera, awaaz, aur ghost mobs
    public static void start(ServerWorld sw, double x, double y, double z) {
        for (ServerPlayerEntity p : sw.getPlayers()) {
            if (p.squaredDistanceTo(x, y, z) <= PLAYER_RANGE_SQ) {
                p.addStatusEffect(new StatusEffectInstance(StatusEffects.DARKNESS, 200, 0));
            }
        }

        sw.playSound(null, x, y, z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.WEATHER, 2f, 0.6f);

        Haunt h = new Haunt(sw, x, y, z);
        for (int i = 0; i < GHOST_COUNT; i++) {
            VexEntity ghost = EntityType.VEX.create(sw, SpawnReason.TRIGGERED);
            if (ghost == null) continue;
            ghost.setAiDisabled(true);
            ghost.setNoGravity(true);
            ghost.setInvulnerable(true);
            ghost.setSilent(true);
            double a = i * (Math.PI * 2 / GHOST_COUNT);
            ghost.refreshPositionAndAngles(x + Math.cos(a) * RING_RADIUS, y + 1.0, z + Math.sin(a) * RING_RADIUS,
                (float) Math.toDegrees(a), 0f);
            sw.spawnEntity(ghost);
            h.ghosts.add(ghost);
        }
        HAUNTS.add(h);
    }

    // Har server tick par call karo
    public static void tick() {
        Iterator<Haunt> it = HAUNTS.iterator();
        while (it.hasNext()) {
            Haunt h = it.next();
            h.tick++;

            if (h.tick >= GHOST_LIFE) {
                for (VexEntity g : h.ghosts) {
                    if (g.isAlive()) {
                        h.world.spawnParticles(ParticleTypes.SOUL, g.getX(), g.getY(), g.getZ(), 15, 0.3, 0.4, 0.3, 0.02);
                        g.discard();
                    }
                }
                it.remove();
                continue;
            }

            double spin = h.tick * 0.06;
            double bob = Math.sin(h.tick * 0.1);
            for (int i = 0; i < h.ghosts.size(); i++) {
                VexEntity g = h.ghosts.get(i);
                if (!g.isAlive()) continue;
                double a = spin + i * (Math.PI * 2 / GHOST_COUNT);
                double gx = h.x + Math.cos(a) * RING_RADIUS;
                double gz = h.z + Math.sin(a) * RING_RADIUS;
                double gy = h.y + 1.0 + bob * 0.4;
                g.refreshPositionAndAngles(gx, gy, gz, (float) Math.toDegrees(-a) - 90f, 0f);
                g.setVelocity(0, 0, 0);
                h.world.spawnParticles(GHOST_GLOW, gx, gy + 0.3, gz, 2, 0.1, 0.2, 0.1, 0.0);
            }

            if (h.tick % 40 == 0) {
                h.world.playSound(null, h.x, h.y, h.z, SoundEvents.ENTITY_GHAST_AMBIENT, SoundCategory.HOSTILE, 0.8f, 0.5f);
            }
        }
    }
}
