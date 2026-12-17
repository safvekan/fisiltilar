package com.fisiltilar;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public class Director {
    private static final Random RNG = new Random();

    private static class State {
        float sanity = 100f;
        long lastScare = -100000;
        long lastAmbient = 0;
        Mob silhouette;
        long silhouetteUntil;
    }

    private static final Map<UUID, State> STATES = new HashMap<>();
    private static final List<Object[]> TO_REMOVE = new ArrayList<>();

    private static State st(ServerPlayer p) { return STATES.computeIfAbsent(p.getUUID(), k -> new State()); }
    public static void forget(ServerPlayer p) { STATES.remove(p.getUUID()); }
    public static void setSanity(ServerPlayer p, float v) { st(p).sanity = v; }

    public static void tick(MinecraftServer server) {
        long now = server.getTickCount();

        TO_REMOVE.removeIf(o -> {
            if (now >= (long) o[1]) { ((Mob) o[0]).discard(); return true; }
            return false;
        });

        if (now % 20 != 0) return;

        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            if (p.isCreative() || p.isSpectator()) continue;
            State s = st(p);
            updateSanity(p, s);
            runStages(p, s, now);
        }
    }

    private static void updateSanity(ServerPlayer p, State s) {
        ServerLevel lvl = (ServerLevel) p.level();
        int light = lvl.getMaxLocalRawBrightness(p.blockPosition());
        boolean underground = !lvl.canSeeSky(p.blockPosition()) && p.getY() < 50;
        boolean night = lvl.isDarkOutside();
        boolean alone = lvl.players().stream().noneMatch(o -> o != p && o.distanceToSqr(p) < 32 * 32);

        float delta = 0;
        if (light < 4) delta -= 0.35f;
        if (underground) delta -= 0.15f;
        if (night && !underground) delta -= 0.10f;
        if (alone) delta -= 0.05f;

        if (light >= 10) delta += 0.20f;
        if (!alone) delta += 0.25f;
        if (p.isSleeping()) delta += 1.0f;

        s.sanity = Math.max(0f, Math.min(100f, s.sanity + delta));
    }

    private static void runStages(ServerPlayer p, State s, long now) {
        float sanity = s.sanity;
        ServerLevel lvl = (ServerLevel) p.level();

        if (sanity < 85) {
            double chance = 0.02 + (85 - sanity) / 85.0 * 0.10;
            if (RNG.nextDouble() < chance && now - s.lastAmbient > 100) {
                s.lastAmbient = now;
                playBehind(p, HorrorSounds.AMBIENT[RNG.nextInt(HorrorSounds.AMBIENT.length)]);
            }
        }

        if (sanity < 40 && now % 100 == 0) playAt(p, HorrorSounds.HEARTBEAT, p.position(), 0.8f, 1.0f);

        if (sanity < 60 && s.silhouette == null && RNG.nextDouble() < 0.02 && lvl.isDarkOutside()) {
            spawnSilhouette(p);
        }
        checkSilhouette(p, s, now);

        boolean dark = lvl.getMaxLocalRawBrightness(p.blockPosition()) < 6;
        if (sanity < 30 && dark && now - s.lastScare > 20 * 60 * 3 && RNG.nextDouble() < 0.03) {
            jumpscare(p);
        }
    }

    private static void sendSound(ServerPlayer p, SoundEvent ev, Vec3 pos, float vol, float pitch) {
        Holder<SoundEvent> h = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(ev);
        p.connection.send(new ClientboundSoundPacket(h, SoundSource.HOSTILE, pos.x, pos.y, pos.z, vol, pitch, RNG.nextLong()));
    }

    private static void playAt(ServerPlayer p, SoundEvent ev, Vec3 pos, float vol, float pitch) {
        sendSound(p, ev, pos, vol, pitch);
    }

    private static void playBehind(ServerPlayer p, SoundEvent ev) {
        Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
        double dist = 5 + RNG.nextDouble() * 7;
        double side = (RNG.nextDouble() - 0.5) * 6;
        Vec3 right = new Vec3(-look.z, 0, look.x);
        Vec3 pos = p.position().subtract(look.scale(dist)).add(right.scale(side));
        sendSound(p, ev, pos, 1.0f, 0.9f + RNG.nextFloat() * 0.2f);
    }

    public static void spawnSilhouette(ServerPlayer p) {
        State s = st(p);
        if (s.silhouette != null) s.silhouette.discard();
        ServerLevel lvl = (ServerLevel) p.level();
        Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
        double angle = (RNG.nextDouble() - 0.5) * Math.toRadians(70);
        double c = Math.cos(angle), sn = Math.sin(angle);
        Vec3 dir = new Vec3(look.x * c -
