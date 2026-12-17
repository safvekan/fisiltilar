package com.fisiltilar;

import com.mojang.brigadier.arguments.FloatArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

public class HorrorMod implements ModInitializer {
    public static final String MOD_ID = "fisiltilar";

    @Override
    public void onInitialize() {
        HorrorSounds.init();
        ServerTickEvents.END_SERVER_TICK.register(Director::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> Director.forget(handler.getPlayer()));

        // Test komutlari. NOT: sunucuda yayinlamadan once yetki kontrolu ekle!
        CommandRegistrationCallback.EVENT.register((dispatcher, ctx, env) -> {
            dispatcher.register(Commands.literal("fisilti")
                .then(Commands.literal("sanity").then(Commands.argument("deger", FloatArgumentType.floatArg(0, 100))
                    .executes(c -> {
                        var p = c.getSource().getPlayerOrException();
                        Director.setSanity(p, FloatArgumentType.getFloat(c, "deger"));
                        c.getSource().sendSuccess(() -> Component.literal("Akil sagligi ayarlandi."), false);
                        return 1;
                    })))
                .then(Commands.literal("scare").executes(c -> {
                    Director.jumpscare(c.getSource().getPlayerOrException());
                    return 1;
                }))
                .then(Commands.literal("silhouette").executes(c -> {
                    Director.spawnSilhouette(c.getSource().getPlayerOrException());
                    return 1;
                })));
        });
    }
}
