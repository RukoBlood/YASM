package ru.progrevgoev.yasm.interfaces;

import ru.progrevgoev.yasm.scene.SceneContext;

/** A small unit of work used by scripted scenes. */
public interface ISceneAction {
    default void start(SceneContext context) {}
    void tick(SceneContext context);
    boolean isComplete(SceneContext context);
    default void stop(SceneContext context) {}
}
