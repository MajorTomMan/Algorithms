package com.majortom.algorithms.visualization;

import com.majortom.algorithms.core.runtime.EventEnvelope;
import com.majortom.algorithms.visualization.render.api.PresentationCursor;
import com.majortom.algorithms.visualization.execution.ExecutionHandle;
import com.majortom.algorithms.visualization.runtime.EventReducer;
import com.majortom.algorithms.visualization.runtime.PlaybackController;
import com.majortom.algorithms.visualization.runtime.ReducedEventTimeline;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.scene.control.Slider;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Owns the presentation cursor and replay session for one module controller.
 *
 * <p>The controller remains the owner of the execution service and the
 * authoritative event index. This object keeps the JavaFX-facing playback
 * state together, so live execution and replay use the same cursor semantics
 * without making module controllers inherit another layer.</p>
 */
final class ControllerPlaybackSession<S> {
    private final BaseVisualizer<S> visualizer;
    private final BooleanSupplier running;
    private final BooleanSupplier paused;
    private final Consumer<Boolean> setPaused;
    private final Supplier<ExecutionHandle> currentSession;
    private final Consumer<S> renderState;
    private final Runnable refreshStats;
    private final Runnable updatePlaybackButtonState;
    private final Consumer<String> appendLog;
    private final Consumer<PresentationCursor> publishCursor;
    private final ControllerReplayControls<S> controls;

    private final ObjectProperty<EventEnvelope> presentationEvent = new SimpleObjectProperty<>();
    private int presentationEventIndex = -1;
    private int liveEventIndex = -1;
    private long executionEventRevision;
    private long liveVisualFrameCount;
    private long lastLiveStatsRefreshNanos;
    private ReducedEventTimeline<S> lastTimeline;
    private PlaybackController<S> replayController;

    ControllerPlaybackSession(
            BaseVisualizer<S> visualizer,
            BooleanSupplier running,
            BooleanSupplier paused,
            Consumer<Boolean> setPaused,
            Supplier<ExecutionHandle> currentSession,
            Consumer<S> renderState,
            Runnable refreshStats,
            Runnable updatePlaybackButtonState,
            Consumer<String> appendLog,
            Consumer<PresentationCursor> publishCursor) {
        this.visualizer = visualizer;
        this.running = Objects.requireNonNull(running, "running");
        this.paused = Objects.requireNonNull(paused, "paused");
        this.setPaused = Objects.requireNonNull(setPaused, "setPaused");
        this.currentSession = Objects.requireNonNull(currentSession, "currentSession");
        this.renderState = Objects.requireNonNull(renderState, "renderState");
        this.refreshStats = Objects.requireNonNull(refreshStats, "refreshStats");
        this.updatePlaybackButtonState = Objects.requireNonNull(updatePlaybackButtonState,
                "updatePlaybackButtonState");
        this.appendLog = Objects.requireNonNull(appendLog, "appendLog");
        this.publishCursor = Objects.requireNonNull(publishCursor, "publishCursor");
        this.controls = new ControllerReplayControls<>(visualizer, running, this::hasPlaybackData,
                this::updatePlaybackSpeed, this::seekTimelineDuringDrag);
    }

    ControllerReplayControls<S> controls() {
        return controls;
    }

    long liveDelayMillis() {
        return controls.liveDelayMillis();
    }

    void resetForNewRun() {
        liveVisualFrameCount = 0L;
        liveEventIndex = -1;
        presentationEventIndex = -1;
        lastLiveStatsRefreshNanos = 0L;
    }

    void incrementExecutionEventRevision() {
        executionEventRevision++;
    }

    void markLiveEventsAppended() {
        executionEventRevision++;
    }

    long executionEventRevision() {
        return executionEventRevision;
    }

    void acceptLiveEvent(EventEnvelope event, boolean visible) {
        int eventIndex = ++liveEventIndex;
        if (visible) {
            presentationEventIndex = eventIndex;
        }
    }

    void publishLiveCursor(EventEnvelope event) {
        if (event == null) {
            return;
        }
        publishCursor.accept(PresentationCursor.completedEvent(
                event.runId(), event.sequence(), PresentationCursor.Mode.LIVE));
    }

    void publishLivePresentationEvent(EventEnvelope event) {
        if (event != null) {
            presentationEvent.set(event);
        }
    }

    void incrementLiveVisualFrameCount() {
        liveVisualFrameCount++;
    }

    long liveVisualFrameCount() {
        return liveVisualFrameCount;
    }

    boolean shouldRefreshLiveStats(long now) {
        if (lastLiveStatsRefreshNanos == 0L
                || now - lastLiveStatsRefreshNanos >= 50_000_000L) {
            lastLiveStatsRefreshNanos = now;
            return true;
        }
        return false;
    }

    void togglePause() {
        if (replayController != null && !running.getAsBoolean()) {
            if (replayController.isPlaying()) {
                replayController.pause();
                setVisualizerPaused(true);
                setPaused.accept(true);
                republishCurrentPresentationCursor(PresentationCursor.Mode.REPLAY);
            } else {
                replayController.play();
                setVisualizerPaused(false);
                setPaused.accept(false);
                republishCurrentPresentationCursor(PresentationCursor.Mode.REPLAY);
            }
            refreshStats.run();
            return;
        }
        ExecutionHandle session = currentSession.get();
        if (session == null || !running.getAsBoolean()) {
            return;
        }
        if (paused.getAsBoolean()) {
            session.resumeExecution();
            setVisualizerPaused(false);
            setPaused.accept(false);
            republishCurrentPresentationCursor(PresentationCursor.Mode.LIVE);
        } else {
            session.pauseExecution();
            setVisualizerPaused(true);
            setPaused.accept(true);
            republishCurrentPresentationCursor(PresentationCursor.Mode.LIVE);
        }
        updatePlaybackButtonState.run();
    }

    void toggleReplay() {
        if (!hasPlaybackData() || running.getAsBoolean()) {
            return;
        }
        if (replayController.isPlaying()) {
            replayController.pause();
            setVisualizerPaused(true);
            setPaused.accept(true);
            republishCurrentPresentationCursor(PresentationCursor.Mode.REPLAY);
            refreshStats.run();
            return;
        }
        setVisualizerPaused(false);
        if (replayController.currentIndex() + 1 >= replayController.frameCount()) {
            replayController.restart();
            if (replayController.stepForward()) {
                syncTimelineSlider(replayController.currentIndex(), replayController.frameCount());
            }
        }
        replayController.play();
        setPaused.accept(false);
        republishCurrentPresentationCursor(PresentationCursor.Mode.REPLAY);
        refreshStats.run();
    }

    boolean stepForward() {
        if (running.getAsBoolean()) {
            ExecutionHandle session = currentSession.get();
            if (session == null || !paused.getAsBoolean()) {
                return false;
            }
            if (visualizer != null) {
                visualizer.stepAnimations();
            }
            session.stepExecution();
            return true;
        }
        if (!hasPlaybackData()) {
            return false;
        }
        boolean canAdvance = replayController.currentIndex() + 1 < replayController.frameCount();
        if (canAdvance && visualizer != null) {
            visualizer.stepAnimations();
        }
        boolean advanced = replayController.stepForward();
        setPaused.accept(true);
        if (advanced) {
            syncTimelineSlider(replayController.currentIndex(), replayController.frameCount());
        }
        refreshStats.run();
        return advanced;
    }

    boolean stepBackward() {
        if (!hasPlaybackData() || running.getAsBoolean()) {
            return false;
        }
        boolean canRewind = replayController.currentIndex() > 0;
        if (canRewind && visualizer != null) {
            visualizer.stepAnimations();
        }
        boolean rewound = replayController.stepBackward();
        setPaused.accept(true);
        if (rewound) {
            syncTimelineSlider(replayController.currentIndex(), replayController.frameCount());
        }
        refreshStats.run();
        return rewound;
    }

    boolean jumpToStart() {
        if (!hasPlaybackData() || running.getAsBoolean() || replayController == null) {
            return false;
        }
        stopReplay();
        beginScrubbing();
        long generation = controls.scrubGeneration();
        boolean moved = seekReplayFrame(0);
        releaseScrubbingAfterQueuedRender(generation);
        setPaused.accept(true);
        if (moved) {
            syncTimelineSlider(0, replayController.frameCount());
        }
        refreshStats.run();
        return moved;
    }

    boolean jumpToEnd() {
        if (!hasPlaybackData() || running.getAsBoolean() || replayController == null) {
            return false;
        }
        stopReplay();
        beginScrubbing();
        long generation = controls.scrubGeneration();
        int last = Math.max(0, replayController.frameCount() - 1);
        boolean moved = seekReplayFrame(last);
        releaseScrubbingAfterQueuedRender(generation);
        setPaused.accept(true);
        if (moved) {
            syncTimelineSlider(last, replayController.frameCount());
        }
        refreshStats.run();
        return moved;
    }

    void seekTimeline(double progress) {
        if (!hasPlaybackData()) {
            return;
        }
        boolean dragActive = controls.isSliderChanging();
        if (!dragActive) {
            beginScrubbing();
        }
        seekTimelineDuringDrag(progress);
        if (!dragActive) {
            releaseScrubbingAfterQueuedRender(controls.scrubGeneration());
        }
    }

    private void seekTimelineDuringDrag(double progress) {
        if (!hasPlaybackData()) {
            return;
        }
        stopReplay();
        int size = lastTimeline.size();
        int index = (int) Math.round(progress * (size - 1));
        index = Math.max(0, Math.min(size - 1, index));
        if (!seekReplayFrame(index)) {
            return;
        }
        setPaused.accept(true);
        syncTimelineSlider(index, size);
    }

    private void beginScrubbing() {
        controls.beginScrubbing();
    }

    private void releaseScrubbingAfterQueuedRender(long generation) {
        controls.releaseScrubbingAfterQueuedRender(generation);
    }

    boolean hasPlaybackData() {
        return lastTimeline != null && !lastTimeline.isEmpty() && replayController != null;
    }

    ReducedEventTimeline<S> lastTimeline() {
        return lastTimeline;
    }

    void loadTimeline(EventReducer<S> reducer, ReducedEventTimeline<S> loadedTimeline, double delayMillis) {
        lastTimeline = loadedTimeline;
        replacePlaybackController(reducer, loadedTimeline);
        updatePlaybackSpeed(delayMillis);
    }

    boolean seekReplayFrame(int frameIndex) {
        if (replayController == null) {
            return false;
        }
        try {
            replayController.seek(frameIndex);
            return true;
        } catch (RuntimeException exception) {
            setPaused.accept(true);
            syncTimelineSlider(replayController.currentIndex(), replayController.frameCount());
            String message = exception.getMessage();
            if (message == null || message.isBlank()) {
                message = exception.getClass().getSimpleName();
            }
            appendLog.accept("Replay Error: " + message);
            return false;
        }
    }

    boolean seekEventIndex(int eventIndex) {
        ReducedEventTimeline<S> timeline = lastTimeline;
        if (timeline == null || running.getAsBoolean()) {
            return false;
        }
        List<EventEnvelope> events = timeline.events();
        if (events.isEmpty()) {
            return false;
        }
        int exactEventIndex = Math.max(0, Math.min(events.size() - 1, eventIndex));
        int frameIndex = timeline.frameIndexAtOrBeforeEvent(exactEventIndex);
        stopReplay();
        beginScrubbing();
        long generation = controls.scrubGeneration();
        try {
            if (frameIndex >= 0) {
                if (!seekReplayFrame(frameIndex)) {
                    return false;
                }
                syncTimelineSlider(frameIndex, timeline.size());
            } else {
                renderState.accept(timeline.initialState());
            }
        } finally {
            releaseScrubbingAfterQueuedRender(generation);
        }
        setPaused.accept(true);
        presentationEventIndex = exactEventIndex;
        EventEnvelope exactEvent = events.get(exactEventIndex);
        presentationEvent.set(exactEvent);
        publishCursor.accept(PresentationCursor.completedEvent(
                exactEvent.runId(), exactEvent.sequence(), PresentationCursor.Mode.REPLAY));
        return true;
    }

    void stopReplay() {
        if (replayController != null) {
            replayController.pause();
        }
        setVisualizerPaused(false);
        setPaused.accept(false);
    }

    private void replacePlaybackController(EventReducer<S> reducer, ReducedEventTimeline<S> loadedTimeline) {
        if (replayController != null) {
            replayController.close();
        }
        replayController = new PlaybackController<>(reducer, state -> {
            renderState.accept(state);
            PlaybackController<S> active = replayController;
            ReducedEventTimeline<S> timeline = lastTimeline;
            if (active != null) {
                syncTimelineSlider(active.currentIndex(), active.frameCount());
                refreshStats.run();
                int frameIndex = active.currentIndex();
                if (timeline != null && frameIndex >= 0 && frameIndex < timeline.size()) {
                    presentationEventIndex = timeline.eventIndex(frameIndex);
                    EventEnvelope event = timeline.event(frameIndex);
                    presentationEvent.set(event);
                    publishCursor.accept(PresentationCursor.completedEvent(
                            event.runId(), event.sequence(), PresentationCursor.Mode.REPLAY));
                }
            }
        });
        replayController.load(loadedTimeline);
    }

    private void updatePlaybackSpeed(double requestedDelayMillis) {
        double effectiveDelayMillis = Math.max(1.0d, requestedDelayMillis);
        double playbackSpeed = 100.0d / effectiveDelayMillis;
        if (visualizer != null) {
            visualizer.setPlaybackSpeed(playbackSpeed);
        }
        PlaybackController<S> active = replayController;
        if (active != null) {
            active.setSpeed(playbackSpeed);
        }
    }

    void bind(Slider delaySlider, Slider timelineSlider) {
        controls.bind(delaySlider, timelineSlider);
    }

    void prepareTimelineControls() {
        controls.prepareTimelineControls();
    }

    void syncTimelineSlider(int index, int size) {
        controls.syncTimelineSlider(index, size);
    }

    void clear() {
        executionEventRevision++;
        if (replayController != null) {
            replayController.close();
            replayController = null;
        }
        lastTimeline = null;
        presentationEventIndex = -1;
        liveEventIndex = -1;
        presentationEvent.set(null);
        controls.clearTimeline();
        resetForNewRun();
    }

    void dispose() {
        if (replayController != null) {
            replayController.close();
            replayController = null;
        }
        controls.dispose();
    }

    ReadOnlyObjectProperty<EventEnvelope> presentationEventProperty() {
        return presentationEvent;
    }

    int presentationEventIndex() {
        return presentationEventIndex;
    }

    EventEnvelope currentPresentationEvent() {
        EventEnvelope visible = presentationEvent.get();
        if (visible != null) {
            return visible;
        }
        if (lastTimeline != null && !lastTimeline.isEmpty()) {
            int index = lastTimeline.currentIndex();
            if (index < 0) {
                index = lastTimeline.size() - 1;
            }
            return lastTimeline.event(Math.max(0, Math.min(index, lastTimeline.size() - 1)));
        }
        return null;
    }

    void republishCurrentPresentationCursor(PresentationCursor.Mode mode) {
        EventEnvelope event = currentPresentationEvent();
        if (event == null) {
            return;
        }
        publishCursor.accept(PresentationCursor.completedEvent(event.runId(), event.sequence(), mode));
    }

    Optional<Duration> playbackDuration() {
        if (replayController == null) {
            return Optional.empty();
        }
        return Optional.of(replayController.playbackDuration());
    }

    boolean isPlaybackPlaying() {
        return replayController != null && replayController.isPlaying();
    }

    boolean isReplayActive() {
        return !running.getAsBoolean() && replayController != null
                && (replayController.isPlaying() || paused.getAsBoolean());
    }

    private void setVisualizerPaused(boolean paused) {
        if (visualizer == null) {
            return;
        }
        if (paused) {
            visualizer.pauseAnimations();
        } else {
            visualizer.resumeAnimations();
        }
    }
}
