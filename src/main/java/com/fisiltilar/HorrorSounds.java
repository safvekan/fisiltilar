package com.fisiltilar;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

public class HorrorSounds {
    public static final SoundEvent FAKE_STEPS = reg("fake_steps");
    public static final SoundEvent DOOR_CREAK = reg("door_creak");
    public static final SoundEvent BREATH     = reg("breath");
    public static final SoundEvent WHISPER    = reg("whisper");
    public static final SoundEvent KNOCK      = reg("knock");
    public static final SoundEvent HEARTBEAT  = reg("heartbeat");
    public static final SoundEvent SCREAM     = reg("scream");

    /** Sanity asamasina gore rastgele secilen sahte sesler */
    public static final SoundEvent[] AMBIENT = { FAKE_STEPS, DOOR_CREAK, BREATH, WHISPER, KNOCK };

    private static SoundEvent reg(String name) {
        Identifier id = Identifier.fromNamespaceAndPath(HorrorMod.MOD_ID, name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static void init() { }
}
