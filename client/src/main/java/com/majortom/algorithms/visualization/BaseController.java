package com.majortom.algorithms.visualization;

import com.majortom.algorithms.visualization.render.fx.FxDispatch;
import com.majortom.algorithms.visualization.render.api.RenderPort;
import com.majortom.algorithms.visualization.render.api.PresentationCursorPort;
import com.majortom.algorithms.visualization.render.api.StructurePresenter;
import com.majortom.algorithms.visualization.render.fx.RenderSurface;
import com.majortom.algorithms.visualization.render.runtime.RenderSurfaceHost;
import com.majortom.algorithms.visualization.render.runtime.StructureRenderDriver;
import com.majortom.algorithms.visualization.render.api.PresentationCursor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.majortom.algorithms.telemetry.api.TelemetryScopeId;
import com.majortom.algorithms.telemetry.memory.api.MemoryCapabilities;
import com.majortom.algorithms.telemetry.memory.api.MemoryFacts;
import com.majortom.algorithms.telemetry.memory.analysis.MemoryAllocationAnalysis;
import com.majortom.algorithms.telemetry.memory.analysis.StructureFootprint;
import com.majortom.algorithms.core.runtime.EventEnvelope;
import com.majortom.algorithms.core.runtime.ExecutionAnchorTimeline;
import com.majortom.algorithms.core.runtime.ExecutionResult;
import com.majortom.algorithms.core.event.ExecutionEvent;
import com.majortom.algorithms.core.runtime.ExecutionStatus;
import com.majortom.algorithms.algorithm.discovery.ComponentDiscovery;
import com.majortom.algorithms.core.metadata.StructureModule;
import com.majortom.algorithms.core.registry.AlgorithmDescriptor;
import com.majortom.algorithms.core.registry.AlgorithmTypeSignature;
import com.majortom.algorithms.core.registry.ComponentRegistry;
import com.majortom.algorithms.visualization.runtime.EventReducer;
import com.majortom.algorithms.visualization.logging.LogView;
import com.majortom.algorithms.visualization.metrics.IndexedExecutionEvents;
import com.majortom.algorithms.visualization.metrics.RuntimeMetricTracker;
import com.majortom.algorithms.visualization.metrics.RuntimeOverviewModel;
import com.majortom.algorithms.visualization.metrics.RuntimeOverviewService;
import com.majortom.algorithms.visualization.metrics.RuntimeOverviewText;
import com.majortom.algorithms.core.runtime.ExecutionOperation;
import com.majortom.algorithms.core.runtime.ExecutionStatistics;
import com.majortom.algorithms.core.runtime.ExecutionSummary;
import com.majortom.algorithms.visualization.execution.AlgorithmInput;
import com.majortom.algorithms.visualization.execution.AlgorithmResultPresentation;
import com.majortom.algorithms.visualization.execution.AlgorithmRunRequest;
import com.majortom.algorithms.visualization.execution.ClientExecutionRecord;
import com.majortom.algorithms.visualization.execution.ClientExecutionService;
import com.majortom.algorithms.visualization.execution.ExecutionHandle;
import com.majortom.algorithms.visualization.execution.ExecutionExportCodec;
import com.majortom.algorithms.visualization.execution.ExecutionExporter;
import com.majortom.algorithms.visualization.execution.InMemoryRunHistoryService;
import com.majortom.algorithms.visualization.execution.InputFingerprint;
import com.majortom.algorithms.visualization.execution.JacksonSha256InputFingerprint;
import com.majortom.algorithms.visualization.execution.JsonExecutionExporter;
import com.majortom.algorithms.visualization.execution.LocalClientExecutionService;
import com.majortom.algorithms.visualization.execution.RunHistoryPolicy;
import com.majortom.algorithms.visualization.execution.RunHistoryService;
import com.majortom.algorithms.visualization.impl.controller.ExecutionComparisonDialog;
import com.majortom.algorithms.visualization.structure.HashRuntimeTypeSupport;
import com.majortom.algorithms.visualization.structure.RuntimeValueTypeSupport;
import com.majortom.algorithms.visualization.runtime.ReducedEventTimeline;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyLongProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.stage.Window;

import java.net.URL;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Supplier;

/**
 * 所有模块控制器共享的执行、日志、指标及回放宿主。
 *
 * <p>模块控制器提交 AlgorithmRunRequest，不直接管理线程，
 * 也不直接按算法步骤修改 JavaFX 画面。{@link #startAlgorithm} 创建一次独立会话：
 * Runtime 顺序记录事实事件 → Reducer 产生不可变 ViewState →
 * StructureRenderDriver 提交渲染意图 → RenderFramework 调度 JavaFX 提交。
 *
 * <p>真实执行和 UI 呈现由两个时钟管理：后台 worker 执行算法；
 * JavaFX 只回放和渲染结果。完整事件流是回退/跳转/导出的权威依据，
 * 快进或丢弃中间视觉通知不能改变事件序列。
 *
 * <p>此层还负责取消旧会话、分代屏蔽过期 UI 通知、
 * 统计与内存 Profile 的生命周期，以及结构编辑与算法运行日志隔离。
 * 派生 Controller 不得绕开执行会话自行写时间线。
 */
public abstract class BaseController<S> implements Initializable {

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();
    private static final ComponentRegistry COMPONENTS = ComponentDiscovery.discover();
    private static final RunHistoryService DEFAULT_EXECUTION_HISTORY =
            new InMemoryRunHistoryService(RunHistoryPolicy.desktopDefault());
    private static final InputFingerprint DEFAULT_INPUT_FINGERPRINT =
            new JacksonSha256InputFingerprint(JSON_MAPPER);
    private static final ExecutionExportCodec DEFAULT_EXPORT_CODEC = new ExecutionExportCodec(JSON_MAPPER);
    private static final ExecutionExporter DEFAULT_EXECUTION_EXPORTER =
            new JsonExecutionExporter(java.nio.file.Path.of("exports"), JSON_MAPPER, DEFAULT_EXPORT_CODEC);
    private static final RuntimeOverviewService RUNTIME_OVERVIEW = new RuntimeOverviewService();

    protected final DoubleProperty delayMs = new SimpleDoubleProperty(50.0d);
    protected ExecutionStatistics stats = ExecutionStatistics.empty();
    protected final BaseVisualizer<S> visualizer;
    private final RenderSurfaceHost renderSurfaceHost;
    private final RenderSurface<S> renderSurface;
    private final StructureRenderDriver<S> renderDriver;
    private final PresentationCursorPort presentationCursorPort;

    protected Label statsLabel;
    private Runnable statisticsRefresh = () -> {};
    protected LogView logView;
    protected LogView structureLogView;
    private final ControllerLogChannels logChannels = new ControllerLogChannels();
    protected Slider delaySlider;
    protected Slider timelineSlider;
    protected HBox customControlBox;
    protected Button startBtn;
    protected Button pauseBtn;
    protected Button resetBtn;
    protected Button replayBtn;
    protected Button stepBackwardBtn;
    protected Button stepForwardBtn;
    protected Button exportBtn;
    protected Button compareBtn;

    private final ClientExecutionService execution;
    private final ControllerExecutionArchive executionArchive;
    private final BooleanProperty running = new SimpleBooleanProperty(false);
    private final BooleanProperty paused = new SimpleBooleanProperty(false);
    private final ControllerStructureState<S> structureState;
    private final ControllerStructureHistory structureHistory;
    private ExecutionHandle currentSession;
    private ClientExecutionRecord lastExecution;
    private final ControllerResultPresentation resultPresentation;
    private ExecutionAnchorTimeline lastExecutionAnchors;

    private final ControllerWorkbenchActions workbenchActions;
    private final ControllerPlaybackSession<S> playback;
    private final ControllerExecutionLifecycle<S> lifecycle;
    private long completionGeneration;
    private final RuntimeMetricTracker runtimeMetricTracker = new RuntimeMetricTracker();
    // Used only for overview metrics. The authoritative history remains in ExecutionSession.
    private final IndexedExecutionEvents indexedMetricEvents = new IndexedExecutionEvents();
    /** FX-thread-only read view; unlike executionEvents(), does not copy live history. */
    private final List<EventEnvelope> timelineMarkerLiveEvents =
            java.util.Collections.unmodifiableList(indexedMetricEvents);
    private final ControllerMemoryProfile memoryProfile = new ControllerMemoryProfile(this::refreshStatsDisplay);
    private boolean disposed;

    protected BaseController(
            BaseVisualizer<S> visualizer,
            StructurePresenter<S> presenter,
            RenderPort renderPort,
            RenderSurfaceHost renderSurfaceHost) {
        this(
                visualizer,
                presenter,
                renderPort,
                renderSurfaceHost,
                new LocalClientExecutionService(),
                DEFAULT_EXECUTION_HISTORY,
                DEFAULT_INPUT_FINGERPRINT,
                DEFAULT_EXECUTION_EXPORTER);
    }

    protected BaseController(
            BaseVisualizer<S> visualizer,
            StructurePresenter<S> presenter,
            RenderPort renderPort,
            RenderSurfaceHost renderSurfaceHost,
            ClientExecutionService execution,
            RunHistoryService executionHistory,
            InputFingerprint inputFingerprint,
            ExecutionExporter executionExporter) {
        this.visualizer = visualizer;
        this.renderSurfaceHost = Objects.requireNonNull(renderSurfaceHost, "renderSurfaceHost");
        if (visualizer == null) {
            this.renderSurface = null;
            this.renderDriver = null;
        } else {
            this.renderSurface = new RenderSurface<>(visualizer.sessionId(), visualizer.structureVisualization(), visualizer, visualizer.fxSurfaceAdapter());
            this.renderDriver = new StructureRenderDriver<>(
                    visualizer.sessionId(),
                    Objects.requireNonNull(renderPort, "renderPort"),
                    Objects.requireNonNull(presenter, "presenter"));
        }
        this.presentationCursorPort = renderPort instanceof PresentationCursorPort cursorPort
                ? cursorPort
                : null;
        this.structureState = new ControllerStructureState<>(visualizer, renderDriver,
                this::onPresentationStateChanged);
        this.structureHistory = new ControllerStructureHistory(
                () -> disposed,
                this::moduleId,
                this::structureLogScopeId,
                this::invalidateExecutionForStructureChange,
                this::profileStructureOperation,
                this::publishPresentationCursor,
                logChannels::appendStructureEvents,
                this::appendStructureLog);
        this.workbenchActions = new ControllerWorkbenchActions(
                running::get,
                paused::get,
                this::hasPlaybackData,
                this::hasExecutionRecord,
                () -> running.get() && paused.get() && currentSession != null,
                this::isReplayActive,
                this::handleAlgorithmStart,
                this::togglePause,
                this::reset,
                this::toggleReplay,
                this::stepBackward,
                this::stepForward,
                this::exportExecution,
                this::compareExecutions);
        this.resultPresentation = new ControllerResultPresentation(
                () -> lastExecution, this::presentAlgorithmOutput);
        this.playback = new ControllerPlaybackSession<>(visualizer, running::get, paused::get,
                paused::set, () -> currentSession, this::renderViewState,
                this::refreshStatsDisplay, this::updatePlaybackButtonState,
                this::appendLog, this::publishPresentationCursor);
        this.execution = Objects.requireNonNull(execution, "execution");
        this.executionArchive = new ControllerExecutionArchive(executionHistory, inputFingerprint,
                executionExporter, this::appendLog, this::handleAlgorithmError);
        this.lifecycle = new ControllerExecutionLifecycle<>(
                executionArchive, playback, indexedMetricEvents,
                () -> disposed, running::set, paused::set,
                () -> currentSession, session -> currentSession = session,
                () -> completionGeneration, generation -> completionGeneration = generation,
                anchors -> lastExecutionAnchors = anchors,
                record -> lastExecution = record,
                statistics -> stats = statistics,
                this::updatePlaybackButtonState, this::refreshStatsDisplay,
                playback::prepareTimelineControls, this::refreshPresentationSelection,
                this::appendLog, this::handleAlgorithmError, this::moduleId,
                delayMs::get, this::onAlgorithmFinished, logChannels::appendAlgorithmEvent);
    }

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        setupI18n();
    }

    /**
     * 所有工作台算法的唯一启动通道。
     *
     * <p>先恢复工作副本，再创建记录会话。算法在 worker 执行，呈现层
     * 根据 reducer 的状态渲染。运行历史使用请求中捕获的输入和参数。
     */
    private void startAlgorithm(AlgorithmRunRequest<S> request) {
        if (disposed) {
            throw new IllegalStateException("Controller is disposed");
        }
        String algorithmId = request.descriptor().id();
        AlgorithmTypeSignature inputTypes = currentInputTypes(request.descriptor().typeSignature());
        ExecutionOperation<?> operation = request.prepareOperation();
        Supplier<? extends EventReducer<S>> reducerFactory = request.reducerFactory();
        stopAlgorithm();
        activateAlgorithmLog(algorithmId);
        clearExecutionState();
        refreshStatsDisplay();

        EventReducer<S> liveReducer = reducerFactory.get();
        runtimeMetricTracker.reset();
        runtimeMetricTracker.observe(RUNTIME_OVERVIEW.structures(), structureLogScopeId(), liveReducer.initialState());
        running.set(true);
        paused.set(false);
        updatePlaybackButtonState();
        appendLog("Started: " + algorithmId);

        TelemetryScopeId memoryScope = TelemetryScopeId.algorithm(structureLogScopeId(), algorithmId);
        ExecutionOperation<?> profiledOperation = profileOperation(
                memoryScope,
                operation,
                true);
        currentSession = execution.startBatched(
                algorithmId,
                profiledOperation,
                liveReducer,
                lifecycle::consumeLiveEvents,
                this::renderLiveState,
                this::updateLiveStatistics,
                playback::liveDelayMillis);
        ExecutionHandle session = currentSession;
        session.presentationCompletion().whenComplete((result, error) -> FxDispatch.defer(
                () -> lifecycle.finish(session, algorithmId, request.input(), inputTypes,
                        reducerFactory, result, error)));
    }

    /** Captures mutable Workbench type selectors before the worker can observe a later choice. */
    private AlgorithmTypeSignature currentInputTypes(AlgorithmTypeSignature descriptorTypes) {
        if (this instanceof HashRuntimeTypeSupport hash) {
            return AlgorithmTypeSignature.of(hash.runtimeKeyType(), hash.runtimeHashValueType());
        }
        if (this instanceof RuntimeValueTypeSupport typed) {
            return AlgorithmTypeSignature.of(typed.runtimeValueType());
        }
        return descriptorTypes;
    }

    protected final <T> T structure(String id, Class<T> contract) {
        return COMPONENTS.createStructure(id, contract);
    }

    protected final AlgorithmDescriptor algorithm(
            String id, AlgorithmTypeSignature typeSignature) {
        return COMPONENTS.requireAlgorithm(
                StructureModule.fromId(moduleId()), typeSignature, id);
    }

    /** Executes one editable structure mutation through the shared Runtime and records its event history. */
    protected final boolean executeStructureOperation(String operationId, ExecutionOperation<?> operation) {
        return structureHistory.execute(operationId, operation);
    }

    /** Records a non-mutation auxiliary event such as snapshot lifecycle state. */
    public final boolean recordAuxiliaryEvent(String operationId, ExecutionEvent event) {
        return structureHistory.recordAuxiliaryEvent(operationId, event);
    }

    private ExecutionOperation<?> profileOperation(TelemetryScopeId scope, ExecutionOperation<?> operation,
            boolean exposeAsActiveAlgorithm) {
        return memoryProfile.profileOperation(scope, operation, exposeAsActiveAlgorithm);
    }

    private ExecutionOperation<?> profileStructureOperation(TelemetryScopeId scope,
            ExecutionOperation<?> operation) {
        return profileOperation(scope, operation, false);
    }

    /** Keeps a stable immutable history between structure operations. */
    public final List<EventEnvelope> structureEvents() {
        return structureHistory.events();
    }

    public final void stopAlgorithm() {
        // Invalidate pending timeline-index results when a run is replaced or
        // its visualizer is disposed before indexing finishes.
        completionGeneration++;
        playback.stopReplay();
        if (currentSession != null) {
            currentSession.close();
            playback.incrementExecutionEventRevision();
        }
        currentSession = null;
        running.set(false);
        paused.set(false);
        updatePlaybackButtonState();
    }

    public final void togglePause() {
        playback.togglePause();
    }

    public final void toggleReplay() {
        playback.toggleReplay();
    }

    /** Advances one replay frame while leaving playback paused. */
    public final boolean stepForward() {
        return playback.stepForward();
    }

    /** Rewinds one replay frame while leaving playback paused. */
    public final boolean stepBackward() {
        return playback.stepBackward();
    }

    /** Moves the replay cursor to the first available frame and leaves playback paused. */
    public final boolean jumpToStart() {
        return playback.jumpToStart();
    }

    /** Moves the replay cursor to the last available frame and leaves playback paused. */
    public final boolean jumpToEnd() {
        return playback.jumpToEnd();
    }

    /**
     * Requests a graceful end of the active execution while preserving the
     * events already produced. The normal completion path converts them into
     * a replayable timeline.
     */
    public final void endAlgorithm() {
        playback.stopReplay();
        if (currentSession != null && running.get()) {
            currentSession.close();
        }
    }

    /** Clears the current execution/replay session without resetting editable structure data. */
    public final void closeExecution() {
        stopAlgorithm();
        clearExecutionState();
        restoreStructureState();
        refreshStatsDisplay();
    }

    public final void seekTimeline(double progress) {
        playback.seekTimeline(progress);
    }

    public final boolean hasExecutionData() {
        return hasPlaybackData();
    }

    /** Returns whether a visible timeline can be replayed, even for an incomplete run. */
    public final boolean hasPlaybackData() {
        return playback.hasPlaybackData();
    }

    /** Returns whether the run has a validated, terminal execution record. */
    public final boolean hasExecutionRecord() {
        return lastExecution != null;
    }

    public final void exportExecution() {
        executionArchive.export(lastExecution, executionSummary());
    }

    public final void compareExecutions() {
        if (lastExecution == null) {
            appendLog("No execution data available for comparison.");
            return;
        }
        List<ClientExecutionRecord> records = executionArchive.comparisonRecords(lastExecution);
        if (records.isEmpty()) {
            appendLog("No comparable executions found for the same input.");
            return;
        }
        FxDispatch.execute(() -> {
            Window owner = compareBtn == null || compareBtn.getScene() == null
                    ? null
                    : compareBtn.getScene().getWindow();
            ExecutionComparisonDialog.show(owner, records);
        });
    }

    private void renderLiveState(S state) {
        playback.incrementLiveVisualFrameCount();
        runtimeMetricTracker.observe(RUNTIME_OVERVIEW.structures(), structureLogScopeId(), state);
        renderViewState(state, playback.liveDelayMillis() == 0L);
    }

    protected final long visualFrameCount() {
        if (running.get()) {
            return playback.liveVisualFrameCount();
        }
        ReducedEventTimeline<S> timeline = playback.lastTimeline();
        return timeline == null ? 0L : timeline.size();
    }

    /**
     * Updates the module statistics from the live reduction cursor. The
     * callback is delivered through the execution service's UI dispatcher,
     * just like the corresponding view-state callback.
     */
    private void updateLiveStatistics(ExecutionStatistics liveStatistics) {
        if (!running.get()) {
            return;
        }
        stats = Objects.requireNonNull(liveStatistics, "liveStatistics");
        long now = System.nanoTime();
        if (playback.shouldRefreshLiveStats(now)) {
            refreshStatsDisplay();
        }
    }

    /** Stores the semantic state separately from the visualizer's drawing cache. */
    protected final void renderViewState(S state) {
        structureState.renderViewState(state);
    }

    private void renderViewState(S state, boolean coalescible) {
        structureState.renderViewState(state, coalescible);
    }

    /** Called whenever the visible Algorithm presentation state advances or seeks to another frame. */
    protected void onPresentationStateChanged(S state) {
    }

    /** Re-resolves a persistent user selection against the currently visible Algorithm frame. */
    private void refreshPresentationSelection() {
        S state = structureState.latestViewState();
        if (state != null) {
            onPresentationStateChanged(state);
        }
    }

    /** Renders a transient read-only preview without changing structure or algorithm cursors. */
    protected final void renderPreviewState(S state) {
        structureState.renderPreviewState(state);
    }

    /** Stores an editable structure state without changing the algorithm cursor. */
    protected final void renderStructureState(S state) {
        structureState.renderStructureState(state);
    }

    /** Updates the editable structure while keeping the current Algorithm visual frame on screen. */
    protected final void storeStructureState(S state) {
        structureState.storeStructureState(state);
    }

    /** Restores the structure page's state into the shared visualizer. */
    public final void showStructureState() {
        restoreStructureState();
    }

    /** Restores the latest algorithm frame or the module's selected algorithm-input preview. */
    public final void showAlgorithmState() {
        restoreAlgorithmState();
    }

    /** Hook for modules that can preview a selected structure snapshot before execution starts. */
    protected void restoreAlgorithmState() {
        structureState.restoreAlgorithmState();
    }

    /** Hook for modules that need to rebuild their structure projection. */
    protected void restoreStructureState() {
        structureState.restoreStructureState();
    }

    /** Requests a presentation-only commit after renderer-local UI state changes. */
    protected final void requestPresentationRender() {
        if (renderDriver != null) renderDriver.requestPresentation();
    }

    /** Returns the latest reducer state observed by this module. */
    protected final S latestViewState() {
        return structureState.latestViewState();
    }

    /** Returns the latest editable structure state retained by this module. */
    protected final S latestStructureState() {
        return structureState.latestStructureState();
    }

    /** Invalidates execution data after a module changes the algorithm input. */
    protected final void invalidateExecutionForInputChange() {
        stopAlgorithm();
        clearExecutionState();
        refreshStatsDisplay();
    }

    /** Invalidates algorithm state only when the current editable structure is the selected input. */
    protected final void invalidateExecutionForStructureChange() {
        stopAlgorithm();
        if (algorithmInputTracksCurrentStructure()) {
            clearExecutionState();
        }
        refreshStatsDisplay();
    }

    /** Modules with selectable saved-snapshot input override this to preserve independent algorithm state. */
    protected boolean algorithmInputTracksCurrentStructure() {
        return true;
    }

    private void clearExecutionState() {
        indexedMetricEvents.clear();
        playback.clear();
        lifecycle.clear();
        stats = ExecutionStatistics.empty();
        runtimeMetricTracker.reset();
        lastExecution = null;
        resultPresentation.clear();
        lastExecutionAnchors = null;
        structureState.clearAlgorithmState();
        clearPresentationCursor();
    }

    protected final void appendLog(String message) {
        logChannels.appendAlgorithm(message);
    }

    /** Writes a structure-workspace message into this structure's independent log channel. */
    protected final void appendStructureLog(String message) {
        logChannels.appendStructure(message);
    }

    /** Main-workbench bridge for system messages that belong to the selected algorithm. */
    public final void appendAlgorithmSystemMessage(String message) {
        appendLog(message);
    }

    /** Main-workbench bridge for system messages that belong to the active structure. */
    public final void appendStructureSystemMessage(String message) {
        appendStructureLog(message);
    }

    /** Selects the algorithm's independent log without merging channels. */
    public final void activateAlgorithmLog(String algorithmId) {
        logChannels.activateAlgorithm(algorithmId);
    }

    /** Changes the owning structure variant for logging and telemetry. */
    protected final void setStructureLogScopeId(String structureId) {
        logChannels.setStructureScopeId(structureId);
    }

    public final String structureLogScopeId() {
        return logChannels.structureScope(moduleId());
    }

    /** Runtime capability snapshot for the cross-platform execution memory profiler. */
    public final MemoryCapabilities memoryCapabilities() { return memoryProfile.capabilities(); }

    /** Live algorithm allocation profile when running, otherwise the latest completed one. */
    public final Optional<MemoryFacts> algorithmMemoryProfile() {
        return memoryProfile.algorithmMemoryProfile(structureLogScopeId(), logChannels.activeAlgorithmId());
    }

    public final Optional<MemoryFacts> structureMemoryProfile() {
        return memoryProfile.structureMemoryProfile(structureLogScopeId());
    }

    public final com.majortom.algorithms.telemetry.runtime.TelemetryStore telemetryProfiles() {
        return memoryProfile.telemetryProfiles();
    }

    public final void setDeepMemoryAnalysisEnabled(boolean enabled) {
        memoryProfile.setDeepMemoryAnalysisEnabled(enabled);
    }

    public final boolean isDeepMemoryAnalysisEnabled() { return memoryProfile.isDeepMemoryAnalysisEnabled(); }

    public final Optional<MemoryAllocationAnalysis> algorithmDeepMemoryProfile() {
        return memoryProfile.algorithmDeepMemoryProfile(structureLogScopeId(), logChannels.activeAlgorithmId());
    }

    public final Optional<MemoryAllocationAnalysis> structureDeepMemoryProfile() {
        return memoryProfile.structureDeepMemoryProfile(structureLogScopeId());
    }

    public final boolean structureFootprintAvailable() { return memoryProfile.structureFootprintAvailable(); }

    public final CompletionStage<StructureFootprint> analyzeStructureFootprint() {
        return memoryProfile.analyzeStructureFootprint(structureMemoryRoot());
    }

    /** Concrete modules override this when their true editable structure root differs from the view state. */
    protected Object structureMemoryRoot() {
        return structureState.structureMemoryRoot();
    }

    public final void dispatchVisualizerReset() {
        if (visualizer != null) {
            renderDriver.resetPresentationHistory();
            visualizer.onVisualizationReset();
        }
    }

    public final CompletionStage<Void> dispatchVisualizerAttached() {
        if (visualizer == null) return CompletableFuture.completedFuture(null);
        renderDriver.attach();
        return renderSurfaceHost.attach(renderSurface()).thenRun(renderDriver::requestRender);
    }

    public final CompletionStage<Void> dispatchVisualizerDetached() {
        dispose(); // Stop event production before the RenderSession is deactivated.
        if (visualizer == null) return CompletableFuture.completedFuture(null);
        renderDriver.detach();
        return renderSurfaceHost.detach(renderSurface(), () -> {
            visualizer.dispose();
            renderDriver.dispose();
        });
    }

    private RenderSurface<?> renderSurface() {
        if (renderSurface != null) return renderSurface;
        throw new IllegalStateException("No hosted RenderSurface is available");
    }

    public final void dispose() {
        if (disposed) {
            return;
        }
        disposed = true;
        stopAlgorithm();
        execution.close();
        playback.dispose();
        if (delayMs.isBound()) {
            delayMs.unbind();
        }
        workbenchActions.clear();
    }

    protected void refreshStatsDisplay() {
        if (statsLabel != null) {
            statsLabel.setText(RuntimeOverviewText.format(runtimeOverview()));
        }
        statisticsRefresh.run();
        updatePlaybackButtonState();
    }

    private boolean isReplayActive() {
        return playback.isReplayActive();
    }

    private void updatePlaybackButtonState() {
        workbenchActions.update();
    }

    protected abstract String moduleId();

    protected abstract String formatStatsMessage();

    public abstract void setupCustomControls(HBox container);

    protected abstract void setupI18n();

    @FXML
    public final void handleAlgorithmStart() {
        if (isRunning()) {
            return;
        }
        AlgorithmRunRequest<S> request = prepareAlgorithmRun();
        if (request != null) {
            startAlgorithm(request);
        }
    }

    protected abstract AlgorithmRunRequest<S> prepareAlgorithmRun();

    protected void onAlgorithmFinished(AlgorithmInput input, ExecutionResult result) {
        appendLog(String.format("Finished. Event span: %dms", executionSummary()
                .timing().eventSpan().toMillis()));
    }

    protected void handleAlgorithmError(Throwable error) {
        appendLog("Runtime Error: " + error.getMessage());
        error.printStackTrace();
    }

    public final void setUIReferences(WorkbenchControls controls) {
        Objects.requireNonNull(controls, "controls");
        this.statsLabel = controls.statsLabel();
        this.statisticsRefresh = controls.statisticsRefresh();
        this.logView = controls.logView();
        this.structureLogView = controls.structureLogView();
        logChannels.bind(controls.logChannelStore(), logView, structureLogView, moduleId());
        this.delaySlider = controls.delaySlider();
        this.timelineSlider = controls.timelineSlider();
        this.customControlBox = controls.customControlBox();
        this.startBtn = controls.startButton();
        this.pauseBtn = controls.pauseButton();
        this.resetBtn = controls.resetButton();
        this.replayBtn = controls.replayButton();
        this.stepBackwardBtn = controls.stepBackwardButton();
        this.stepForwardBtn = controls.stepForwardButton();
        this.exportBtn = controls.exportButton();
        this.compareBtn = controls.compareButton();
        if (this.startBtn != null) {
            this.startBtn.setDisable(false);
        }
        if (this.delaySlider != null) delayMs.bind(delaySlider.valueProperty());
        playback.bind(delaySlider, timelineSlider);
        workbenchActions.bind(startBtn, pauseBtn, resetBtn, replayBtn,
                stepBackwardBtn, stepForwardBtn, exportBtn, compareBtn);
        refreshStatsDisplay();
    }

    /** Executes the common reset sequence and delegates module data reset to a hook. */
    public final void reset() {
        stopAlgorithm();
        clearExecutionState();
        if (logView != null) {
            logView.getItems().clear();
        }
        resetModuleState();
        dispatchVisualizerReset();
        refreshStatsDisplay();
    }

    /** Hook for a module to regenerate or clear its own input data. */
    protected void resetModuleState() {
    }

    public final BaseVisualizer<S> getVisualizer() {
        return visualizer;
    }

    public final String getModuleId() {
        return moduleId();
    }

    public final Region getVisualizerView() {
        return visualizer;
    }

    /** Lightweight marker invalidation, independent of the event snapshot size. */
    public final long executionEventRevision() {
        return playback.executionEventRevision();
    }

    /**
     * Borrowed, read-only event view for the JavaFX timeline marker panel only.
     * Live events are appended on FX; do not retain or traverse this outside that thread.
     * Normal executionEvents() remains a defensive snapshot for other consumers.
     */
    public final List<EventEnvelope> timelineMarkerEvents() {
        ReducedEventTimeline<S> timeline = playback.lastTimeline();
        return timeline == null ? timelineMarkerLiveEvents : timeline.events();
    }

    /** Read-only execution stream for the Workbench timeline/event inspector. */
    public final List<EventEnvelope> executionEvents() {
        if (currentSession != null) {
            return List.copyOf(currentSession.events());
        }
        ReducedEventTimeline<S> timeline = playback.lastTimeline();
        if (timeline != null) {
            return timeline.events();
        }
        return List.of();
    }

    /** Current event selected by the live presentation cursor or replay cursor. */
    public final EventEnvelope currentPresentationEvent() {
        return playback.currentPresentationEvent();
    }

    /** Presentation-only cursor used by the Workbench event inspector/timeline shell. */
    public final ReadOnlyObjectProperty<EventEnvelope> presentationEventProperty() {
        return playback.presentationEventProperty();
    }

    public final int presentationEventIndex() {
        return playback.presentationEventIndex();
    }

    /** Exact authoritative event inspection with canvas state resolved at-or-before that event. */
    public final void seekEventIndex(int eventIndex) {
        playback.seekEventIndex(eventIndex);
    }

    /** Monotonic anchors for the latest editable-structure operation. */
    public final Optional<ExecutionAnchorTimeline> latestStructureExecutionAnchors() {
        return structureHistory.latestExecutionAnchors();
    }

    /** Monotonic algorithm anchors retained even when no terminal history record can be created. */
    public final Optional<ExecutionAnchorTimeline> latestExecutionAnchors() {
        if (currentSession != null) {
            Optional<ExecutionAnchorTimeline> live = currentSession.executionAnchors();
            if (live.isPresent()) return live;
        }
        return Optional.ofNullable(lastExecutionAnchors);
    }

    private void publishPresentationCursor(PresentationCursor cursor) {
        if (presentationCursorPort == null || visualizer == null || cursor == null) {
            return;
        }
        presentationCursorPort.publishPresentationCursor(visualizer.sessionId(), cursor);
    }

    private void republishCurrentPresentationCursor(PresentationCursor.Mode mode) {
        EventEnvelope event = currentPresentationEvent();
        if (event == null) {
            return;
        }
        publishPresentationCursor(PresentationCursor.completedEvent(
                event.runId(), event.sequence(), mode));
    }

    private void clearPresentationCursor() {
        if (presentationCursorPort == null || visualizer == null) {
            return;
        }
        presentationCursorPort.clearPresentationCursor(visualizer.sessionId());
    }

    public final String latestRunId() {
        List<EventEnvelope> events = executionEvents();
        if (!events.isEmpty()) return events.getFirst().runId();
        if (lastExecution != null) return lastExecution.recording().runId();
        return null;
    }

    public final String latestExecutionStatus() {
        if (lastExecution == null) return "IDLE";
        return lastExecution.result().status().name();
    }

    public final AlgorithmResultPresentation latestResultPresentation() {
        return resultPresentation.latest();
    }

    public final String latestResultText() {
        return latestResultPresentation().text();
    }

    protected AlgorithmResultPresentation presentAlgorithmOutput(
            String algorithmId, AlgorithmInput input, Object output) {
        return new AlgorithmResultPresentation(
                output == null ? ExecutionStatus.COMPLETED.name() : String.valueOf(output));
    }

    /** Authoritative statistics at the current live/replay presentation cursor. */
    public final ExecutionStatistics currentExecutionStatistics() {
        return stats;
    }

    /** Semantic structure summary rendered from the same provider model as the metric tiles. */
    public String structureSummaryText() {
        return RuntimeOverviewText.formatStructure(structureOverview());
    }

    public String structurePrimaryCount() {
        return "—";
    }

    public String structureSecondaryCount() {
        return "—";
    }

    /** Returns the shared summary retained for the latest local execution. */
    public final ExecutionSummary executionSummary() {
        if (lastExecution == null) return ExecutionSummary.from(stats);
        return lastExecution.recording().summary();
    }

    /** Complete structured overview for the current algorithm frame (or structure state when idle). */
    public final RuntimeOverviewModel runtimeOverview() {
        S currentView = structureState.latestViewState();
        S state = currentView != null ? currentView : structureState.latestStructureState();
        return buildRuntimeOverview(state);
    }

    /** Structured overview for the editable structure, independent of algorithm playback. */
    public final RuntimeOverviewModel structureOverview() {
        return buildRuntimeOverview(structureState.latestStructureState());
    }

    private RuntimeOverviewModel buildRuntimeOverview(S state) {
        String structureId = structureLogScopeId();
        return RUNTIME_OVERVIEW.build(
                state,
                structureHistory.metricsContext(structureId),
                stats,
                indexedMetricEvents,
                executionSummary(),
                currentPlaybackDuration(),
                runtimeMetricTracker.peaks());
    }

    private Optional<Duration> currentPlaybackDuration() {
        return playback.playbackDuration();
    }

    public final ReadOnlyBooleanProperty runningProperty() {
        return running;
    }

    public final ReadOnlyBooleanProperty pausedProperty() {
        return paused;
    }

    /** Changes whenever the module publishes a new editable structure state. */
    public final ReadOnlyLongProperty structureRevisionProperty() {
        return structureState.revisionProperty();
    }

    public final boolean isRunning() {
        return running.get();
    }

    public final boolean isPaused() {
        return paused.get();
    }

    /** Returns whether a recorded timeline is currently auto-playing. */
    public final boolean isPlaybackPlaying() {
        return playback.isPlaybackPlaying();
    }

}
