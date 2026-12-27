package ru.progrevgoev.yasm.gui.girl;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.network.PacketDistributor;
import ru.progrevgoev.yasm.ai.BehaviorMode;
import ru.progrevgoev.yasm.entity.EntityGirl;
import ru.progrevgoev.yasm.network.SetBehaviorModePayload;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * In-game actions menu for a {@link EntityGirl}.
 *
 * <p>The menu is opened client-side by right-clicking a girl. It shows the
 * girl's name and short description in the top-left corner, behaviour buttons
 * in the bottom-left corner, and special-action buttons in the bottom-right
 * corner. The behaviour buttons request a server-side mode change for the
 * girl. Special actions are still stubs: they close the menu and print a
 * developer notice to chat. Escape closes the menu.</p>
 *
 * <p>The world remains visible without blur or dimming. On open, the profile
 * card slides in from the left while the action buttons slide in from their
 * respective screen edges using an ease-out curve.</p>
 */
@OnlyIn(Dist.CLIENT)
public final class GirlActionsGUI extends Screen {
    public static final String STUB_MESSAGE = "<Developer of YASM>: not implemented yet, STUB";

    private static final int SLIDE_DURATION_MS = 300;
    private static final long PROFILE_DELAY_MS = 0L;
    private static final long FOLLOW_DELAY_MS = 40L;
    private static final long BE_FREE_DELAY_MS = 75L;
    private static final long STRIP_DELAY_MS = 55L;
    private static final long ACTION_1_DELAY_MS = 90L;
    private static final long ACTION_2_DELAY_MS = 125L;
    private static final float SLIDE_OFFSCREEN_BUFFER = 24.0F;

    private static final int BUTTON_HEIGHT = 20;
    private static final int BUTTON_GAP = 6;
    private static final int BUTTON_WIDTH_MAX = 190;
    private static final int PANEL_PADDING = 10;
    private static final int ACCENT_WIDTH = 3;
    private static final int NAME_GAP = 4;
    private static final int PROFILE_MAX_WIDTH = 320;

    private static final int PANEL_BG = 0xD014141C;
    private static final int PANEL_BORDER = 0xFF4A4A5A;
    private static final int PROFILE_ACCENT = 0xFFFF8FB8;
    private static final int BEHAVIOR_ACCENT = 0xFF7FD8FF;
    private static final int FREE_ACCENT = 0xFFB8E986;
    private static final int SPECIAL_ACCENT = 0xFFFF8FB8;

    private static final int BUTTON_BG = 0xD020202B;
    private static final int BUTTON_BG_HOVER = 0xE0363646;
    private static final int BUTTON_BORDER = 0xFF55556A;
    private static final int BUTTON_BORDER_HOVER = 0xFFFFD166;
    private static final int BUTTON_TEXT = 0xFFF0F0F8;
    private static final int BUTTON_TEXT_HOVER = 0xFFFFF2CC;
    private static final int TEXT_PRIMARY = 0xFFFFFFFF;
    private static final int TEXT_SECONDARY = 0xFFC8C8D8;

    private final EntityGirl girl;
    private final Component girlName;
    private final Component description;
    private final List<FormattedCharSequence> descriptionLines = new ArrayList<>();

    private int profileX;
    private int profileY;
    private int profileWidth;
    private int profileHeight;
    private long animationStartMillis = -1L;

    public GirlActionsGUI(EntityGirl girl) {
        super(Objects.requireNonNull(girl, "girl").getName());
        this.girl = girl;
        this.girlName = girl.getName();
        this.description = girl.getMenuDescription();
    }

    @Override
    protected void init() {
        if (this.animationStartMillis < 0L) {
            this.animationStartMillis = Util.getMillis();
        }

        int margin = Mth.clamp(this.width / 32, 10, 20);
        int columnGap = Mth.clamp(this.width / 24, 10, 24);
        int columnWidth = Mth.clamp(
                (this.width - margin * 2 - columnGap) / 2,
                80,
                BUTTON_WIDTH_MAX
        );
        int leftX = margin;
        int rightX = this.width - margin - columnWidth;
        int bottomY = this.height - margin - BUTTON_HEIGHT;

        int followY = bottomY - BUTTON_HEIGHT - BUTTON_GAP;
        this.addRenderableWidget(new MenuButton(
                leftX, followY, columnWidth, BUTTON_HEIGHT,
                Component.literal("Follow me/Stay"), BEHAVIOR_ACCENT,
                true, FOLLOW_DELAY_MS,
                button -> this.toggleFollowStay()
        ));
        this.addRenderableWidget(new MenuButton(
                leftX, bottomY, columnWidth, BUTTON_HEIGHT,
                Component.literal("Be free"), FREE_ACCENT,
                true, BE_FREE_DELAY_MS,
                button -> this.sendBehaviorMode(BehaviorMode.AUTONOMOUS)
        ));

        int action2Y = bottomY;
        int action1Y = action2Y - BUTTON_HEIGHT - BUTTON_GAP;
        int stripY = action1Y - BUTTON_HEIGHT - BUTTON_GAP;
        this.addRenderableWidget(new MenuButton(
                rightX, stripY, columnWidth, BUTTON_HEIGHT,
                Component.literal("Strip"), SPECIAL_ACCENT,
                false, STRIP_DELAY_MS,
                button -> this.runStubAction()
        ));
        this.addRenderableWidget(new MenuButton(
                rightX, action1Y, columnWidth, BUTTON_HEIGHT,
                Component.literal("action 1"), SPECIAL_ACCENT,
                false, ACTION_1_DELAY_MS,
                button -> this.runStubAction()
        ));
        this.addRenderableWidget(new MenuButton(
                rightX, action2Y, columnWidth, BUTTON_HEIGHT,
                Component.literal("action 2"), SPECIAL_ACCENT,
                false, ACTION_2_DELAY_MS,
                button -> this.runStubAction()
        ));

        this.layoutProfile(margin, followY);
    }

    private void layoutProfile(int margin, int followButtonY) {
        this.profileX = margin;
        this.profileY = margin;
        this.profileWidth = Math.min(this.width - margin * 2, PROFILE_MAX_WIDTH);

        int textWidth = Math.max(40, this.profileWidth - PANEL_PADDING * 2 - ACCENT_WIDTH);
        List<FormattedCharSequence> wrapped = this.font.split(this.description, textWidth);

        int availableHeight = Math.max(1, followButtonY - margin - BUTTON_GAP);
        int maxLines = Math.max(
                1,
                (availableHeight - PANEL_PADDING * 2 - this.font.lineHeight - NAME_GAP)
                        / (this.font.lineHeight + 1)
        );

        this.descriptionLines.clear();
        for (int i = 0; i < Math.min(wrapped.size(), maxLines); i++) {
            this.descriptionLines.add(wrapped.get(i));
        }

        int descriptionHeight = this.descriptionLines.isEmpty()
                ? 0
                : this.descriptionLines.size() * (this.font.lineHeight + 1) - 1;
        this.profileHeight = PANEL_PADDING * 2 + this.font.lineHeight
                + (descriptionHeight > 0 ? NAME_GAP + descriptionHeight : 0);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Intentionally empty: keep the world fully visible without blur or dimming.
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        long now = Util.getMillis();
        this.updateButtonAnimations(now);
        this.renderProfile(graphics, now);
        for (Renderable renderable : this.renderables) {
            renderable.render(graphics, mouseX, mouseY, partialTick);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        this.updateButtonAnimations(Util.getMillis());
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void updateButtonAnimations(long now) {
        for (Renderable renderable : this.renderables) {
            if (renderable instanceof MenuButton menuButton) {
                menuButton.updateSlide(now, this.width, this.animationStartMillis);
            }
        }
    }

    private static float computeSlideProgress(long startMillis, long now, long delayMs) {
        if (startMillis < 0L) {
            return 1.0F;
        }
        long elapsed = now - startMillis - delayMs;
        if (elapsed <= 0L) {
            return 0.0F;
        }
        if (elapsed >= SLIDE_DURATION_MS) {
            return 1.0F;
        }
        return easeOutCubic((float) elapsed / SLIDE_DURATION_MS);
    }

    private static float easeOutCubic(float t) {
        float clamped = Mth.clamp(t, 0.0F, 1.0F);
        float inverse = 1.0F - clamped;
        return 1.0F - inverse * inverse * inverse;
    }

    private static float leftSlideOffset(float progress, int baseX, int width) {
        return -(baseX + width + SLIDE_OFFSCREEN_BUFFER) * (1.0F - progress);
    }

    private static float rightSlideOffset(float progress, int screenWidth, int baseX) {
        return (screenWidth - baseX + SLIDE_OFFSCREEN_BUFFER) * (1.0F - progress);
    }

    private void renderProfile(GuiGraphics graphics, long now) {
        float progress = computeSlideProgress(this.animationStartMillis, now, PROFILE_DELAY_MS);
        float slideOffset = leftSlideOffset(progress, this.profileX, this.profileWidth);

        graphics.pose().pushPose();
        graphics.pose().translate(slideOffset, 0.0F, 0.0F);

        int left = this.profileX;
        int top = this.profileY;
        int right = left + this.profileWidth;
        int bottom = top + this.profileHeight;

        graphics.fill(left, top, right, bottom, PANEL_BG);
        graphics.fill(left, top, left + ACCENT_WIDTH, bottom, PROFILE_ACCENT);
        graphics.renderOutline(left, top, this.profileWidth, this.profileHeight, PANEL_BORDER);

        int textX = left + ACCENT_WIDTH + PANEL_PADDING;
        int textY = top + PANEL_PADDING;
        graphics.drawString(
                this.font,
                this.girlName.copy().withStyle(ChatFormatting.BOLD),
                textX,
                textY,
                TEXT_PRIMARY,
                true
        );

        textY += this.font.lineHeight + NAME_GAP;
        for (FormattedCharSequence line : this.descriptionLines) {
            graphics.drawString(this.font, line, textX, textY, TEXT_SECONDARY, false);
            textY += this.font.lineHeight + 1;
        }

        graphics.pose().popPose();
    }

    private void toggleFollowStay() {
        BehaviorMode current = this.girl.getBehaviorMode();
        BehaviorMode next = current == BehaviorMode.FOLLOW
                ? BehaviorMode.STAY
                : BehaviorMode.FOLLOW;
        this.sendBehaviorMode(next);
    }

    private void sendBehaviorMode(BehaviorMode mode) {
        Minecraft minecraft = this.minecraft;
        if (minecraft == null || minecraft.player == null || minecraft.getConnection() == null) {
            return;
        }

        this.onClose();
        PacketDistributor.sendToServer(new SetBehaviorModePayload(this.girl.getId(), mode));
    }

    private void runStubAction() {
        Minecraft minecraft = this.minecraft;
        if (minecraft == null) {
            return;
        }

        this.onClose();
        Component message = Component.literal(STUB_MESSAGE);
        if (minecraft.player != null) {
            minecraft.player.displayClientMessage(message, false);
        } else {
            minecraft.gui.getChat().addMessage(message);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** Returns the girl this menu belongs to. */
    public EntityGirl getGirl() {
        return this.girl;
    }

    /**
     * Styled button that still uses vanilla button input handling, narration
     * and click sounds.
     */
    private static final class MenuButton extends Button {
        private final int baseX;
        private final boolean slideFromLeft;
        private final long animationDelayMs;
        private final int accentColor;

        private MenuButton(int x, int y, int width, int height, Component message,
                           int accentColor, boolean slideFromLeft, long animationDelayMs,
                           Button.OnPress onPress) {
            super(x, y, width, height, message, onPress, Button.DEFAULT_NARRATION);
            this.baseX = x;
            this.slideFromLeft = slideFromLeft;
            this.animationDelayMs = animationDelayMs;
            this.accentColor = accentColor;
        }

        private void updateSlide(long now, int screenWidth, long startMillis) {
            float progress = computeSlideProgress(startMillis, now, this.animationDelayMs);
            float offset = this.slideFromLeft
                    ? leftSlideOffset(progress, this.baseX, this.getWidth())
                    : rightSlideOffset(progress, screenWidth, this.baseX);
            this.setX(Math.round(this.baseX + offset));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            int x = this.getX();
            int y = this.getY();
            int width = this.getWidth();
            int height = this.getHeight();
            boolean highlighted = this.isHoveredOrFocused();

            graphics.fill(x, y, x + width, y + height,
                    highlighted ? BUTTON_BG_HOVER : BUTTON_BG);
            graphics.fill(x, y, x + ACCENT_WIDTH, y + height, this.accentColor);
            graphics.renderOutline(x, y, width, height,
                    highlighted ? BUTTON_BORDER_HOVER : BUTTON_BORDER);

            int textY = y + (height - 9) / 2 + 1;
            graphics.drawCenteredString(
                    Minecraft.getInstance().font,
                    this.getMessage(),
                    x + width / 2,
                    textY,
                    highlighted ? BUTTON_TEXT_HOVER : BUTTON_TEXT
            );
        }
    }
}
