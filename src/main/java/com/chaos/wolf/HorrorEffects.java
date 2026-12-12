package com.chaos.wolf;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.LightningEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.particle.DustParticleEffect;
import net.minecraft.particle.ParticleTypes;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class HorrorEffects {
    private static final int GHOST_LIFE = 200;
    private static final int RING_COUNT = 2;
    private static final int GHOSTS_PER_RING = 8;

    private static final DustParticleEffect GHOST_GLOW = new DustParticleEffect(0xBFE8FF, 1.4f);
    private static final DustParticleEffect GHOST_DARK = new DustParticleEffect(0x202030, 1.8f);

    private static final List<Haunt> HAUNTS = new ArrayList<>();

    private static final class Haunt {
        final ServerWorld world;
        final double x, y, z;
        int tick = 0;

        Haunt(ServerWorld world, double x, double y, double z) {
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    private HorrorEffects() {}

    // Mob marne par call karo: storm, thunder, bijli, aur ghosts
    public static void start(ServerWorld sw, double x, double y, double z) {
        // clearDuration 0, rainDuration 6000 ticks, raining true, thundering true
        sw.setWeather(0, 6000, true, true);

        sw.playSound(null, x, y, z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.WEATHER, 3f, 0.7f);

        LightningEntity bolt = EntityType.LIGHTNING_BOLT.create(sw, SpawnReason.TRIGGERED);
        if (bolt != null) {
            bolt.refreshPositionAfterTeleport(x + 4, y, z + 4);
            sw.spawnEntity(bolt);
        }

        HAUNTS.add(new Haunt(sw, x, y, z));
    }

    // Har server tick par call karo
    public static void tick() {
        Iterator<Haunt> it = HAUNTS.iterator();
        while (it.hasNext()) {
            Haunt h = it.next();
            h.tick++;

            if (h.tick >= GHOST_LIFE) {
                it.remove();
                continue;
            }

            // Aakhri 40 ticks mein fade out
            double strength = h.tick > GHOST_LIFE - 40 ? (GHOST_LIFE - h.tick) / 40.0 : 1.0;
            int amount = Math.max(1, (int) Math.round(3 * strength));

            for (int ring = 0; ring < RING_COUNT; ring++) {
                double radius = 3.5 + ring * 2.0 + Math.sin(h.tick * 0.05 + ring) * 0.5;
                double dir = (ring % 2 == 0) ? 1.0 : -1.0;
                double spin = h.tick * 0.08 * dir;

                for (int i = 0; i < GHOSTS_PER_RING; i++) {
                    double a = spin + i * (Math.PI * 2 / GHOSTS_PER_RING);
                    double gx = h.x + Math.cos(a) * radius;
                    double gz = h.z + Math.sin(a) * radius;
                    double gy = h.y + 1.0 + Math.sin(h.tick * 0.1 + i) * 0.4;

                    h.world.spawnParticles(ParticleTypes.SOUL, gx, gy, gz, amount, 0.15, 0.3, 0.15, 0.01);
                    h.world.spawnParticles(GHOST_GLOW, gx, gy + 0.3, gz, amount, 0.1, 0.2, 0.1, 0.0);
                    h.world.spawnParticles(GHOST_DARK, gx, gy - 0.2, gz, amount, 0.2, 0.4, 0.2, 0.0);
                }
            }

            if (h.tick % 40 == 0) {
                h.world.playSound(null, h.x, h.y, h.z, SoundEvents.ENTITY_GHAST_AMBIENT, SoundCategory.HOSTILE, 0.8f, 0.5f);
            }
            if (h.tick % 60 == 30) {
                h.world.playSound(null, h.x, h.y, h.z, SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER, SoundCategory.WEATHER, 1.5f, 1.2f);
            }
        }
    }
}
