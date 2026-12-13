package pl.infwymiary;

import com.mojang.brigadier.arguments.StringArgumentType;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.world.TeleportTarget;

public class InfMod implements ModInitializer {
    public static final String ID = "infwymiary";

    @Override
    public void onInitialize() {
        Registry.register(Registries.CHUNK_GENERATOR, Identifier.of(ID, "generator"), InfGenerator.CODEC);

        ServerLifecycleEvents.SERVER_STARTED.register(Dimensions::load);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> Dimensions.clear());
        ServerTickEvents.END_SERVER_TICK.register(Dimensions::tick);

        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                dispatcher.register(CommandManager.literal("warp")
                        .requires(CommandManager.requirePermissionLevel(CommandManager.GAMEMASTERS_CHECK))
                        .then(CommandManager.argument("tekst", StringArgumentType.greedyString())
                                .executes(context -> {
                                    ServerPlayerEntity player = context.getSource().getPlayerOrThrow();
                                    String text = StringArgumentType.getString(context, "tekst");
                                    // Wykonywane pod koniec ticka, bo tworzenie wymiaru w trakcie ticka światów jest niebezpieczne.
                                    Dimensions.queue(() -> {
                                        if (text.equalsIgnoreCase("home")) {
                                            player.teleportTo(player.getRespawnTarget(true, TeleportTarget.NO_OP));
                                        } else {
                                            Dimensions.warp(player, text);
                                        }
                                    });
                                    context.getSource().sendFeedback(() -> Text.literal("Przenoszę: " + text), false);
                                    return 1;
                                }))));
    }
}
