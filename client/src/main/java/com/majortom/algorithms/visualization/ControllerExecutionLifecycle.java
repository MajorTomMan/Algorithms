package com.majortom.algorithms.visualization;

import com.majortom.algorithms.core.logging.LogEvent;
import com.majortom.algorithms.core.registry.AlgorithmTypeSignature;
import com.majortom.algorithms.core.runtime.EventEnvelope;
import com.majortom.algorithms.core.runtime.ExecutionAnchorTimeline;
import com.majortom.algorithms.core.runtime.ExecutionResult;
import com.majortom.algorithms.core.runtime.ExecutionStatistics;
import com.majortom.algorithms.core.runtime.ExecutionStatus;
import com.majortom.algorithms.core.runtime.ExecutionSummary;
import com.majortom.algorithms.core.runtime.ExecutionTiming;
import com.majortom.algorithms.visualization.execution.AlgorithmInput;
import com.majortom.algorithms.visualization.execution.ClientExecutionRecord;
import com.majortom.algorithms.visualization.execution.ExecutionHandle;
import com.majortom.algorithms.visualization.metrics.IndexedExecutionEvents;
import com.majortom.algorithms.visualization.runtime.EventReducer;
import com.majortom.algorithms.visualization.runtime.ReducedEventTimeline;
import com.majortom.algorithms.visualization.render.fx.FxDispatch;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongConsumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

/** Completes a run, indexes its replay frames and forwards live event batches to JavaFX. */
final class ControllerExecutionLifecycle<S> {
    private final ControllerExecutionArchive archive;
    private final ControllerPlaybackSession<S> playback;
    private final IndexedExecutionEvents indexedEvents;
    private final BooleanSupplier disposed;
    private final Consumer<Boolean> setRunning;
    private final Consumer<Boolean> setPaused;
    private final Supplier<ExecutionHandle> currentSession;
    private final Consumer<ExecutionHandle> setCurrentSession;
    private final LongSupplier completionGeneration;
    private final LongConsumer setCompletionGeneration;
    private final Consumer<ExecutionAnchorTimeline> setExecutionAnchors;
    private final Consumer<ClientExecutionRecord> setLastExecution;
    private final Consumer<ExecutionStatistics> setStatistics;
    private final Runnable updateButtons;
    private final Runnable refreshStats;
    private final Runnable prepareTimelineControls;
    private final Runnable refreshPresentationSelection;
    private final Consumer<String> appendLog;
    private final Consumer<Throwable> handleError;
    private final Supplier<String> moduleId;
    private final Supplier<Double> delayMillis;
    private final BiConsumer<AlgorithmInput, ExecutionResult> onFinished;
    private final BiConsumer<LogEvent, java.time.Instant> appendAlgorithmEvent;

    ControllerExecutionLifecycle(
            ControllerExecutionArchive archive,
            ControllerPlaybackSession<S> playback,
            IndexedExecutionEvents indexedEvents,
            BooleanSupplier disposed,
            Consumer<Boolean> setRunning,
            Consumer<Boolean> setPaused,
            Supplier<ExecutionHandle> currentSession,
            Consumer<ExecutionHandle> setCurrentSession,
            LongSupplier completionGeneration,
            LongConsumer setCompletionGeneration,
            Consumer<ExecutionAnchorTimeline> setExecutionAnchors,
            Consumer<ClientExecutionRecord> setLastExecution,
            Consumer<ExecutionStatistics> setStatistics,
            Runnable updateButtons,
            Runnable refreshStats,
            Runnable prepareTimelineControls,
            Runnable refreshPresentationSelection,
            Consumer<String> appendLog,
            Consumer<Throwable> handleError,
            Supplier<String> moduleId,
            Supplier<Double> delayMillis,
            BiConsumer<AlgorithmInput, ExecutionResult> onFinished,
            BiConsumer<LogEvent, java.time.Instant> appendAlgorithmEvent) {
        this.archive = Objects.requireNonNull(archive, "archive");
        this.playback = Objects.requireNonNull(playback, "playback");
        this.indexedEvents = Objects.requireNonNull(indexedEvents, "indexedEvents");
        this.disposed = Objects.requireNonNull(disposed, "disposed");
        this.setRunning = Objects.requireNonNull(setRunning, "setRunning");
        this.setPaused = Objects.requireNonNull(setPaused, "setPaused");
        this.currentSession = Objects.requireNonNull(currentSession, "currentSession");
        this.setCurrentSession = Objects.requireNonNull(setCurrentSession, "setCurrentSession");
        this.completionGeneration = Objects.requireNonNull(completionGeneration, "completionGeneration");
        this.setCompletionGeneration = Objects.requireNonNull(setCompletionGeneration, "setCompletionGeneration");
        this.setExecutionAnchors = Objects.requireNonNull(setExecutionAnchors, "setExecutionAnchors");
        this.setLastExecution = Objects.requireNonNull(setLastExecution, "setLastExecution");
        this.setStatistics = Objects.requireNonNull(setStatistics, "setStatistics");
        this.updateButtons = Objects.requireNonNull(updateButtons, "updateButtons");
        this.refreshStats = Objects.requireNonNull(refreshStats, "refreshStats");
        this.prepareTimelineControls = Objects.requireNonNull(prepareTimelineControls, "prepareTimelineControls");
        this.refreshPresentationSelection = Objects.requireNonNull(refreshPresentationSelection,
                "refreshPresentationSelection");
        this.appendLog = Objects.requireNonNull(appendLog, "appendLog");
        this.handleError = Objects.requireNonNull(handleError, "handleError");
        this.moduleId = Objects.requireNonNull(moduleId, "moduleId");
        this.delayMillis = Objects.requireNonNull(delayMillis, "delayMillis");
        this.onFinished = Objects.requireNonNull(onFinished, "onFinished");
        this.appendAlgorithmEvent = Objects.requireNonNull(appendAlgorithmEvent, "appendAlgorithmEvent");
    }

    void finish(
            ExecutionHandle session,
            String algorithmId,
            AlgorithmInput input,
            AlgorithmTypeSignature inputTypes,
            Supplier<? extends EventReducer<S>> reducerFactory,
            ExecutionResult result,
            Throwable error) {
        if (session != currentSession.get()) return;
        List<EventEnvelope> events = session.events();
        lastExecutionAnchors = session.executionAnchors().orElse(null);
        setExecutionAnchors.accept(lastExecutionAnchors);
        session.closeObserver();
        session.close();
        setRunning.accept(false);
        setPaused.accept(false);
        updateButtons.run();
        setCurrentSession.accept(null);
        playback.incrementExecutionEventRevision();
        EventReducer<S> reducer = reducerFactory.get();
        long expectedGeneration = completionGeneration.getAsLong() + 1L;
        setCompletionGeneration.accept(expectedGeneration);
        CompletableFuture.supplyAsync(() -> new ReducedEventTimeline<>(events, reducer))
                .whenComplete((timeline, indexFailure) -> FxDispatch.defer(() -> {
                    if (disposed.getAsBoolean() || expectedGeneration != completionGeneration.getAsLong()) return;
                    if (indexFailure != null) {
                        Throwable cause = indexFailure instanceof CompletionException && indexFailure.getCause() != null
                                ? indexFailure.getCause() : indexFailure;
                        handleError.accept(cause);
                        refreshStats.run();
                        return;
                    }
                    finishIndexed(session, algorithmId, input, inputTypes, result, error,
                            reducer, events, timeline);
                }));
    }

    private void finishIndexed(
            ExecutionHandle session,
            String algorithmId,
            AlgorithmInput input,
            AlgorithmTypeSignature inputTypes,
            ExecutionResult result,
            Throwable error,
            EventReducer<S> reducer,
            List<EventEnvelope> events,
            ReducedEventTimeline<S> timeline) {
        if (indexedEvents.size() != events.size()) indexedEvents.replaceWith(events);
        ExecutionStatistics statistics = timeline.statistics();
        setStatistics.accept(statistics);
        Duration eventSpan = statistics.eventSpan();
        ExecutionSummary summary = ExecutionSummary.from(statistics, session.resourceUsage()).withTiming(
                ExecutionTiming.of(eventSpan, session.totalDuration()));
        ClientExecutionRecord record = archive.createRecord(
                moduleId.get(), algorithmId, input, inputTypes, result, error, summary, events,
                currentExecutionAnchors(), timeline.size());
        setLastExecution.accept(record);
        playback.incrementExecutionEventRevision();
        playback.loadTimeline(reducer, timeline, currentDelayMillis());
        if (record != null) archive.retain(record);
        prepareTimelineControls.run();
        if (!timeline.isEmpty()) {
            int lastFrame = timeline.size() - 1;
            if (playback.seekReplayFrame(lastFrame)) {
                playback.syncTimelineSlider(lastFrame, timeline.size());
                refreshPresentationSelection.run();
            }
        }
        if (error != null) {
            Throwable cause = error instanceof CompletionException && error.getCause() != null
                    ? error.getCause() : error;
            handleError.accept(cause);
        } else if (result != null && result.failure().isPresent()) {
            appendLog.accept("Runtime Error: " + result.failure().get().message());
        } else if (result != null && result.status() == ExecutionStatus.CANCELLED) {
            appendLog.accept("Cancelled: " + algorithmId);
        } else {
            onFinished.accept(input, result);
        }
        refreshStats.run();
    }

    private ExecutionAnchorTimeline currentExecutionAnchors() {
        return lastExecutionAnchors;
    }

    private ExecutionAnchorTimeline lastExecutionAnchors;

    private double currentDelayMillis() {
        return delayMillis.get();
    }

    void clear() {
        lastExecutionAnchors = null;
    }

    void consumeLiveEvents(List<EventEnvelope> envelopes) {
        Runnable task = () -> {
            indexedEvents.appendAll(envelopes);
            if (!envelopes.isEmpty()) playback.markLiveEventsAppended();
            EventEnvelope lastVisible = null;
            EventEnvelope lastEvent = null;
            for (EventEnvelope envelope : envelopes) {
                boolean visible = !(envelope.event() instanceof LogEvent);
                playback.acceptLiveEvent(envelope, visible);
                if (visible) lastVisible = envelope;
                if (envelope.event() instanceof LogEvent logEvent) {
                    appendAlgorithmEvent.accept(logEvent, envelope.timestamp());
                }
                lastEvent = envelope;
            }
            playback.publishLivePresentationEvent(lastVisible);
            playback.publishLiveCursor(lastEvent);
        };
        if (FxDispatch.isFxThread()) task.run();
        else FxDispatch.defer(task);
    }
}
