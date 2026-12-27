package ru.progrevgoev.yasm.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderNameTagEvent;
import net.neoforged.neoforge.common.util.TriState;
import ru.progrevgoev.yasm.Main;
import ru.progrevgoev.yasm.ai.BehaviorMode;
import ru.progrevgoev.yasm.entity.EntityGirl;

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
    private static volatile boolean showBehaviorState;

    private YasmDebugCommand() {
    }

    /** Returns whether the octahedral skeleton overlay is enabled. */
    public static boolean showBones() {
        return showBones;
    }

    /** Returns whether girl behavior state name tags are enabled. */
    public static boolean showBehaviorState() {
        return showBehaviorState;
    }

    @SubscribeEvent
    public static void registerClientCommands(RegisterClientCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher = event.getDispatcher();
        dispatcher.register(
                Commands.literal("yasmdebug")
                        .then(Commands.literal("showbones")
                                .then(Commands.argument("enabled", BoolArgumentType.bool())
                                        .executes(YasmDebugCommand::setShowBones)))
                        .then(Commands.literal("showbehaviorstate")
                                .then(Commands.argument("enabled", BoolArgumentType.bool())
                                        .executes(YasmDebugCommand::setShowBehaviorState)))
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

    private static int setShowBehaviorState(CommandContext<CommandSourceStack> context) {
        boolean enabled = BoolArgumentType.getBool(context, "enabled");
        showBehaviorState = enabled;
        context.getSource().sendSuccess(
                () -> Component.literal("YASM behavior state display " + (enabled ? "enabled" : "disabled")),
                false
        );
        return 1;
    }

    @SubscribeEvent
    public static void onRenderNameTag(RenderNameTagEvent event) {
        if (!showBehaviorState || !(event.getEntity() instanceof EntityGirl girl)) {
            return;
        }

        BehaviorMode mode = girl.getBehaviorMode();
        Component state = Component.literal(" [")
                .withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.literal(mode.name()).withStyle(behaviorColor(mode)))
                .append(Component.literal("]").withStyle(ChatFormatting.DARK_GRAY));
        event.setContent(event.getContent().copy().append(state));
        event.setCanRender(TriState.TRUE);
    }

    private static ChatFormatting behaviorColor(BehaviorMode mode) {
        return switch (mode) {
            case FOLLOW -> ChatFormatting.AQUA;
            case STAY -> ChatFormatting.GOLD;
            case AUTONOMOUS -> ChatFormatting.GREEN;
        };
    }
}
