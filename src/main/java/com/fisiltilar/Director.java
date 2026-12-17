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

/** Akil sagligi + "yonetmen" (gerilimi ayarlayan sistem). */
public class Director {
    private static final Random RNG = new Random();

    private static class State {
        float sanity = 100f;
        long lastScare = -100000;      // son jumpscare tick'i
        long lastAmbient = 0;
        Mob silhouette;
        long silhouetteUntil;
    }

    private static final Map<UUID, State> STATES = new HashMap<>();
    /** (varlik, silinecegi tick) */
    private static final List<Object[]> TO_REMOVE = new ArrayList<>();

    private static State st(ServerPlayer p) { return STATES.computeIfAbsent(p.getUUID(), k -> new State()); }
    public static void forget(ServerPlayer p) { STATES.remove(p.getUUID()); }
    public static void setSanity(ServerPlayer p, float v) { st(p).sanity = v; }

    public static void tick(MinecraftServer server) {
        long now = server.getTickCount();

        // zamani gelen jumpscare varliklarini sil
        TO_REMOVE.removeIf(o -> {
            if (now >= (long) o[1]) { ((Mob) o[0]).discard(); return true; }
            return false;
        });

        if (now % 20 != 0) return; // saniyede bir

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

        // Asama 1+: sahte sesler (akil sagligi dustukce siklasir)
        if (sanity < 85) {
            double chance = 0.02 + (85 - sanity) / 85.0 * 0.10; // saniyede %2 -> %12
            if (RNG.nextDouble() < chance && now - s.lastAmbient > 100) {
                s.lastAmbient = now;
                playBehind(p, HorrorSounds.AMBIENT[RNG.nextInt(HorrorSounds.AMBIENT.length)]);
            }
        }

        // Kalp atisi: dusuk akil sagliginda surekli
        if (sanity < 40 && now % 100 == 0) playAt(p, HorrorSounds.HEARTBEAT, p.position(), 0.8f, 1.0f);

        // Asama 2: silüet
        if (sanity < 60 && s.silhouette == null && RNG.nextDouble() < 0.02 && lvl.isDarkOutside()) {
            spawnSilhouette(p);
        }
        checkSilhouette(p, s, now);

        // Asama 3+: jumpscare (min 3 dk arayla, karanlikta)
        boolean dark = lvl.getMaxLocalRawBrightness(p.blockPosition()) < 6;
        if (sanity < 30 && dark && now - s.lastScare > 20 * 60 * 3 && RNG.nextDouble() < 0.03) {
            jumpscare(p);
        }
    }

    // ---------- sesler ----------

    private static void sendSound(ServerPlayer p, SoundEvent ev, Vec3 pos, float vol, float pitch) {
        Holder<SoundEvent> h = BuiltInRegistries.SOUND_EVENT.wrapAsHolder(ev);
        // yalnizca bu oyuncuya gider, baskasi duymaz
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

    // ---------- silüet ----------

    public static void spawnSilhouette(ServerPlayer p) {
        State s = st(p);
        if (s.silhouette != null) s.silhouette.discard();
        ServerLevel lvl = (ServerLevel) p.level();
        Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
        double angle = (RNG.nextDouble() - 0.5) * Math.toRadians(70);
        double c = Math.cos(angle), sn = Math.sin(angle);
        Vec3 dir = new Vec3(look.x * c - look.z * sn, 0, look.x * sn + look.z * c);
        double dist = 26 + RNG.nextDouble() * 8;
        double x = p.getX() + dir.x * dist, z = p.getZ() + dir.z * dist;
        int y = lvl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) x, (int) z);
        Mob m = makeFigure(lvl, x, y, z, p);
        if (m == null) return;
        s.silhouette = m;
        s.silhouetteUntil = lvl.getServer().getTickCount() + 20 * 25;
    }

    private static void checkSilhouette(ServerPlayer p, State s, long now) {
        Mob m = s.silhouette;
        if (m == null) return;
        if (!m.isAlive()) { s.silhouette = null; return; }
        Vec3 to = m.position().subtract(p.getEyePosition());
        double dist = to.length();
        boolean looking = p.getLookAngle().dot(to.normalize()) > 0.92;
        // yaklasirsan veya uzun sure bakarsan "kaybolur"
        if (dist < 18 || now > s.silhouetteUntil || (looking && RNG.nextDouble() < 0.25)) {
            playAt(p, HorrorSounds.BREATH, m.position(), 1.0f, 0.8f);
            m.discard();
            s.silhouette = null;
        }
    }

    // ---------- jumpscare ----------

    public static void jumpscare(ServerPlayer p) {
        State s = st(p);
        ServerLevel lvl = (ServerLevel) p.level();
        long now = lvl.getServer().getTickCount();
        s.lastScare = now;

        // 1) once buz gibi sessizlik hissi: kisa karanlik + yavaslama
        p.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 50, 0, false, false, false));
        p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 3, false, false, false));

        // 2) tam yuzunun onunde belir
        Vec3 look = p.getLookAngle().multiply(1, 0, 1).normalize();
        Vec3 pos = p.position().add(look.scale(2.2));
        Mob m = makeFigure(lvl, pos.x, p.getY(), pos.z, p);
        if (m != null) TO_REMOVE.add(new Object[]{m, now + 30}); // 1.5 sn sonra yok olur

        // 3) cigligi bas
        playAt(p, HorrorSounds.SCREAM, pos, 2.0f, 1.0f);

        // 4) sonra sessizlik ve kalp atisi
        s.sanity = Math.max(5f, s.sanity - 5f);
    }

    /** Takipci govdesi. Simdilik uzun siyah Enderman; ozel model resource pack ile degistirilecek. */
    private static Mob makeFigure(ServerLevel lvl, double x, double y, double z, ServerPlayer target) {
        Mob m = (Mob) EntityType.ENDERMAN.create(lvl, EntitySpawnReason.COMMAND);
        if (m == null) return null;
        double dx = target.getX() - x, dz = target.getZ() - z;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        m.setPos(x, y, z);
        m.setYRot(yaw);
        m.setYHeadRot(yaw);
        m.setNoAi(true);
        m.setSilent(true);
        m.setInvulnerable(true);
        m.setPersistenceRequired();
        lvl.addFreshEntity(m);
        return m;
    }
}
