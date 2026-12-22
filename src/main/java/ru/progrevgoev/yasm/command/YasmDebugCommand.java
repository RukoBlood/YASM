package ru.progrevgoev.yasm.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import ru.progrevgoev.yasm.Main;

/**
 * Client-side debug commands for inspecting the custom glTF renderer.
 *
 * <p>The command is registered on the client command dispatcher so it works
 * without server permissions and is available in singleplayer and multiplayer.
 * The bone overlay is purely a client rendering feature, so no network packet
 * is required.</p>
 */
@EventBusSubscriber(modid = Main.MOD_ID, value = Dist.CLIENT)
public final class YasmDebugCommand {
    private static volatile boolean showBones;

    private YasmDebugCommand() {
    }

    /** Returns whether the octahedral skeleton overlay is enabled. */
    public static boolean showBones() {
        return showBones;
    }

    @SubscribeEvent
    public static void registerClientCommands(RegisterClientCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(
                Commands.literal("yasmdebug")
                        .then(Commands.literal("showbones")
                                .then(Commands.argument("enabled", BoolArgumentType.bool())
                                        .executes(YasmDebugCommand::setShowBones)))
        );
    }

    private static int setShowBones(CommandContext<CommandSourceStack> context) {
        boolean enabled = BoolArgumentType.getBool(context, "enabled");
        showBones = enabled;
        context.getSource().sendSuccess(
                () -> Component.literal("YASM bone display " + (enabled ? "enabled" : "disabled")),
                false
        );
        return 1;
    }
}
