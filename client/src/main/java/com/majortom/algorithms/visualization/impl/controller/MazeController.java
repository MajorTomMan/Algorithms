package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.core.statistics.MetricKeys;
import com.majortom.algorithms.core.metadata.StructureIds;
import com.majortom.algorithms.core.registry.AlgorithmTypeSignature;
import com.majortom.algorithms.visualization.render.runtime.RenderContext;
import com.majortom.algorithms.visualization.render.fx.FxDispatch;

import com.majortom.algorithms.structure.maze.GridMaze;
import com.majortom.algorithms.structure.maze.GridPoint;
import com.majortom.algorithms.structure.maze.Maze;
import com.majortom.algorithms.structure.maze.MazeDimensions;
import com.majortom.algorithms.structure.maze.MazeEndpointPolicy;
import com.majortom.algorithms.structure.maze.MazeEndpoints;
import com.majortom.algorithms.algorithm.maze.MazeModel;
import com.majortom.algorithms.algorithm.maze.MazeRole;
import com.majortom.algorithms.utils.EffectUtils;
import com.majortom.algorithms.visualization.algorithm.AlgorithmCatalog;
import com.majortom.algorithms.visualization.execution.AlgorithmInput;
import com.majortom.algorithms.visualization.execution.AlgorithmRunRequest;
import com.majortom.algorithms.visualization.impl.visualizer.MazeVisualizer;
import com.majortom.algorithms.visualization.impl.visualizer.presenter.MazePresenter;
import com.majortom.algorithms.visualization.international.I18N;
import com.majortom.algorithms.visualization.module.AlgorithmSelectionSupport;
import com.majortom.algorithms.visualization.structure.AlgorithmInputSource;
import com.majortom.algorithms.visualization.structure.StructureSnapshotSupport;
import com.majortom.algorithms.visualization.structure.SnapshotAlgorithmInputSupport;
import com.majortom.algorithms.visualization.runtime.maze.MazeEventReducer;
import com.majortom.algorithms.visualization.runtime.maze.MazeViewState;
import com.majortom.algorithms.core.snapshot.StructureSnapshot;
import com.majortom.algorithms.core.runtime.ExecutionResult;
import com.majortom.algorithms.core.snapshot.MazeSnapshot;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;

import static com.majortom.algorithms.visualization.impl.controller.MazeSnapshotMapper.*;
import java.net.URL;
import java.util.List;
import java.util.ResourceBundle;
import java.util.function.Consumer;

public final class MazeController extends BaseModuleController<MazeViewState>
        implements AlgorithmSelectionSupport, StructureSnapshotSupport<MazeSnapshot>, SnapshotAlgorithmInputSupport<MazeSnapshot> {

    private enum Operation { GENERATE, SOLVE }

    private final List<String> generators = AlgorithmCatalog.mazeAlgorithms(MazeRole.GENERATOR, MazeModel.ARRAY);
    private final List<String> arrayPathfinders = AlgorithmCatalog.mazeAlgorithms(MazeRole.PATHFINDER, MazeModel.ARRAY);

    private int size = 51;
    private GridMaze generatedMaze;
    private MazeSnapshot algorithmResultSnapshot;
    private StructureSnapshot<MazeSnapshot> algorithmInputSnapshot;
    private boolean solving;
    private Operation selectedOperation = Operation.GENERATE;
    private boolean structureSelectionEnabled = true;
    private GridPoint algorithmSelectedCell;
    private Consumer<CellSelection> selectionListener = ignored -> { };
    private Consumer<String> algorithmSelectionListener = ignored -> { };
    private Runnable algorithmInputSourceListener = () -> { };
    private AlgorithmSelectorBinder generatorBinder;
    private AlgorithmSelectorBinder pathfinderBinder;

    @FXML private ComboBox<String> generatorSelector;
    @FXML private ComboBox<String> pathfinderSelector;
    @FXML private Label generatorTitleLabel;
    @FXML private Label pathfinderTitleLabel;
    @FXML private Label sizeSectionLabel;
    @FXML private Label operationsSectionLabel;
    @FXML private Label sizeLabel;
    @FXML private Label sizeValueLabel;
    @FXML private Label operationHintLabel;
    @FXML private Slider sizeSlider;
    @FXML private Button buildBtn;
    @FXML private Button solveBtn;
    @FXML private Button applySizeBtn;
    @FXML private Button applyResultBtn;
    @FXML private Button resetMazeBtn;

    public MazeController(RenderContext renderContext) {
        super(new MazeVisualizer(), new MazePresenter(), "/fxml/MazeControls.fxml", renderContext);
        renderEmpty();
    }

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        super.initialize(location, resources);
        bindSelectors();
        sizeSlider.valueProperty().addListener((observable, oldValue, newValue) -> {
            int next = normalizeOdd(newValue.intValue());
            sizeValueLabel.setText(next + " x " + next);
        });
        sizeValueLabel.setText(size + " x " + size);
        mazeVisualizer().setSelectionListener(this::handleCellSelection);
        EffectUtils.applyDynamicEffect(buildBtn, solveBtn, applySizeBtn, applyResultBtn, resetMazeBtn);
        updateControlState();
    }

    @Override
    protected AlgorithmRunRequest<MazeViewState> prepareAlgorithmRun() {
        if (isRunning()) {
            return null;
        }
        if (selectedOperation == Operation.SOLVE) {
            return prepareSolveRun();
        }
        return prepareGenerateRun();
    }

    @Override
    public boolean selectAlgorithm(String algorithmId) {
        if (isRunning()) {
            return false;
        }
        if (generators.contains(algorithmId)) {
            boolean selected = selectAlgorithm(generatorSelector, generators, algorithmId);
            if (selected) {
                selectedOperation = Operation.GENERATE;
                updateControlState();
                notifyAlgorithmSelection();
                notifyAlgorithmInputSourceChanged();
            }
            return selected;
        }
        if (arrayPathfinders.contains(algorithmId)) {
            boolean selected = selectAlgorithm(pathfinderSelector, arrayPathfinders, algorithmId);
            if (selected) {
                selectedOperation = Operation.SOLVE;
                updateControlState();
                notifyAlgorithmSelection();
                notifyAlgorithmInputSourceChanged();
            }
            return selected;
        }
        return false;
    }

    @Override
    public List<String> algorithmIds() {
        List<String> result = new java.util.ArrayList<>();
        result.addAll(generators);
        result.addAll(arrayPathfinders);
        return List.copyOf(result);
    }

    @Override
    public String selectedAlgorithmId() {
        if (selectedOperation == Operation.SOLVE && !arrayPathfinders.isEmpty()) {
            return selectedId(pathfinderSelector, arrayPathfinders);
        }
        if (!generators.isEmpty()) {
            return selectedId(generatorSelector, generators);
        }
        return null;
    }

    @Override
    public void setAlgorithmSelectionListener(Consumer<String> listener) {
        if (listener == null) {
            algorithmSelectionListener = ignored -> { };
        } else {
            algorithmSelectionListener = listener;
        }
        notifyAlgorithmSelection();
    }

    @FXML
    public void handleGenerate() {
        if (isRunning()) {
            return;
        }
        solving = false;
        selectedOperation = Operation.GENERATE;
        algorithmResultSnapshot = null;
        notifyAlgorithmInputSourceChanged();
        updateControlState();
        handleAlgorithmStart();
    }

    @FXML
    public void handleSolve() {
        MazeSnapshot selectedSnapshot = selectedAlgorithmSnapshot();
        GridMaze inputMaze = gridMaze(selectedSnapshot);
        if (isRunning() || inputMaze == null) {
            return;
        }
        solving = true;
        selectedOperation = Operation.SOLVE;
        notifyAlgorithmInputSourceChanged();
        updateControlState();
        handleAlgorithmStart();
    }

    private AlgorithmRunRequest<MazeViewState> prepareGenerateRun() {
        if (generators.isEmpty()) {
            return null;
        }
        solving = false;
        algorithmResultSnapshot = null;
        String id = selectedId(generatorSelector, generators);
        MazeDimensions dimensions = new MazeDimensions(size, size);
        Maze input = new Maze(dimensions, MazeEndpointPolicy.random());
        MazeEndpoints endpoints = input.generationEndpoints();
        MazeGenerationInput runInput = new MazeGenerationInput(dimensions, endpoints);
        var descriptor = AlgorithmCatalog.descriptor(
                moduleId(), AlgorithmTypeSignature.of(Boolean.class), id);
        MazeDimensions capturedDimensions = dimensions;
        return new AlgorithmRunRequest<>(
                descriptor,
                new AlgorithmInput(AlgorithmInputSource.PRESET, runInput, null),
                () -> input,
                () -> new MazeEventReducer(
                        capturedDimensions.rows(), capturedDimensions.columns(), endpoints));
    }

    private AlgorithmRunRequest<MazeViewState> prepareSolveRun() {
        if (arrayPathfinders.isEmpty()) {
            return null;
        }
        MazeSnapshot inputSnapshot = selectedAlgorithmSnapshot();
        GridMaze inputMaze = gridMaze(inputSnapshot);
        if (inputMaze == null) {
            return null;
        }
        solving = true;
        String id = selectedId(pathfinderSelector, arrayPathfinders);
        var descriptor = AlgorithmCatalog.descriptor(
                moduleId(), AlgorithmTypeSignature.of(Boolean.class), id);
        MazeSnapshot capturedSnapshot = inputSnapshot;
        GridMaze capturedMaze = inputMaze;
        return new AlgorithmRunRequest<>(
                descriptor,
                new AlgorithmInput(algorithmInputSource(), capturedSnapshot, null),
                () -> new Maze(capturedMaze),
                () -> new MazeEventReducer(capturedSnapshot));
    }

    @FXML
    private void handleApplyAlgorithmResult() {
        if (isRunning() || algorithmResultSnapshot == null) {
            return;
        }
        MazeSnapshot result = algorithmResultSnapshot;
        applyStructureState(result, false);
        algorithmInputSnapshot = null;
        algorithmResultSnapshot = null;
        notifyAlgorithmInputSourceChanged();
        updateControlState();
        refreshStatsDisplay();
        logI18n("message.maze.result_applied");
    }

    @FXML
    private void handleApplySize() {
        invalidateExecutionForInputChange();
        size = normalizeOdd((int) sizeSlider.getValue());
        sizeSlider.setValue(size);
        generatedMaze = null;
        algorithmResultSnapshot = null;
        solving = false;
        selectedOperation = Operation.GENERATE;
        notifyAlgorithmInputSourceChanged();
        clearCellSelection();
        renderEmpty();
        updateControlState();
        refreshStatsDisplay();
        logI18n("message.maze.size_set", size, size);
    }

    @FXML
    private void handleResetMaze() {
        reset();
        logI18n("message.maze.reset");
    }

    @Override
    protected void onAlgorithmFinished(AlgorithmInput input, ExecutionResult result) {
        super.onAlgorithmFinished(input, result);
        Object output = result.output().orElse(null);
        if (output instanceof GridMaze generated) {
            algorithmResultSnapshot = snapshot(generated);
            if (!arrayPathfinders.isEmpty()) {
                selectedOperation = Operation.SOLVE;
            }
            notifyAlgorithmInputSourceChanged();
            renderViewState(completedViewState(algorithmResultSnapshot, java.util.Set.of()));
        } else if (output instanceof List<?> pathValues) {
            List<GridPoint> path = pathValues.stream().map(GridPoint.class::cast).toList();
            MazeSnapshot inputSnapshot = input.data() instanceof MazeSnapshot snapshot
                    ? snapshot : selectedAlgorithmSnapshot();
            renderViewState(completedViewState(inputSnapshot, new java.util.LinkedHashSet<>(path)));
        }
        updateControlState();
        algorithmLogI18n("message.execution.finished");
    }

    @Override
    protected String formatStatsMessage() {
        String mode = "Generation";
        if (solving) {
            mode = "Pathfinding";
        }
        return String.format("%s | %s | %s",
                I18N.text("stats.maze.mode", mode),
                formatMetric("stats.action", mazeActionCount()),
                I18N.text("stats.maze.scale", size, size));
    }

    private long mazeActionCount() {
        return stats.metric(MetricKeys.NODES_VISITED) + stats.metric(MetricKeys.EDGES_EXAMINED) + stats.metric(MetricKeys.BACKTRACKS);
    }

    @Override
    protected Object structureMemoryRoot() {
        return generatedMaze != null ? generatedMaze : mazeSnapshot();
    }

    @Override
    protected void onResetData() {
        generatedMaze = null;
        algorithmResultSnapshot = null;
        algorithmInputSnapshot = null;
        solving = false;
        selectedOperation = Operation.GENERATE;
        clearCellSelection();
        renderEmpty();
        updateControlState();
        notifyAlgorithmInputSourceChanged();
    }

    private void renderEmpty() {
        renderStructureState(MazeViewState.empty(size, size));
    }

    @Override
    public StructureSnapshot<MazeSnapshot> captureStructureSnapshot() {
        return StructureSnapshot.create(moduleId(), mazeSnapshot());
    }

    @Override
    public void restoreStructureSnapshot(StructureSnapshot<MazeSnapshot> snapshot) {
        if (!moduleId().equals(snapshot.moduleId())) {
            throw new IllegalArgumentException("snapshot belongs to module " + snapshot.moduleId());
        }
        invalidateExecutionForStructureChange();
        algorithmResultSnapshot = null;
        applyStructureState(snapshot.state(), true);
        refreshStatsDisplay();
        notifyAlgorithmInputSourceChanged();
    }

    @Override
    public void useSnapshotAsAlgorithmInput(StructureSnapshot<MazeSnapshot> snapshot) {
        if (!moduleId().equals(snapshot.moduleId())) {
            throw new IllegalArgumentException("snapshot belongs to module " + snapshot.moduleId());
        }
        algorithmResultSnapshot = null;
        algorithmInputSnapshot = snapshot;
        invalidateExecutionForInputChange();
        updateControlState();
        notifyAlgorithmInputSourceChanged();
    }

    @Override
    public void useCurrentStructureAsAlgorithmInput() {
        algorithmResultSnapshot = null;
        algorithmInputSnapshot = null;
        invalidateExecutionForInputChange();
        updateControlState();
        notifyAlgorithmInputSourceChanged();
    }

    @Override
    public String algorithmInputSnapshotId() {
        if (algorithmInputSnapshot == null) {
            return null;
        } else {
            return algorithmInputSnapshot.id();
        }
    }

    @Override
    public AlgorithmInputSource algorithmInputSource() {
        if (selectedOperation == Operation.GENERATE || algorithmResultSnapshot != null) {
            return AlgorithmInputSource.PRESET;
        }
        return SnapshotAlgorithmInputSupport.super.algorithmInputSource();
    }

    @Override
    public void setAlgorithmInputSourceListener(Runnable listener) {
        algorithmInputSourceListener = listener == null ? () -> { } : listener;
        notifyAlgorithmInputSourceChanged();
    }

    @Override
    protected boolean algorithmInputTracksCurrentStructure() {
        return algorithmInputSnapshot == null;
    }

    @Override
    protected void restoreAlgorithmState() {
        if (latestViewState() != null) {
            super.restoreAlgorithmState();
            return;
        }
        renderViewState(viewState(selectedAlgorithmSnapshot()));
    }

    @Override
    public void previewStructureSnapshot(StructureSnapshot<MazeSnapshot> snapshot) {
        if (!moduleId().equals(snapshot.moduleId())) {
            throw new IllegalArgumentException("snapshot belongs to module " + snapshot.moduleId());
        }
        clearCellSelection();
        renderPreviewState(viewState(snapshot.state()));
    }

    @Override
    public String describeStructureSnapshot(MazeSnapshot state) {
        long openCells = state.openCells().stream().filter(Boolean::booleanValue).count();
        return I18N.text("snapshot.maze.detail", state.rows(), state.columns(), openCells);
    }

    @Override
    public String snapshotPrimaryCount(MazeSnapshot state) {
        return Integer.toString(state.rows() * state.columns());
    }

    @Override
    public String snapshotSecondaryCount(MazeSnapshot state) {
        long openCells = state.openCells().stream().filter(Boolean::booleanValue).count();
        return Long.toString(openCells);
    }

    private MazeSnapshot mazeSnapshot() {
        if (generatedMaze != null) {
            return new MazeSnapshot(generatedMaze.rows(), generatedMaze.columns(), generatedMaze.openCells(),
                    cell(generatedMaze.entrance()), cell(generatedMaze.exit()));
        }
        MazeViewState latest = latestStructureState();
        if (latest == null) latest = MazeViewState.empty(size, size);
        return new MazeSnapshot(latest.rows(), latest.columns(), latest.openCells(),
                cell(latest.entrance()), cell(latest.exit()));
    }

    private MazeSnapshot selectedAlgorithmSnapshot() {
        if (algorithmResultSnapshot != null) {
            return algorithmResultSnapshot;
        }
        if (algorithmInputSnapshot == null) {
            return mazeSnapshot();
        } else {
            return algorithmInputSnapshot.state();
        }
    }

    private void applyStructureState(MazeSnapshot state, boolean render) {
        size = state.rows();
        if (sizeSlider != null) {
            sizeSlider.setValue(Math.max(sizeSlider.getMin(), Math.min(sizeSlider.getMax(), size)));
        }
        if (sizeValueLabel != null) {
            sizeValueLabel.setText(size + " x " + state.columns());
        }
        generatedMaze = gridMaze(state);
        solving = false;
        MazeViewState view = viewState(state);
        if (render) {
            renderStructureState(view);
        } else {
            storeStructureState(view);
        }
        updateControlState();
    }

    public void setSelectionListener(Consumer<CellSelection> listener) {
        if (listener == null) {
            selectionListener = ignored -> { };
        } else {
            selectionListener = listener;
        }
    }

    public void setStructureSelectionEnabled(boolean enabled) {
        if (structureSelectionEnabled != enabled) {
            clearCellSelection();
        }
        structureSelectionEnabled = enabled;
    }

    private void handleCellSelection(GridPoint point) {
        requestPresentationRender();
        if (point == null) return;
        MazeViewState state;
        if (structureSelectionEnabled) {
            state = latestStructureState();
        } else {
            state = latestViewState();
        }
        if (state == null || point.row() < 0 || point.row() >= state.rows()
                || point.column() < 0 || point.column() >= state.columns()) {
            clearCellSelection();
            return;
        }
        String cellState = cellState(state, point);
        if (!structureSelectionEnabled) {
            algorithmSelectedCell = point;
        }
        selectionListener.accept(new CellSelection(point.row(), point.column(), cellState));
    }

    @Override
    protected void onPresentationStateChanged(MazeViewState state) {
        if (structureSelectionEnabled || algorithmSelectedCell == null) {
            return;
        }
        GridPoint point = algorithmSelectedCell;
        if (point.row() < 0 || point.row() >= state.rows()
                || point.column() < 0 || point.column() >= state.columns()) {
            clearCellSelection();
            return;
        }
        mazeVisualizer().showSelection(point);
        requestPresentationRender();
        selectionListener.accept(new CellSelection(point.row(), point.column(), cellState(state, point)));
    }

    private String cellState(MazeViewState state, GridPoint point) {
        if (point.equals(state.entrance())) return "ENTRANCE";
        if (point.equals(state.exit())) return "EXIT";
        int index = point.row() * state.columns() + point.column();
        if (state.openCells().get(index)) {
            return "OPEN";
        } else {
            return "WALL";
        }
    }

    private void clearCellSelection() {
        algorithmSelectedCell = null;
        mazeVisualizer().clearSelection();
        requestPresentationRender();
        selectionListener.accept(null);
    }

    private MazeVisualizer mazeVisualizer() {
        return (MazeVisualizer) visualizer;
    }

    public record CellSelection(int row, int column, String state) {
    }

    /** Frozen dimensions and resolved endpoints for a generation run. */
    public record MazeGenerationInput(MazeDimensions dimensions, MazeEndpoints endpoints) {
    }

    @Override
    protected void setupI18n() {
        if (generatorTitleLabel != null) generatorTitleLabel.textProperty().bind(I18N.createStringBinding("label.maze.generator"));
        if (pathfinderTitleLabel != null) pathfinderTitleLabel.textProperty().bind(I18N.createStringBinding("label.maze.solver"));
        if (sizeSectionLabel != null) sizeSectionLabel.textProperty().bind(I18N.createStringBinding("label.maze.size"));
        if (sizeLabel != null) sizeLabel.textProperty().bind(I18N.createStringBinding("label.maze.size"));
        if (operationsSectionLabel != null) {
            operationsSectionLabel.textProperty().bind(I18N.createStringBinding("label.panel.operations"));
        }
        if (operationHintLabel != null) {
            operationHintLabel.textProperty().bind(I18N.createStringBinding("label.maze.operation_hint"));
        }
        if (buildBtn != null) buildBtn.textProperty().bind(I18N.createStringBinding("action.maze.build"));
        if (solveBtn != null) solveBtn.textProperty().bind(I18N.createStringBinding("action.maze.solve"));
        if (applySizeBtn != null) applySizeBtn.textProperty().bind(I18N.createStringBinding("action.maze.apply_size"));
        if (applyResultBtn != null) applyResultBtn.textProperty().bind(I18N.createStringBinding("action.maze.apply_result"));
        if (resetMazeBtn != null) resetMazeBtn.textProperty().bind(I18N.createStringBinding("action.maze.reset"));
    }

    @Override
    protected String moduleId() {
        return StructureIds.MAZE;
    }

    private void bindSelectors() {
        generatorBinder = new AlgorithmSelectorBinder(generatorSelector, () -> generators, id -> {
            if (id == null || isRunning()) return;
            selectedOperation = Operation.GENERATE;
            updateControlState();
            notifyAlgorithmSelection();
            notifyAlgorithmInputSourceChanged();
        });
        pathfinderBinder = new AlgorithmSelectorBinder(pathfinderSelector, () -> arrayPathfinders, id -> {
            if (id == null || isRunning()) return;
            selectedOperation = Operation.SOLVE;
            updateControlState();
            notifyAlgorithmSelection();
            notifyAlgorithmInputSourceChanged();
        });
        generatorSelector.showingProperty().addListener((observable, oldValue, showing) -> {
            if (showing && !isRunning()) {
                selectedOperation = Operation.GENERATE;
                updateControlState();
                notifyAlgorithmSelection();
                notifyAlgorithmInputSourceChanged();
            }
        });
        pathfinderSelector.showingProperty().addListener((observable, oldValue, showing) -> {
            if (showing && !isRunning()) {
                selectedOperation = Operation.SOLVE;
                updateControlState();
                notifyAlgorithmSelection();
                notifyAlgorithmInputSourceChanged();
            }
        });
        FxDispatch.defer(this::selectFirstAlgorithms);
    }

    private void selectFirstAlgorithms() {
        generatorBinder.refresh();
        pathfinderBinder.refresh();
        selectedOperation = Operation.GENERATE;
        notifyAlgorithmSelection();
        notifyAlgorithmInputSourceChanged();
    }

    private void notifyAlgorithmSelection() {
        algorithmSelectionListener.accept(selectedAlgorithmId());
    }

    private void notifyAlgorithmInputSourceChanged() {
        algorithmInputSourceListener.run();
    }

    private String selectedId(ComboBox<String> comboBox, List<String> ids) {
        if (ids.isEmpty()) {
            throw new IllegalArgumentException("algorithm id list must not be empty");
        }
        if (comboBox == null) {
            return ids.getFirst();
        }
        String selected = comboBox.getSelectionModel().getSelectedItem();
        return ids.contains(selected) ? selected : ids.getFirst();
    }

    private boolean selectAlgorithm(ComboBox<String> comboBox, List<String> ids, String algorithmId) {
        if (!ids.contains(algorithmId)) return false;
        if (comboBox == generatorSelector) return generatorBinder.select(algorithmId);
        if (comboBox == pathfinderSelector) return pathfinderBinder.select(algorithmId);
        return false;
    }

    private void updateControlState() {
        boolean solveAvailable = gridMaze(selectedAlgorithmSnapshot()) != null;
        pathfinderSelector.setDisable(false);
        solveBtn.setDisable(!solveAvailable);
        if (applyResultBtn != null) {
            applyResultBtn.setDisable(isRunning() || algorithmResultSnapshot == null);
        }
        if (startBtn != null) {
            startBtn.setDisable(selectedOperation == Operation.SOLVE && !solveAvailable);
        }
    }

    private int normalizeOdd(int value) {
        if (value % 2 == 0) return value + 1;
        return value;
    }
}
