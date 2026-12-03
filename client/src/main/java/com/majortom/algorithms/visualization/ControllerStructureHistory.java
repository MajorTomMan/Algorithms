package com.majortom.algorithms.visualization;

import com.majortom.algorithms.core.event.ExecutionEvent;
import com.majortom.algorithms.core.runtime.EventEnvelope;
import com.majortom.algorithms.core.runtime.EventSink;
import com.majortom.algorithms.core.runtime.ExecutionAnchorRecorder;
import com.majortom.algorithms.core.runtime.ExecutionAnchorTimeline;
import com.majortom.algorithms.core.runtime.ExecutionOperation;
import com.majortom.algorithms.core.runtime.ExecutionResult;
import com.majortom.algorithms.core.runtime.ExecutionRuntime;
import com.majortom.algorithms.core.runtime.ExecutionStatus;
import com.majortom.algorithms.core.runtime.RunControl;
import com.majortom.algorithms.core.timeline.Timeline;
import com.majortom.algorithms.visualization.metrics.StructureMetricsContext;
import com.majortom.algorithms.visualization.render.api.PresentationCursor;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Records editable structure operations independently from algorithm playback. */
final class ControllerStructureHistory {
    private final BooleanSupplier disposed;
    private final Supplier<String> moduleId;
    private final Supplier<String> structureScopeId;
    private final Runnable invalidateExecution;
    private final BiFunction<com.majortom.algorithms.telemetry.api.TelemetryScopeId,
            ExecutionOperation<?>, ExecutionOperation<?>> profileOperation;
    private final Consumer<PresentationCursor> publishCursor;
    private final Consumer<List<EventEnvelope>> appendStructureEvents;
    private final Consumer<String> appendStructureLog;
    private final Timeline timeline = new Timeline();

    private List<EventEnvelope> snapshot = List.of();
    private int snapshotSize = -1;
    private StructureMetricsContext metricsContext;
    private ExecutionAnchorTimeline lastExecutionAnchors;

    ControllerStructureHistory(
            BooleanSupplier disposed,
            Supplier<String> moduleId,
            Supplier<String> structureScopeId,
            Runnable invalidateExecution,
            BiFunction<com.majortom.algorithms.telemetry.api.TelemetryScopeId,
                    ExecutionOperation<?>, ExecutionOperation<?>> profileOperation,
            Consumer<PresentationCursor> publishCursor,
            Consumer<List<EventEnvelope>> appendStructureEvents,
            Consumer<String> appendStructureLog) {
        this.disposed = Objects.requireNonNull(disposed, "disposed");
        this.moduleId = Objects.requireNonNull(moduleId, "moduleId");
        this.structureScopeId = Objects.requireNonNull(structureScopeId, "structureScopeId");
        this.invalidateExecution = Objects.requireNonNull(invalidateExecution, "invalidateExecution");
        this.profileOperation = Objects.requireNonNull(profileOperation, "profileOperation");
        this.publishCursor = Objects.requireNonNull(publishCursor, "publishCursor");
        this.appendStructureEvents = Objects.requireNonNull(appendStructureEvents, "appendStructureEvents");
        this.appendStructureLog = Objects.requireNonNull(appendStructureLog, "appendStructureLog");
    }

    boolean execute(String operationId, ExecutionOperation<?> operation) {
        if (disposed.getAsBoolean()) {
            throw new IllegalStateException("Controller is disposed");
        }
        Objects.requireNonNull(operationId, "operationId");
        Objects.requireNonNull(operation, "operation");
        invalidateExecution.run();
        int eventStart = timeline.size();
        String structureId = moduleId.get();
        String runtimeOperationId = "structure." + structureId + "." + operationId;
        ExecutionOperation<?> profiled = profileOperation.apply(
                com.majortom.algorithms.telemetry.api.TelemetryScopeId.structure(
                        structureScopeId.get(), operationId),
                operation);
        ExecutionAnchorRecorder anchors = new ExecutionAnchorRecorder();
        EventSink sink = event -> {
            timeline.accept(event);
            anchors.accept(event);
            publishCursor.accept(PresentationCursor.completedEvent(
                    event.runId(), event.sequence(), PresentationCursor.Mode.LIVE));
        };
        ExecutionResult result = new ExecutionRuntime().execute(
                runtimeOperationId, structureId, sink, RunControl.unrestricted(), profiled);
        lastExecutionAnchors = anchors.snapshot().orElse(null);
        appendStructureEvents.accept(timeline.eventsSince(eventStart));
        if (result.status() == ExecutionStatus.COMPLETED) {
            return true;
        }
        appendStructureLog.accept(result.failure().map(failure -> failure.message())
                .orElse("Structure operation failed"));
        return false;
    }

    boolean recordAuxiliaryEvent(String operationId, ExecutionEvent event) {
        Objects.requireNonNull(event, "event");
        int eventStart = timeline.size();
        String structureId = moduleId.get();
        String runtimeOperationId = "structure." + structureId + "." + operationId;
        ExecutionResult result = new ExecutionRuntime().execute(
                runtimeOperationId, structureId, timeline, RunControl.unrestricted(), () -> {
                    com.majortom.algorithms.core.runtime.ExecutionEvents.emit(event);
                    return null;
                });
        appendStructureEvents.accept(timeline.eventsSince(eventStart));
        return result.status() == ExecutionStatus.COMPLETED;
    }

    List<EventEnvelope> events() {
        int size = timeline.size();
        if (snapshotSize != size) {
            snapshot = timeline.events();
            snapshotSize = size;
            metricsContext = null;
        }
        return snapshot;
    }

    StructureMetricsContext metricsContext(String structureId) {
        events();
        if (metricsContext == null || !metricsContext.structureId().equals(structureId)) {
            metricsContext = new StructureMetricsContext(structureId, snapshot);
        }
        return metricsContext;
    }

    Optional<ExecutionAnchorTimeline> latestExecutionAnchors() {
        return Optional.ofNullable(lastExecutionAnchors);
    }
}
