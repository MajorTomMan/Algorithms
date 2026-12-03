package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.algorithm.graph.model.City;
import com.majortom.algorithms.algorithm.graph.impl.ShortestPath;
import com.majortom.algorithms.core.statistics.MetricKeys;
import com.majortom.algorithms.core.metadata.StructureIds;
import com.majortom.algorithms.core.metadata.GraphDirection;
import com.majortom.algorithms.core.registry.AlgorithmTypeSignature;
import com.majortom.algorithms.visualization.render.runtime.RenderContext;
import com.majortom.algorithms.visualization.render.fx.FxDispatch;

import com.majortom.algorithms.core.registry.AlgorithmDescriptor;
import com.majortom.algorithms.core.snapshot.GraphSnapshot;
import com.majortom.algorithms.core.snapshot.StructureSnapshot;
import com.majortom.algorithms.structure.graph.Edge;
import com.majortom.algorithms.structure.graph.Vertex;
import com.majortom.algorithms.structure.graph.Graph;
import com.majortom.algorithms.structure.graph.GraphStructure;
import com.majortom.algorithms.utils.EffectUtils;
import com.majortom.algorithms.visualization.algorithm.AlgorithmCatalog;
import com.majortom.algorithms.visualization.execution.AlgorithmInput;
import com.majortom.algorithms.visualization.execution.AlgorithmResultPresentation;
import com.majortom.algorithms.visualization.execution.AlgorithmRunRequest;
import com.majortom.algorithms.visualization.impl.visualizer.GraphVisualizer;
import com.majortom.algorithms.visualization.impl.visualizer.presenter.GraphPresenter;
import com.majortom.algorithms.visualization.international.I18N;
import com.majortom.algorithms.visualization.module.AlgorithmSelectionSupport;
import com.majortom.algorithms.visualization.runtime.VisualValue;
import com.majortom.algorithms.visualization.runtime.graph.GraphEventReducer;
import com.majortom.algorithms.visualization.runtime.graph.GraphViewState;
import com.majortom.algorithms.visualization.structure.SnapshotAlgorithmInputSupport;
import com.majortom.algorithms.visualization.structure.StructureSnapshotSupport;
import com.majortom.algorithms.visualization.structure.RuntimeValueTypeSupport;
import com.majortom.algorithms.visualization.structure.AlgorithmInputSource;
import com.majortom.algorithms.visualization.runtime.value.ValueAdapter;
import com.majortom.algorithms.visualization.runtime.value.ValueAdapters;
import javafx.collections.FXCollections;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;

import com.majortom.algorithms.visualization.impl.controller.GraphBatchParser.GraphBatch;
import java.net.URL;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.ResourceBundle;
import java.util.function.Consumer;

/**
 * 图模块的工作台控制器：分离用户可编辑的图与某次算法的运行副本。
 *
 * <p>工作区同时持有 directedGraph / undirectedGraph，两者方向在创建时固定。
 * runtimeValueType 由 ValueAdapters 决定；AlgorithmCatalog 按顶点 Class
 * 查询算法，而不是按城市中文显示名称查询。
 *
 * <p>运行时读取 selectedAlgorithmSnapshot，再用 Graph.fromSnapshot
 * 创建隔离 inputGraph；{@link #prepareAlgorithmRun()} 把统一运行计划
 * 交给 BaseController 的执行会话。若算法带 @AlgorithmInitialize，
 * 空图也可启动，并通过 GraphStructureEvent.Reset 影响事件回放，
 * 不会直接替换用户编辑区里的原始图。
 *
 * <p>GraphEventReducer 把事件变成不可变 GraphViewState；
 * GraphPresenter 决定是否重算布局；GraphVisualizer 专门管理 JavaFX 图元。
 * 因此不要在本类遍历算法步骤时直接操控可视顶点或 ELK。
 *
 * <p>顶点业务值与 Vertex.long ID 不同：手工选择含重复值的节点应使用
 * 图节点 ID，平行边必须保留各自独立的边 ID。
 */
public final class GraphController extends BaseModuleController<GraphViewState>
        implements AlgorithmSelectionSupport, StructureSnapshotSupport<GraphSnapshot<Object>>,
        SnapshotAlgorithmInputSupport<GraphSnapshot<Object>>, RuntimeValueTypeSupport {

    private Graph<Object> undirectedGraph;
    private Graph<Object> directedGraph;
    private GraphDirection activeDirection = GraphDirection.UNDIRECTED;
    private List<String> algorithmIds = List.of();
    private StructureSnapshot<GraphSnapshot<Object>> algorithmInputSnapshot;
    private Class<?> runtimeValueType = Integer.class;
    private ValueAdapter<Object> valueAdapter = ValueAdapters.requireObjectAdapter(Integer.class);
    private Consumer<String> algorithmSelectionListener = ignored -> { };
    private AlgorithmSelectorBinder algorithmBinder;
    private final GraphRouteControls routeControls;
    private final GraphSelectionSupport selectionSupport;

    @FXML private Label structureLabel;
    @FXML private ComboBox<String> structureSelector;
    @FXML private Label algorithmLabel;
    @FXML private Label executionSectionLabel;
    @FXML private ComboBox<String> algorithmSelector;
    @FXML private Label nodeOperationsLabel;
    @FXML private Label edgeOperationsLabel;
    @FXML private Label traversalLabel;
    @FXML private TextField nodeField;
    @FXML private TextField fromField;
    @FXML private TextField toField;
    @FXML private TextField weightField;
    @FXML private Button addNodeBtn;
    @FXML private Button deleteNodeBtn;
    @FXML private Button addEdgeBtn;
    @FXML private Button deleteEdgeBtn;
    @FXML private Button setWeightBtn;
    @FXML private Button runBtn;
    @FXML private VBox routeOptions;
    @FXML private Label routeSourceLabel;
    @FXML private Label routeDirectionLabel;
    @FXML private Label routeFromLabel;
    @FXML private Label routeToLabel;
    @FXML private Label routeInputHint;
    @FXML private ComboBox<String> routeSourceSelector;
    @FXML private ComboBox<String> routeDirectionSelector;
    @FXML private ComboBox<City> routeFromSelector;
    @FXML private ComboBox<City> routeToSelector;

    public GraphController(RenderContext renderContext) {
        super(new GraphVisualizer(), new GraphPresenter(), "/fxml/GraphControls.fxml", renderContext);
        undirectedGraph = GraphDataFactory.randomGraph(runtimeValueType, 10, 16, GraphDirection.UNDIRECTED);
        directedGraph = GraphDataFactory.randomGraph(runtimeValueType, 10, 16, GraphDirection.DIRECTED);
        routeControls = new GraphRouteControls(new GraphRouteControls.Host() {
            @Override public ComboBox<String> routeSourceSelector() { return GraphController.this.routeSourceSelector; }
            @Override public ComboBox<String> routeDirectionSelector() { return GraphController.this.routeDirectionSelector; }
            @Override public ComboBox<City> routeFromSelector() { return GraphController.this.routeFromSelector; }
            @Override public ComboBox<City> routeToSelector() { return GraphController.this.routeToSelector; }
            @Override public VBox routeOptions() { return GraphController.this.routeOptions; }
            @Override public Label routeInputHint() { return GraphController.this.routeInputHint; }
            @Override public StructureSnapshot<GraphSnapshot<Object>> algorithmInputSnapshot() {
                return GraphController.this.algorithmInputSnapshot;
            }
            @Override public GraphSnapshot<Object> selectedAlgorithmSnapshot() {
                return GraphController.this.selectedAlgorithmSnapshot();
            }
            @Override public String selectedAlgorithmId() { return GraphController.this.selectedAlgorithmId(); }
            @Override public ReadOnlyBooleanProperty runningProperty() { return GraphController.this.runningProperty(); }
            @Override public void invalidateExecutionForInputChange() {
                GraphController.this.invalidateExecutionForInputChange();
            }
            @Override public void showAlgorithmState() { GraphController.this.showAlgorithmState(); }
            @Override public void setVisibleManaged(Node node, boolean visible) {
                GraphController.this.setVisibleManaged(node, visible);
            }
            @Override public void localizeChoiceCells(ComboBox<String> selector,
                    java.util.function.Function<String, String> displayName) {
                GraphController.this.localizeChoiceCells(selector, displayName);
            }
        });
        selectionSupport = new GraphSelectionSupport(new GraphSelectionSupport.Host() {
            @Override public Graph<Object> currentGraph() { return GraphController.this.currentGraph(); }
            @Override public GraphSnapshot<Object> selectedAlgorithmSnapshot() {
                return GraphController.this.selectedAlgorithmSnapshot();
            }
            @Override public GraphViewState latestViewState() { return GraphController.this.latestViewState(); }
            @Override public GraphVisualizer visualizer() { return GraphController.this.graphVisualizer(); }
            @Override public TextField nodeField() { return GraphController.this.nodeField; }
            @Override public TextField fromField() { return GraphController.this.fromField; }
            @Override public TextField toField() { return GraphController.this.toField; }
            @Override public TextField weightField() { return GraphController.this.weightField; }
            @Override public String formatNode(Object value) { return GraphController.this.formatNode(value); }
            @Override public Vertex<Object> uniqueVertexFromInput(Graph<Object> graph, String text) {
                return GraphController.this.uniqueVertexFromInput(graph, text);
            }
            @Override public void requestPresentationRender() {
                GraphController.this.requestPresentationRender();
            }
            @Override public void logI18n(String key, Object... arguments) {
                GraphController.this.logI18n(key, arguments);
            }
            @Override public void appendLog(String message) { GraphController.this.appendLog(message); }
        });
        graphVisualizer().setNodeSelectionListener(selectionSupport::handleVisualNodeSelection);
        graphVisualizer().setEdgeSelectionListener(selectionSupport::handleVisualEdgeSelection);
        refreshAlgorithmIds();
        renderGraph();
    }

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        super.initialize(location, resources);
        routeControls.bind();
        bindSelectors();
        if (weightField != null && weightField.getText().isBlank()) {
            weightField.setText("1");
        }
        EffectUtils.applyDynamicEffect(
                addNodeBtn, deleteNodeBtn, addEdgeBtn,
                deleteEdgeBtn, setWeightBtn, runBtn);
        refreshDirectionControls();
    }

    /**
     * Builds a run plan from a frozen graph snapshot. The execution framework
     * restores the mutable graph before the recorded execution starts, so this
     * controller never shares the editable graph with an algorithm run.
     */
    @Override
    protected AlgorithmRunRequest<GraphViewState> prepareAlgorithmRun() {
        if (!ValueAdapters.canReplay(runtimeValueType)
                && !com.majortom.algorithms.core.metadata.ValueMetadata
                     .describe(runtimeValueType).immutable()) {
            if (!ensureReplayableValue(runtimeValueType)) return null;
        }
        if (isRunning()) return null;
        String algorithmId = selectedAlgorithmId();
        if (algorithmId == null) {
            return null;
        }
        if (ShortestPath.ID.equals(algorithmId)) {
            return routeControls.prepareShortestPathRun();
        }
        AlgorithmDescriptor descriptor = AlgorithmCatalog.graphDescriptor(runtimeValueType, algorithmId);
        GraphSnapshot<Object> inputSnapshot = selectedAlgorithmSnapshot();
        // Algorithms with @AlgorithmInitialize can populate an initially empty input graph.
        // The resulting GraphStructureEvent.Reset is replayed by GraphEventReducer.
        if (inputSnapshot.vertices().isEmpty() && !descriptor.hasInitializer()) {
            return null;
        }
        // A minimum spanning tree is built in a separate graph. Present the original
        // vertices without the source edges, so each emitted EdgeAdded builds the
        // result instead of overlaying it on the input graph.
        GraphSnapshot<Object> presentationSnapshot = inputSnapshot;
        if ("kruskal-minimum-spanning".equals(algorithmId)) {
            presentationSnapshot = new GraphSnapshot<>(
                    GraphDirection.UNDIRECTED, inputSnapshot.vertices(), List.of());
        }
        GraphSnapshot<Object> initialPresentation = presentationSnapshot;
        return new AlgorithmRunRequest<>(descriptor,
                new AlgorithmInput(algorithmInputSource(), inputSnapshot, null),
                () -> Graph.fromSnapshot(inputSnapshot),
                () -> new GraphEventReducer(initialPresentation));
    }

    @Override
    protected AlgorithmResultPresentation presentAlgorithmOutput(
            String algorithmId, AlgorithmInput input, Object output) {
        AlgorithmResultPresentation route = routeControls.presentAlgorithmOutput(input, output);
        return route == null ? super.presentAlgorithmOutput(algorithmId, input, output) : route;
    }

    public boolean usesRoadPreset() {
        return routeControls.usesRoadPreset();
    }

    @Override
    public void setAlgorithmInputSourceListener(Runnable listener) {
        routeControls.setAlgorithmInputSourceListener(listener);
    }

    @Override
    public boolean selectAlgorithm(String algorithmId) {
        if (algorithmId == null || !algorithmIds.contains(algorithmId)) {
            return false;
        }
        if (algorithmBinder != null) {
            algorithmBinder.select(algorithmId);
        }
        notifyAlgorithmSelection();
        return true;
    }

    @Override
    public List<String> algorithmIds() {
        return List.copyOf(algorithmIds);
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
    private void handleAddNode() {
        addNode(nodeField.getText());
    }

    @FXML
    private void handleDeleteNode() {
        deleteNode(nodeField.getText());
    }

    @FXML
    private void handleAddEdge() {
        linkNodes(fromField.getText(), toField.getText());
    }

    @FXML
    private void handleDeleteEdge() {
        Graph<Object> graph = currentGraph();
        Edge<Object> target = selectionSupport.resolveEditEdge(graph);
        if (target == null) return;

        List<Long> previousOrder = selectionSupport.graphEdgeIds(graph);
        int removedIndex = previousOrder.indexOf(target.id());
        if (!executeStructureOperation("remove-edge", () -> graph.removeEdge(target.id()))) return;

        renderGraph();
        selectionSupport.selectGraphEdgeAfterRemoval(previousOrder, removedIndex);
        logI18n("message.graph.edge_deleted", target.from().value(), target.to().value());
    }

    @FXML
    private void handleSetWeight() {
        Double weight = parseWeight(weightField.getText());
        if (weight == null) return;
        Graph<Object> graph = currentGraph();
        Edge<Object> target = selectionSupport.resolveEditEdge(graph);
        if (target == null) return;
        if (executeStructureOperation("set-weight", () -> graph.setWeight(target.id(), weight)))
            renderGraph();
    }

    private void addNode(String text) {
        Object id = parseNode(text);
        GraphStructure<Object> graph = currentGraph();
        if (id == null) {
            return;
        }
        long[] created = new long[1];
        if (!executeStructureOperation("add-vertex", () -> {
            created[0] = graph.addVertex(id).id();
            return null;
        })) {
            return;
        }
        renderGraph();
        graphVisualizer().selectNode(created[0]);
        logI18n("message.graph.node_added", id);
    }

    private void deleteNode(String text) {
        Graph<Object> graph = currentGraph();
        Long selectedNodeId = selectionSupport.structureSelectedNodeId();
        Vertex<Object> target = selectedNodeId == null
                ? uniqueVertexFromInput(graph, text)
                : graph.vertex(selectedNodeId);
        if (target == null) return;

        List<Long> previousOrder = selectionSupport.graphVertexIds(graph);
        int removedIndex = previousOrder.indexOf(target.id());
        if (!executeStructureOperation("remove-vertex", () -> graph.removeVertex(target.id())))
            return;

        renderGraph();
        selectionSupport.selectGraphNodeAfterRemoval(previousOrder, removedIndex);
        logI18n("message.graph.node_deleted", target.value());
    }

    private void linkNodes(String fromText, String toText) {
        Graph<Object> graph = currentGraph();
        Long selectedEdgeId = selectionSupport.structureSelectedEdgeId();
        Edge<Object> chosen = selectedEdgeId == null ? null : graph.edge(selectedEdgeId);
        Vertex<Object> from = chosen == null
                ? uniqueVertexFromInput(graph, fromText) : chosen.from();
        Vertex<Object> to = chosen == null
                ? uniqueVertexFromInput(graph, toText) : chosen.to();
        if (from == null || to == null) return;
        Double weight = parseWeight(weightField.getText());
        if (weight == null) return;

        // Mutations retain the actual vertex identities, not the business values.
        long[] created = new long[1];
        if (!executeStructureOperation("add-edge", () -> {
            created[0] = graph.addEdge(from, to, weight).id();
            return null;
        })) return;

        renderGraph();
        graphVisualizer().selectEdge(created[0]);
        if (graph.isDirected())
            logI18n("message.graph.link.directed", from.value(), to.value(), 1);
        else
            logI18n("message.graph.link.undirected", from.value(), to.value(), 1);
    }

    /** Never resolve a duplicated business value to an arbitrary graph vertex. */
    private Vertex<Object> uniqueVertexFromInput(Graph<Object> graph, String text) {
        // #123 addresses a node by ID, including equal-valued and custom business nodes.
        if (text != null && text.trim().startsWith("#")) {
            try {
                long id = Long.parseLong(text.trim().substring(1).trim());
                Vertex<Object> vertex = graph.vertex(id);
                if (vertex == null) appendLog("找不到节点 ID：" + id);
                return vertex;
            } catch (NumberFormatException error) {
                appendLog("节点 ID 格式无效，请输入 #数字。");
                return null;
            }
        }
        Object value = parseNode(text);
        if (value == null) return null;
        Vertex<Object> result = null;
        for (Vertex<Object> vertex : graph.vertices()) {
            if (!Objects.equals(vertex.value(), value)) continue;
            if (result != null) {
                appendLog("存在同值节点，请在图上通过节点或边 ID 选择具体对象。");
                return null;
            }
            result = vertex;
        }
        if (result == null) logI18n("message.graph.not_found", value);
        return result;
    }

    private String formatNode(Object value) {
        return valueAdapter == null ? ValueAdapters.summary(value) : valueAdapter.format(value);
    }

    private Object parseNode(String text) {
        if (valueAdapter == null) {
            appendLog("该节点类型不支持文本解析，请在图中选择具体节点或边。");
            return null;
        }
        try {
            return valueAdapter.parse(text);
        } catch (RuntimeException exception) {
            logI18n("message.error.invalid_graph_value");
            return null;
        }
    }

    private Double parseWeight(String text) {
        try {
            double weight = Double.parseDouble(text.trim());
            if (!Double.isFinite(weight)) {
                throw new NumberFormatException("non-finite weight");
            }
            return weight;
        } catch (RuntimeException exception) {
            logI18n("message.error.invalid_graph_weight");
            return null;
        }
    }

    private void activateDirection(GraphDirection direction) {
        if (activeDirection == direction) {
            refreshDirectionControls();
            return;
        }
        algorithmInputSnapshot = null;
        invalidateExecutionForInputChange();
        activeDirection = direction;
        clearVisualSelection();
        refreshAlgorithmIds();
        syncStructureSelectorSelection();
        refreshDirectionControls();
        renderGraph();
        refreshStatsDisplay();
    }

    private void renderGraph() {
        renderStructureState(GraphViewState.initial(currentSnapshot()));
        routeControls.refresh(false);
    }

    @Override
    public StructureSnapshot<GraphSnapshot<Object>> captureStructureSnapshot() {
        return StructureSnapshot.create(moduleId(), runtimeValueType, currentSnapshot());
    }

    @Override
    public void restoreStructureSnapshot(StructureSnapshot<GraphSnapshot<Object>> snapshot) {
        requireGraphSnapshot(snapshot);
        GraphSnapshot<Object> state = snapshot.state();
        if (state.direction().isDirected()) {
            directedGraph = Graph.fromSnapshot(state);
            activateDirection(GraphDirection.DIRECTED);
        } else {
            undirectedGraph = Graph.fromSnapshot(state);
            activateDirection(GraphDirection.UNDIRECTED);
        }
        algorithmInputSnapshot = null;
        invalidateExecutionForStructureChange();
        clearVisualSelection();
        renderGraph();
        refreshStatsDisplay();
    }

    @Override
    public void useSnapshotAsAlgorithmInput(StructureSnapshot<GraphSnapshot<Object>> snapshot) {
        requireGraphSnapshot(snapshot);
        GraphSnapshot<Object> state = snapshot.state();
        if (state.direction().isDirected()) {
            activateDirection(GraphDirection.DIRECTED);
        } else {
            activateDirection(GraphDirection.UNDIRECTED);
        }
        algorithmInputSnapshot = snapshot;
        routeControls.useWorkbenchRoadSource();
        invalidateExecutionForInputChange();
        routeControls.refresh(true);
    }

    @Override
    public void useCurrentStructureAsAlgorithmInput() {
        algorithmInputSnapshot = null;
        routeControls.useWorkbenchRoadSource();
        invalidateExecutionForInputChange();
        routeControls.refresh(true);
    }

    @Override
    public String algorithmInputSnapshotId() {
        if (algorithmInputSnapshot == null) {
            return null;
        }
        return algorithmInputSnapshot.id();
    }

    @Override
    public AlgorithmInputSource algorithmInputSource() {
        return routeControls.algorithmInputSource();
    }

    @Override
    protected boolean algorithmInputTracksCurrentStructure() {
        return algorithmInputSnapshot == null && !usesRoadPreset();
    }

    @Override
    protected void restoreAlgorithmState() {
        if (latestViewState() != null) {
            super.restoreAlgorithmState();
            return;
        }
        if (usesRoadPreset() && routeControls.routePresetSnapshot() != null) {
            renderViewState(GraphViewState.initial(routeControls.routePresetSnapshot()));
        } else {
            renderViewState(GraphViewState.initial(selectedAlgorithmSnapshot()));
        }
    }

    @Override
    public void previewStructureSnapshot(StructureSnapshot<GraphSnapshot<Object>> snapshot) {
        requireGraphSnapshot(snapshot);
        selectionSupport.clearVisualSelection();
        renderPreviewState(GraphViewState.initial(snapshot.state()));
    }

    @Override
    public String describeStructureSnapshot(GraphSnapshot<Object> state) {
        return I18N.text("snapshot.graph.detail", state.vertices().size(), state.edges().size());
    }

    @Override
    public String snapshotPrimaryCount(GraphSnapshot<Object> state) {
        return Integer.toString(state.vertices().size());
    }

    @Override
    public String snapshotSecondaryCount(GraphSnapshot<Object> state) {
        return Integer.toString(state.edges().size());
    }

    @Override
    public String structurePrimaryCount() {
        return Integer.toString(currentGraph().vertexCount());
    }

    @Override
    public String structureSecondaryCount() {
        return Integer.toString(currentGraph().edgeCount());
    }

    @Override
    protected String formatStatsMessage() {
        GraphStructure<Object> graph = currentGraph();
        return String.format("%s | %s | %s",
                I18N.text("stats.graph.nodes", graph.vertexCount()),
                I18N.text("stats.graph.edges", graph.edgeCount()),
                formatMetric("stats.action", stats.metric(MetricKeys.NODES_VISITED)
                        + stats.metric(MetricKeys.EDGES_EXAMINED)));
    }

    @Override
    protected Object structureMemoryRoot() {
        return currentGraph();
    }

    @Override
    protected void onResetData() {
        renderGraph();
    }

    @Override
    protected void setupI18n() {
        if (structureLabel != null) {
            structureLabel.textProperty().bind(I18N.createStringBinding("label.common.structure"));
        }
        if (algorithmLabel != null) {
            algorithmLabel.textProperty().bind(I18N.createStringBinding("label.common.algorithm"));
        }
        if (executionSectionLabel != null) {
            executionSectionLabel.textProperty().bind(I18N.createStringBinding("label.panel.execution"));
        }
        bindLabel(nodeOperationsLabel, "label.graph.node_ops");
        bindLabel(edgeOperationsLabel, "label.graph.edge_ops");
        bindLabel(traversalLabel, "label.panel.execution");
        bindLabel(routeSourceLabel, "label.graph.route.source");
        bindLabel(routeDirectionLabel, "label.graph.route.direction");
        bindLabel(routeFromLabel, "prompt.graph.from");
        bindLabel(routeToLabel, "prompt.graph.to");
        bindPrompt(nodeField, "prompt.graph.node");
        bindPrompt(fromField, "prompt.graph.from");
        bindPrompt(toField, "prompt.graph.to");
        bindPrompt(weightField, "prompt.graph.weight");
        bindButton(addNodeBtn, "action.graph.add");
        bindButton(deleteNodeBtn, "action.graph.delete");
        bindButton(addEdgeBtn, "action.graph.link");
        bindButton(deleteEdgeBtn, "action.graph.delete_edge");
        bindButton(setWeightBtn, "action.graph.set_weight");
        bindButton(runBtn, "action.graph.run");
    }

    @Override
    protected String moduleId() {
        return StructureIds.GRAPH;
    }

    @Override
    public String selectedAlgorithmId() {
        if (algorithmBinder != null) return algorithmBinder.selectedId();
        return algorithmIds.isEmpty() ? null : algorithmIds.getFirst();
    }

    private void bindSelectors() {
        nodeField.textProperty().addListener((ignored, previous, current) -> {
            selectionSupport.handleNodeInputChanged(current);
        });
        javafx.beans.value.ChangeListener<String> edgeInputChanged = (ignored, previous, current) -> {
            selectionSupport.handleEdgeInputChanged(fromField.getText(), toField.getText());
        };
        fromField.textProperty().addListener(edgeInputChanged);
        toField.textProperty().addListener(edgeInputChanged);
        structureSelector.setItems(FXCollections.observableArrayList(
                "label.graph.structure.undirected", "label.graph.structure.directed"));
        localizeChoiceCells(structureSelector, I18N::text);
        algorithmBinder = new AlgorithmSelectorBinder(algorithmSelector, this::algorithmIds,
                ignored -> notifyAlgorithmSelection());
        structureSelector.getSelectionModel().selectedIndexProperty().addListener((observable, previous, current) -> {
            if (current == null || current.intValue() < 0) {
                return;
            }
            if (current.intValue() == 0) {
                activateDirection(GraphDirection.UNDIRECTED);
            } else {
                activateDirection(GraphDirection.DIRECTED);
            }
        });
        FxDispatch.defer(() -> {
            syncStructureSelectorSelection();
            refreshAlgorithmSelector();
        });
    }

    private void refreshDirectionControls() {
        refreshAlgorithmIds();
        refreshAlgorithmSelector();
        setVisibleManaged(weightField, true);
        setVisibleManaged(setWeightBtn, true);
    }

    private void refreshAlgorithmIds() {
        algorithmIds = AlgorithmCatalog.graphAlgorithms(runtimeValueType);
    }

    private void refreshAlgorithmSelector() {
        if (algorithmBinder != null) algorithmBinder.refresh();
        notifyAlgorithmSelection();
    }

    private void notifyAlgorithmSelection() {
        routeControls.refresh(false);
        algorithmSelectionListener.accept(selectedAlgorithmId());
        routeControls.notifyInputSourceChanged();
    }


    private void syncStructureSelectorSelection() {
        if (structureSelector == null) {
            return;
        }
        if (activeDirection == GraphDirection.UNDIRECTED) {
            structureSelector.getSelectionModel().select(0);
        } else {
            structureSelector.getSelectionModel().select(1);
        }
    }

    private void bindLabel(Label label, String key) {
        if (label != null) {
            label.textProperty().bind(I18N.createStringBinding(key));
        }
    }

    private void bindPrompt(TextField field, String key) {
        if (field != null) {
            field.promptTextProperty().bind(I18N.createStringBinding(key));
        }
    }

    private void bindButton(Button button, String key) {
        if (button != null) {
            button.textProperty().bind(I18N.createStringBinding(key));
        }
    }

    private void setVisibleManaged(Node node, boolean visible) {
        if (node == null) {
            return;
        }
        node.setManaged(visible);
        node.setVisible(visible);
    }

    @Override
    protected boolean supportsDataTools() {
        return true;
    }

    @Override
    protected String bulkInputPromptKey() {
        return "prompt.data.bulk.graph";
    }

    @Override
    protected void applyBulkData(String input) {
        GraphBatch batch = GraphBatchParser.parse(input, valueAdapter, runtimeValueType,
                text -> parseBatchInput(text, valueAdapter), this::logI18n);
        if (batch == null) {
            return;
        }
        replaceGraphData(batch, "bulk-replace", "message.data.bulk_applied");
    }

    @Override
    protected boolean canGenerateRandomData() {
        return ValueAdapters.canGenerate(runtimeValueType)
                && ValueAdapters.canGenerateDistinct(runtimeValueType, 1);
    }

    @Override
    protected void randomizeData() {
        int vertices = Math.min(10, ValueAdapters.maxDistinctSamples(runtimeValueType));
        // Parallel edges and self-loops are valid in the unified graph model.
        int edges = vertices == 0 ? 0 : Math.min(16, vertices * 2);
        replaceGraphData(GraphDataFactory.randomGraphBatch(runtimeValueType, vertices, edges,
                activeDirection, new Random()), "randomize", "message.data.randomized");
    }

    private void replaceGraphData(GraphBatch batch, String operationId, String messageKey) {
        Graph<Object> replacement;
        GraphSnapshot<Object> replacementSnapshot;
        try {
            replacementSnapshot = GraphDataFactory.snapshot(batch, activeDirection);
            replacement = Graph.fromSnapshot(replacementSnapshot);
        } catch (IllegalArgumentException exception) {
            logI18n("message.error.bulk_input_invalid");
            return;
        }

        // The replacement is fully validated before changing the live structure.
        if (!executeStructureOperation(operationId, () -> {
            if (activeDirection == GraphDirection.DIRECTED) {
                directedGraph = replacement;
            } else {
                undirectedGraph = replacement;
            }
            return null;
        })) {
            return;
        }
        clearVisualSelection();
        renderGraph();
        refreshStatsDisplay();
        if (!batch.nodes().isEmpty()) {
            graphVisualizer().selectNode(replacementSnapshot.vertices().getFirst().id());
        }
        logI18n(messageKey, batch.nodes().size());
    }

    public void setSelectionListener(Consumer<Selection> listener) {
        selectionSupport.setSelectionListener(listener);
    }

    public void setStructureSelectionEnabled(boolean enabled) {
        selectionSupport.setStructureSelectionEnabled(enabled);
    }

    @Override
    protected void onPresentationStateChanged(GraphViewState state) {
        selectionSupport.onPresentationStateChanged(state);
    }

    private void clearVisualSelection() {
        selectionSupport.clearVisualSelection();
    }

    private GraphVisualizer graphVisualizer() {
        return (GraphVisualizer) visualizer;
    }

    public sealed interface Selection permits NodeSelection, EdgeSelection {
    }

    public record NodeSelection(long id, VisualValue value, int degree) implements Selection {
    }

    public record EdgeSelection(long id, long fromId, long toId,
                                VisualValue fromValue, VisualValue toValue,
                                double weight, boolean directed, VisualValue payload)
            implements Selection {
    }

    /** Build a graph from annotated business objects without a second graph implementation. */
    public <T> void loadBatch(Class<T> nodeType, Object data) {
        loadGraph(nodeType, Graph.from(activeDirection, nodeType, data));
    }

    public void loadBatch(Object data) {
        loadBatch(Object.class, data);
    }

    public <T> void loadGraph(Class<T> nodeType, Graph<T> input) {
        java.util.Objects.requireNonNull(nodeType, "nodeType");
        java.util.Objects.requireNonNull(input, "input");
        for (Vertex<T> vertex : input.vertices()) nodeType.cast(vertex.value());
        Graph<Object> restored = eraseGraph(Graph.fromSnapshot(input.snapshot()));
        runtimeValueType = nodeType;
        valueAdapter = ValueAdapters.supports(nodeType)
                ? ValueAdapters.requireObjectAdapter(nodeType) : null;
        if (restored.direction().isDirected()) directedGraph = restored;
        else undirectedGraph = restored;
        activeDirection = restored.direction();
        algorithmInputSnapshot = null;
        clearVisualSelection();
        refreshAlgorithmIds();
        invalidateExecutionForStructureChange();
        refreshRandomDataButton();
        if (controlPanel != null) {
            refreshDirectionControls();
            syncStructureSelectorSelection();
            renderGraph();
            refreshStatsDisplay();
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> Graph<Object> eraseGraph(Graph<T> graph) {
        return (Graph<Object>) (Graph<?>) graph;
    }

    private Graph<Object> currentGraph() {
        if (activeDirection == GraphDirection.UNDIRECTED) {
            return undirectedGraph;
        }
        return directedGraph;
    }

    private GraphSnapshot<Object> currentSnapshot() {
        return currentGraph().snapshot();
    }

    /**
     * 统一读取算法输入：优先显式选择的已保存快照，否则使用当前图。
     * 该输入值也是回放开始时的参考状态，不能与工作区正在编辑的图混淆。
     */
    private GraphSnapshot<Object> selectedAlgorithmSnapshot() {
        GraphSnapshot<Object> state;
        if (algorithmInputSnapshot == null) {
            state = currentSnapshot();
        } else {
            state = algorithmInputSnapshot.state();
        }
        if (!snapshotMatchesActiveDirection(state)) {
            throw new IllegalStateException("algorithm input graph direction does not match active structure");
        }
        return state;
    }

    private boolean snapshotMatchesActiveDirection(GraphSnapshot<Object> state) {
        return state.direction() == activeDirection;
    }

    private void requireGraphSnapshot(StructureSnapshot<GraphSnapshot<Object>> snapshot) {
        if (!moduleId().equals(snapshot.moduleId())) {
            throw new IllegalArgumentException("snapshot belongs to module " + snapshot.moduleId());
        }
        snapshot.requireValueType(runtimeValueType);
    }

    private Object firstVertexValue(GraphStructure<Object> source) {
        for (Vertex<Object> vertex : source.vertices()) {
            return vertex.value();
        }
        throw new IllegalStateException("graph is empty");
    }

    @Override
    public Class<?> runtimeValueType() {
        return runtimeValueType;
    }

    @Override public boolean hasValues() {
        return undirectedGraph.vertices().iterator().hasNext() || directedGraph.vertices().iterator().hasNext();
    }

    @Override
    public List<Class<?>> supportedValueTypes() {
        return ValueAdapters.supportedTypesFor(GraphStructure.class);
    }

    @Override
    public void setRuntimeValueType(Class<?> valueType) {
        if (!supportedValueTypes().contains(valueType)) {
            throw new IllegalArgumentException("Unsupported Graph value type: " + valueType.getName());
        }
        if (runtimeValueType.equals(valueType)) {
            return;
        }
        ValueAdapter<Object> nextAdapter = ValueAdapters.requireObjectAdapter(valueType);
        runtimeValueType = valueType;
        valueAdapter = nextAdapter;
        refreshRandomDataButton();
        algorithmInputSnapshot = null;
        clearVisualSelection();
        undirectedGraph = new Graph<>(GraphDirection.UNDIRECTED);
        directedGraph = new Graph<>(GraphDirection.DIRECTED);
        refreshAlgorithmIds();
        invalidateExecutionForStructureChange();
        if (controlPanel != null) {
            refreshDirectionControls();
            renderGraph();
            refreshStatsDisplay();
        }
    }

}
