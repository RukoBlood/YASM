package ru.progrevgoev.yasm.ai;

/**
 * Girls behavior modes.
 * <p>
 *     Follow - Follows players.
 *     Stay - Stays at exact position.
 *     Autonomous - Standard mod behavior.
 * </p>
 *
 */
public enum BehaviorMode {
    FOLLOW,
    STAY,
    AUTONOMOUS;

    public static BehaviorMode fromId(String id) {
        try {
            return valueOf(id);
        } catch (IllegalArgumentException exception) {
            //return FOLLOW; //why the fuck it returns FOLLOW as fallback. It should return AUTONOMOUS.
            return AUTONOMOUS;
        }
    }
}
