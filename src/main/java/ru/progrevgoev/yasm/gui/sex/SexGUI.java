package ru.progrevgoev.yasm.gui.sex;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.bus.api.SubscribeEvent;

import java.util.concurrent.ThreadLocalRandom;


@OnlyIn(Dist.CLIENT)
public final class SexGUI {
    public static boolean isVisible = false; //FLAG: is sex gui visible (False by default)
    public static double cumPercentage = 0.0; //VALUE: sex progress

    private static double cumPercentageDrawable = cumPercentage; //Value: renderable amount.
    private static float transitionStep = 0.0f;
    private static float cumStep = 0.0f;
    private static boolean keepSpacePressed = false;
    private static boolean displayState = true;


    private static float tokensUsed = 0f;
    private static float moneyUsed = 0f;

    public static void showUI() {
        if (!isVisible){
            resetCumPercentage();
            isVisible = true;
            displayState = true;
        }
    }

    public static void setHornyMeterVisible(boolean visible) {
        if (!isVisible) {
            resetCumPercentage();
            isVisible = true;
            displayState = visible;
        }
    }

    public static void hide() {
        resetCumPercentage();
        isVisible = false;
        displayState = true;
    }

    public static boolean isSexUIVisible() {
        return isVisible;
    }

    //When bro cracks AI girl, tokens used. Those 2 methods calculate usage per one crack.
    private static float calculateApiUsage(float coefficient){
        float randomValue = ThreadLocalRandom.current().nextFloat(0.005f, 0.05f);
        return randomValue * coefficient;
    }

    private static float calculateApiCost(float cost, float mtok){
        return cost * mtok;
    }

    @SubscribeEvent
    public void onRenderGameOverlay(){} //TODO: Port this piece of code to nf 1.21.11

    //call this from girl state machine itself.
    public static void addCumPercentage(double value, float coefficient, float price){
        cumPercentage = (cumPercentage += value) > 1.0 ? 1.0 : cumPercentage;
        tokensUsed += calculateApiUsage(coefficient);
        moneyUsed = calculateApiCost(price, tokensUsed);
    }

    //calls from hide()
    public static void resetCumPercentage() {
        cumPercentage = 0.0;
        tokensUsed = 0f;
        moneyUsed = 0f;
        keepSpacePressed = false;
    }


}
