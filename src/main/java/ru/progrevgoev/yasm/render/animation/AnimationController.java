package ru.progrevgoev.yasm.render.animation;

import ru.progrevgoev.yasm.render.gltf.GltfModel;

import java.util.List;
import java.util.Objects;

/**
 * Mutable playback state for one {@link SkeletonPose}.
 *
 * <p>The controller selects a clip, advances its playback time and resamples the
 * pose. It performs no GPU work and never modifies the shared
 * {@link GltfModel}. A model instance therefore owns one controller together
 * with its own pose, and several instances of the same model can play different
 * clips at different times.</p>
 *
 * <p>Playback rules:</p>
 * <ul>
 *   <li>Selecting a clip resets playback to time zero, stops the controller and
 *       restores the model's default pose. It does not start playback.</li>
 *   <li>{@link #play()} restarts the selected clip from time zero.</li>
 *   <li>{@link #stop()} stops playback, resets time to zero and restores the
 *       model's default pose.</li>
 *   <li>{@link #pause()} and {@link #resume()} only change state between
 *       {@link State#PLAYING} and {@link State#PAUSED}; calling them in any
 *       other state is a no-op.</li>
 *   <li>Looping is enabled by default. A non-looping clip stops at its last
 *       keyframe and enters {@link State#FINISHED}.</li>
 *   <li>Playback speed must be finite and non-negative. Reverse playback is not
 *       supported.</li>
 * </ul>
 *
 * <p>The clip duration is the largest timestamp among all of its channels, as
 * required by glTF. A clip without channels, or with only zero-length
 * timestamps, has zero duration: a non-looping clip finishes immediately and a
 * looping clip stays at time zero.</p>
 *
 * <p>This class is not thread-safe. It is intended to be updated on the render
 * thread that also owns the pose.</p>
 */
public final class AnimationController {
    /** Playback state of the controller. */
    public enum State {
        /** No clip is being played. */
        STOPPED,
        /** Playback time advances on {@link #update(float)}. */
        PLAYING,
        /** Playback time is frozen until {@link #resume()} or {@link #play()}. */
        PAUSED,
        /** A non-looping clip reached its end. */
        FINISHED
    }

    private final SkeletonPose pose;

    private GltfModel.Animation animation;
    private int animationIndex = -1;
    private float duration;

    private float time;
    private float speed = 1.0f;
    private boolean looping = true;
    private State state = State.STOPPED;

    public AnimationController(SkeletonPose pose) {
        this.pose = Objects.requireNonNull(pose, "pose");
    }

    /** Returns the pose this controller updates. */
    public SkeletonPose pose() {
        return pose;
    }

    /** Returns the model that owns the selected animations. */
    public GltfModel model() {
        return pose.model();
    }

    public int animationCount() {
        return model().animationCount();
    }

    /** Returns one animation clip by index. */
    public GltfModel.Animation animation(int index) {
        List<GltfModel.Animation> animations = model().animations();
        if (index < 0 || index >= animations.size()) {
            throw new IndexOutOfBoundsException(
                    "Animation index " + index + " outside range 0.." + (animations.size() - 1));
        }
        return animations.get(index);
    }

    /**
     * Returns the index of the first clip with the exact name, or {@code -1}.
     * Duplicate names resolve to the first match; use indices to disambiguate.
     */
    public int findAnimation(String name) {
        Objects.requireNonNull(name, "name");
        List<GltfModel.Animation> animations = model().animations();
        for (int i = 0; i < animations.size(); i++) {
            if (animations.get(i).name().equals(name)) {
                return i;
            }
        }
        return -1;
    }

    /** Returns the duration in seconds of one clip by index. */
    public float duration(int index) {
        return durationOf(animation(index));
    }

    /** Returns the selected clip, or {@code null} when none is selected. */
    public GltfModel.Animation selectedAnimation() {
        return animation;
    }

    /** Returns the selected clip index, or {@code -1} when none is selected. */
    public int selectedAnimationIndex() {
        return animationIndex;
    }

    public boolean hasAnimation() {
        return animation != null;
    }

    /** Returns the duration in seconds of the selected clip, or zero. */
    public float duration() {
        return duration;
    }

    public State state() {
        return state;
    }

    public boolean isPlaying() {
        return state == State.PLAYING;
    }

    public boolean isPaused() {
        return state == State.PAUSED;
    }

    public boolean isStopped() {
        return state == State.STOPPED;
    }

    /** Returns whether a non-looping clip reached its end. */
    public boolean isFinished() {
        return state == State.FINISHED;
    }

    /** Returns whether playback wraps back to the start after the last keyframe. */
    public boolean isLooping() {
        return looping;
    }

    /** Enables or disables looping. Does not change the current state. */
    public void setLooping(boolean looping) {
        this.looping = looping;
    }

    /** Returns the playback speed multiplier; the default is {@code 1}. */
    public float speed() {
        return speed;
    }

    /** Sets the playback speed. Must be finite and non-negative. */
    public void setSpeed(float speed) {
        if (!Float.isFinite(speed) || speed < 0.0f) {
            throw new IllegalArgumentException(
                    "Playback speed must be finite and non-negative, got " + speed);
        }
        this.speed = speed;
    }

    /** Returns the current playback time in seconds. */
    public float time() {
        return time;
    }

    /**
     * Sets the playback time, clamped to {@code [0, duration]}, and resamples the
     * selected clip immediately.
     *
     * <p>If a finished non-looping clip is seeked back before its end, the
     * controller becomes paused so {@link #resume()} can continue from there.
     * The state is otherwise preserved.</p>
     */
    public void setTime(float time) {
        requireFiniteTime(time);
        requireSelectedAnimation();

        float clamped = Math.max(0.0f, Math.min(duration, time));
        pose.applyAnimation(animation, clamped);
        this.time = clamped;

        if (state == State.FINISHED && clamped < duration) {
            state = State.PAUSED;
        }
    }

    /**
     * Selects a clip by index. Resets time to zero, stops playback and restores
     * the model's default pose.
     */
    public void selectAnimation(int index) {
        selectInternal(index);
    }

    /**
     * Selects a clip by name. Resets time to zero, stops playback and restores
     * the model's default pose.
     */
    public void selectAnimation(String name) {
        selectInternal(resolveName(name));
    }

    /** Selects a clip by index and immediately starts playing it from the beginning. */
    public void play(int index) {
        selectInternal(index);
        start();
    }

    /** Selects a clip by name and immediately starts playing it from the beginning. */
    public void play(String name) {
        selectInternal(resolveName(name));
        start();
    }

    /** Restarts the selected clip from time zero. */
    public void play() {
        requireSelectedAnimation();
        start();
    }

    /** Stops playback, resets time to zero and restores the model's default pose. */
    public void stop() {
        pose.reset();
        state = State.STOPPED;
        time = 0.0f;
    }

    /** Pauses playback if the controller is playing. */
    public void pause() {
        if (state == State.PLAYING) {
            state = State.PAUSED;
        }
    }

    /** Resumes playback if the controller is paused. */
    public void resume() {
        if (state == State.PAUSED) {
            state = State.PLAYING;
        }
    }

    /**
     * Clears the selected clip, stops playback and restores the default pose.
     * Playback preferences such as speed and looping are preserved.
     */
    public void clearAnimation() {
        pose.reset();
        animation = null;
        animationIndex = -1;
        duration = 0.0f;
        time = 0.0f;
        state = State.STOPPED;
    }

    /**
     * Advances playback by {@code deltaSeconds} and resamples the pose.
     *
     * @param deltaSeconds elapsed time in seconds; must be finite and non-negative
     * @return {@code true} when the pose was resampled, {@code false} when the
     *         controller is not playing or the time did not change
     */
    public boolean update(float deltaSeconds) {
        if (!Float.isFinite(deltaSeconds) || deltaSeconds < 0.0f) {
            throw new IllegalArgumentException(
                    "Animation delta must be finite and non-negative, got " + deltaSeconds);
        }
        if (state != State.PLAYING || speed == 0.0f) {
            return false;
        }

        if (duration <= 0.0f) {
            // A looping zero-length clip stays at its only frame. A non-looping
            // clip is already marked finished by play().
            return false;
        }

        double next = time + (double) deltaSeconds * speed;

        if (looping) {
            if (deltaSeconds == 0.0f) {
                return false;
            }
            float wrapped = (float) (next % duration);
            pose.applyAnimation(animation, wrapped);
            time = wrapped;
            return true;
        }

        if (next >= duration) {
            pose.applyAnimation(animation, duration);
            time = duration;
            state = State.FINISHED;
            return true;
        }

        if (deltaSeconds == 0.0f) {
            return false;
        }

        float advanced = (float) next;
        pose.applyAnimation(animation, advanced);
        time = advanced;
        return true;
    }

    private void selectInternal(int index) {
        GltfModel.Animation selected = animation(index);
        float selectedDuration = durationOf(selected);

        pose.reset();
        animation = selected;
        animationIndex = index;
        duration = selectedDuration;
        time = 0.0f;
        state = State.STOPPED;
    }

    private void start() {
        // Sample before changing state so a malformed clip cannot leave the
        // controller claiming it is playing.
        pose.applyAnimation(animation, 0.0f);
        time = 0.0f;
        state = duration <= 0.0f && !looping ? State.FINISHED : State.PLAYING;
    }

    private int resolveName(String name) {
        int index = findAnimation(name);
        if (index < 0) {
            throw new IllegalArgumentException("Unknown animation clip: " + name);
        }
        return index;
    }

    private void requireSelectedAnimation() {
        if (animation == null) {
            throw new IllegalStateException("No animation clip is selected");
        }
    }

    private static float durationOf(GltfModel.Animation animation) {
        float result = 0.0f;
        for (GltfModel.AnimationChannel channel : animation.channels()) {
            float[] times = channel.times();
            float last = times[times.length - 1];
            if (last > result) {
                result = last;
            }
        }
        return result;
    }

    private static void requireFiniteTime(float time) {
        if (!Float.isFinite(time)) {
            throw new IllegalArgumentException("Animation time must be finite");
        }
    }
}
