package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.algorithm.graph.impl.ShortestPath;
import com.majortom.algorithms.algorithm.graph.model.City;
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
import com.majortom.algorithms.visualization.runtime.value.ValueAdapter;
import com.majortom.algorithms.visualization.runtime.value.ValueAdapters;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import com.majortom.algorithms.visualization.impl.controller.GraphBatchParser.GraphBatch;
import java.math.BigDecimal;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
 * 创建隔离 inputGraph；{@link #handleAlgorithmStart()} 把 AlgorithmDescriptor.invoke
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

    private static final String WORKBENCH_INPUT = "workbench";
    private static final List<String> ROAD_SOURCES = List.of(
            WORKBENCH_INPUT, "province", "city", "district", "mixed", "demo");

    private Graph<Object> undirectedGraph;
    private Graph<Object> directedGraph;
    private GraphDirection activeDirection = GraphDirection.UNDIRECTED;
    private List<String> algorithmIds = List.of();
    private StructureSnapshot<GraphSnapshot<Object>> algorithmInputSnapshot;
    private Class<?> runtimeValueType = Integer.class;
    private ValueAdapter<Object> valueAdapter = ValueAdapters.requireObjectAdapter(Integer.class);
    private boolean structureSelectionEnabled = true;
    private Long algorithmSelectedNodeId;
    private Long algorithmSelectedEdgeId;
    private Long structureSelectedNodeId;
    private Long structureSelectedEdgeId;
    private Consumer<Selection> selectionListener = ignored -> { };
    private Consumer<String> algorithmSelectionListener = ignored -> { };
    private AlgorithmSelectorBinder algorithmBinder;
    private Runnable roadInputListener = () -> {};
    private ShortestPath.RoadDataset roadDataset;
    private GraphSnapshot<City> roadPresetSnapshot;
    private int roadPresetDirection;
    private boolean updatingRouteControls;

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
        graphVisualizer().setNodeSelectionListener(this::handleVisualNodeSelection);
        graphVisualizer().setEdgeSelectionListener(this::handleVisualEdgeSelection);
        refreshAlgorithmIds();
        renderGraph();
    }

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        super.initialize(location, resources);
        bindRouteSelectors();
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
     * 从快照启动独立运行，避免算法或初始化器改变当前可编辑图。
     *
     * <p>带初始化钩子的算法可从空图开始；
     * 运行产生的 Reset/访问事实交由 GraphEventReducer 解释，而不是在这里
     * 修改 UI 节点。初始化/执行发生在同一个 ExecutionRuntime 会话。
     */
    @Override
    @FXML
    public void handleAlgorithmStart() {
        if (!ValueAdapters.canReplay(runtimeValueType)
                && !com.majortom.algorithms.core.metadata.ValueMetadata
                     .describe(runtimeValueType).immutable()) {
            if (!ensureReplayableValue(runtimeValueType)) return;
        }
        if (isRunning()) {
            return;
        }
        String algorithmId = selectedAlgorithmId();
        if (algorithmId == null) {
            return;
        }
        if (ShortestPath.ID.equals(algorithmId)) {
            runShortestPath();
            return;
        }
        AlgorithmDescriptor descriptor = AlgorithmCatalog.graphDescriptor(runtimeValueType, algorithmId);
        GraphSnapshot<Object> inputSnapshot = selectedAlgorithmSnapshot();
        GraphStructure<Object> inputGraph = Graph.fromSnapshot(inputSnapshot);
        // Algorithms with @AlgorithmInitialize can populate an initially empty input graph.
        // The resulting GraphStructureEvent.Reset is replayed by GraphEventReducer.
        if (inputGraph.isEmpty() && !descriptor.hasInitializer()) {
            return;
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
        startAlgorithm(
                algorithmId,
                inputSnapshot,
                () -> descriptor.invoke(inputGraph),
                () -> new GraphEventReducer(initialPresentation));
    }

    private void runShortestPath() {
        refreshRouteControls(false);
        City from = routeFromSelector.getValue();
        City to = routeToSelector.getValue();
        GraphSnapshot<City> snapshot = routeInputSnapshot();
        if (snapshot == null || from == null || to == null) {
            return;
        }
        Graph<City> inputGraph = Graph.fromSnapshot(snapshot);
        Map<String, String> names = new HashMap<>();
        for (GraphSnapshot.Vertex<City> vertex : snapshot.vertices()) {
            names.put(vertex.value().id(), vertex.value().name());
        }
        startAlgorithm(ShortestPath.ID, snapshot, () -> {
            var result = new ShortestPath().find(inputGraph, from.id(), to.id());
            if (result.isEmpty()) {
                return I18N.text("message.graph.route.unreachable", from.name(), to.name());
            }
            ShortestPath.Route route = result.orElseThrow();
            List<String> stops = new ArrayList<>();
            for (String id : route.cityIds()) {
                stops.add(names.get(id));
            }
            String summary = I18N.text("message.graph.route.result", String.join(" → ", stops),
                    formatRouteDistance(route.distance()), route.legs().size());
            if (route.legs().isEmpty()) {
                return summary;
            }
            List<String> legs = new ArrayList<>();
            for (ShortestPath.Leg leg : route.legs()) {
                String id = leg.roadId();
                if (id == null) {
                    id = "#" + leg.edgeId();
                }
                legs.add(id + " (" + formatRouteDistance(leg.distance()) + ")");
            }
            return summary + "\n" + I18N.text("message.graph.route.legs", String.join(" → ", legs));
        }, () -> new GraphEventReducer(snapshot));
    }

    private static String formatRouteDistance(double distance) {
        return BigDecimal.valueOf(distance).stripTrailingZeros().toPlainString();
    }

    public boolean usesRoadPreset() {
        return ShortestPath.ID.equals(selectedAlgorithmId()) && routeSourceSelector != null
                && routeSourceSelector.getValue() != null
                && !WORKBENCH_INPUT.equals(routeSourceSelector.getValue());
    }

    public void setRoadInputListener(Runnable listener) {
        roadInputListener = Objects.requireNonNull(listener, "listener");
    }

    private void bindRouteSelectors() {
        routeSourceSelector.getItems().setAll(ROAD_SOURCES);
        localizeChoiceCells(routeSourceSelector, id -> I18N.text("label.graph.route.source." + id));
        routeDirectionSelector.getItems().setAll(
                "label.graph.structure.directed", "label.graph.structure.undirected");
        localizeChoiceCells(routeDirectionSelector, I18N::text);
        String initial = System.getenv("ALGORITHMS_ROAD_DATASET");
        if (initial == null || !ROAD_SOURCES.contains(initial)) {
            initial = WORKBENCH_INPUT;
        }
        routeSourceSelector.setValue(initial);
        routeDirectionSelector.getSelectionModel().select(0);
        bindRouteCitySelector(routeFromSelector);
        bindRouteCitySelector(routeToSelector);
        routeOptions.disableProperty().bind(runningProperty());
        routeSourceSelector.valueProperty().addListener((value, before, after) -> {
            roadDataset = null;
            roadPresetSnapshot = null;
            if (!updatingRouteControls) {
                routeSettingsChanged(true);
            }
        });
        routeDirectionSelector.valueProperty().addListener((value, before, after) -> {
            if (!updatingRouteControls && usesRoadPreset()) {
                roadPresetDirection = routeDirectionSelector.getSelectionModel().getSelectedIndex();
                roadPresetSnapshot = null;
                routeSettingsChanged(false);
            }
        });
        routeFromSelector.valueProperty().addListener((value, before, after) -> {
            if (!updatingRouteControls) {
                routeSettingsChanged(false);
            }
        });
        routeToSelector.valueProperty().addListener((value, before, after) -> {
            if (!updatingRouteControls) {
                routeSettingsChanged(false);
            }
        });
        if (!WORKBENCH_INPUT.equals(initial)) {
            routeFromSelector.getProperties().put("defaultId", Objects.toString(System.getenv("ALGORITHMS_ROAD_FROM"), ""));
            routeToSelector.getProperties().put("defaultId", Objects.toString(System.getenv("ALGORITHMS_ROAD_TO"), ""));
        }
    }

    private void bindRouteCitySelector(ComboBox<City> selector) {
        selector.setConverter(new StringConverter<>() {
            @Override public String toString(City city) {
                if (city == null) {
                    return "";
                }
                return city.name() + " · " + city.id();
            }

            @Override public City fromString(String text) {
                return null;
            }
        });
    }

    private void routeSettingsChanged(boolean resetEndpoints) {
        invalidateExecutionForInputChange();
        refreshRouteControls(resetEndpoints);
        showAlgorithmState();
        roadInputListener.run();
    }

    private void useWorkbenchRoadSource() {
        if (routeSourceSelector != null && !WORKBENCH_INPUT.equals(routeSourceSelector.getValue())) {
            updatingRouteControls = true;
            try {
                routeSourceSelector.setValue(WORKBENCH_INPUT);
            } finally {
                updatingRouteControls = false;
            }
        }
    }

    private GraphSnapshot<City> routeInputSnapshot() {
        if (usesRoadPreset()) {
            return roadPresetSnapshot;
        }
        GraphSnapshot<Object> input = selectedAlgorithmSnapshot();
        List<GraphSnapshot.Vertex<City>> vertices = new ArrayList<>();
        for (GraphSnapshot.Vertex<Object> vertex : input.vertices()) {
            vertices.add(new GraphSnapshot.Vertex<>(vertex.id(), City.class.cast(vertex.value())));
        }
        return new GraphSnapshot<>(input.direction(), vertices, input.edges());
    }

    private void refreshRouteControls(boolean resetEndpoints) {
        if (routeOptions == null) {
            return;
        }
        boolean shortestPath = ShortestPath.ID.equals(selectedAlgorithmId());
        setVisibleManaged(routeOptions, shortestPath);
        if (!shortestPath) {
            return;
        }
        boolean preset = usesRoadPreset();
        updatingRouteControls = true;
        try {
            routeDirectionSelector.setDisable(!preset);
            GraphSnapshot<City> input;
            try {
                if (preset) {
                    routeDirectionSelector.getSelectionModel().select(roadPresetDirection);
                    if (roadDataset == null) {
                        roadDataset = ShortestPath.loadDataset(routeSourceSelector.getValue());
                    }
                    if (roadPresetSnapshot == null) {
                        GraphDirection direction = GraphDirection.DIRECTED;
                        if (routeDirectionSelector.getSelectionModel().getSelectedIndex() == 1) {
                            direction = GraphDirection.UNDIRECTED;
                        }
                        roadPresetSnapshot = roadDataset.createGraph(direction).snapshot();
                    }
                } else {
                    int index = 1;
                    if (selectedAlgorithmSnapshot().direction().isDirected()) {
                        index = 0;
                    }
                    routeDirectionSelector.getSelectionModel().select(index);
                }
                input = routeInputSnapshot();
            } catch (RuntimeException error) {
                routeInputHint.setText(I18N.text("message.graph.route.load_failed", error.getMessage()));
                routeFromSelector.getItems().clear();
                routeFromSelector.setValue(null);
                routeToSelector.getItems().clear();
                routeToSelector.setValue(null);
                return;
            }
            List<City> cities = new ArrayList<>();
            for (GraphSnapshot.Vertex<City> vertex : input.vertices()) {
                cities.add(vertex.value());
            }
            String from = null;
            String to = null;
            if (preset) {
                from = roadDataset.fromId();
                to = roadDataset.toId();
            }
            updateRouteCitySelector(routeFromSelector, cities, from, 0, resetEndpoints);
            updateRouteCitySelector(routeToSelector, cities, to, Math.min(1, cities.size() - 1), resetEndpoints);
            String hint = "message.graph.route.current";
            if (cities.isEmpty()) {
                hint = "message.graph.route.empty";
            } else if (preset) {
                hint = "message.graph.route.preset";
            } else if (algorithmInputSnapshot != null) {
                hint = "message.graph.route.snapshot";
            }
            routeInputHint.setText(I18N.text(hint));
        } finally {
            updatingRouteControls = false;
        }
    }

    private void updateRouteCitySelector(ComboBox<City> selector, List<City> cities,
            String defaultId, int fallbackIndex, boolean reset) {
        City before = selector.getValue();
        if (!cities.equals(selector.getItems())) {
            selector.getItems().setAll(cities);
        }
        if (!reset && before != null && cities.contains(before)) {
            selector.setValue(before);
            return;
        }
        String launchId = (String) selector.getProperties().remove("defaultId");
        if (launchId != null && !launchId.isBlank() && usesRoadPreset()) {
            defaultId = launchId;
        }
        for (City city : cities) {
            if (city.id().equals(defaultId)) {
                selector.setValue(city);
                return;
            }
        }
        if (cities.isEmpty()) {
            selector.getSelectionModel().clearSelection();
            selector.setValue(null);
        } else {
            selector.getSelectionModel().select(fallbackIndex);
        }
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
        Edge<Object> target = resolveEditEdge(graph);
        if (target == null) return;

        List<Long> previousOrder = graphEdgeIds(graph);
        int removedIndex = previousOrder.indexOf(target.id());
        if (!executeStructureOperation("remove-edge", () -> graph.removeEdge(target.id()))) return;

        renderGraph();
        selectGraphEdgeAfterRemoval(previousOrder, removedIndex);
        logI18n("message.graph.edge_deleted", target.from().value(), target.to().value());
    }

    @FXML
    private void handleSetWeight() {
        Double weight = parseWeight(weightField.getText());
        if (weight == null) return;
        Graph<Object> graph = currentGraph();
        Edge<Object> target = resolveEditEdge(graph);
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
        Vertex<Object> target = structureSelectedNodeId == null
                ? uniqueVertexFromInput(graph, text)
                : graph.vertex(structureSelectedNodeId);
        if (target == null) return;

        List<Long> previousOrder = graphVertexIds(graph);
        int removedIndex = previousOrder.indexOf(target.id());
        if (!executeStructureOperation("remove-vertex", () -> graph.removeVertex(target.id())))
            return;

        renderGraph();
        selectGraphNodeAfterRemoval(previousOrder, removedIndex);
        logI18n("message.graph.node_deleted", target.value());
    }

    private void linkNodes(String fromText, String toText) {
        Graph<Object> graph = currentGraph();
        Edge<Object> chosen = structureSelectedEdgeId == null
                ? null : graph.edge(structureSelectedEdgeId);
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

    /** An edge selected in the canvas remains authoritative even for equal-valued vertices. */
    private Edge<Object> resolveEditEdge(Graph<Object> graph) {
        if (structureSelectedEdgeId != null) {
            Edge<Object> selected = graph.edge(structureSelectedEdgeId);
            if (selected != null) return selected;
            structureSelectedEdgeId = null;
        }
        Vertex<Object> from = uniqueVertexFromInput(graph, fromField.getText());
        Vertex<Object> to = uniqueVertexFromInput(graph, toField.getText());
        if (from == null || to == null) return null;
        List<Edge<Object>> matching = graph.edges(from, to);
        if (matching.isEmpty()) {
            logI18n("message.graph.edge_not_found", from.value(), to.value());
            return null;
        }
        if (matching.size() != 1) {
            appendLog("存在多条平行边，请先在图上选中要操作的边。");
            return null;
        }
        return matching.getFirst();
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

    private static List<Long> graphVertexIds(Graph<?> graph) {
        List<Long> ids = new ArrayList<>();
        for (Vertex<?> vertex : graph.vertices()) ids.add(vertex.id());
        return ids;
    }

    private static List<Long> graphEdgeIds(Graph<?> graph) {
        List<Long> ids = new ArrayList<>();
        for (Edge<?> edge : graph.edges()) ids.add(edge.id());
        return ids;
    }

    private void selectGraphNodeAfterRemoval(List<Long> previousOrder, int removedIndex) {
        List<Long> currentOrder = graphVertexIds(currentGraph());
        if (currentOrder.isEmpty()) {
            clearVisualSelection();
            nodeField.clear();
            fromField.clear();
            toField.clear();
            if (weightField != null) {
                weightField.clear();
            }
            return;
        }
        Long candidate = survivingGraphSelection(previousOrder, removedIndex, currentOrder);
        if (candidate == null) {
            clearVisualSelection();
            return;
        }
        graphVisualizer().selectNode(candidate);
    }

    private void selectGraphEdgeAfterRemoval(List<Long> previousOrder, int removedIndex) {
        List<Long> currentOrder = graphEdgeIds(currentGraph());
        if (currentOrder.isEmpty()) {
            clearVisualSelection();
            fromField.clear();
            toField.clear();
            if (weightField != null) {
                weightField.clear();
            }
            return;
        }
        Long candidate = survivingGraphSelection(previousOrder, removedIndex, currentOrder);
        if (candidate == null) {
            clearVisualSelection();
            return;
        }
        graphVisualizer().selectEdge(candidate);
    }

    private Long survivingGraphSelection(List<Long> previousOrder, int removedIndex, List<Long> currentOrder) {
        int startIndex = removedIndex;
        if (startIndex < 0) {
            startIndex = 0;
        }
        for (int index = startIndex; index < previousOrder.size(); index++) {
            Long candidate = previousOrder.get(index);
            if (currentOrder.contains(candidate)) {
                return candidate;
            }
        }
        for (int index = startIndex - 1; index >= 0; index--) {
            Long candidate = previousOrder.get(index);
            if (currentOrder.contains(candidate)) {
                return candidate;
            }
        }
        return currentOrder.get(0);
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
        refreshRouteControls(false);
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
        useWorkbenchRoadSource();
        invalidateExecutionForInputChange();
        refreshRouteControls(true);
    }

    @Override
    public void useCurrentStructureAsAlgorithmInput() {
        algorithmInputSnapshot = null;
        useWorkbenchRoadSource();
        invalidateExecutionForInputChange();
        refreshRouteControls(true);
    }

    @Override
    public String algorithmInputSnapshotId() {
        if (algorithmInputSnapshot == null) {
            return null;
        }
        return algorithmInputSnapshot.id();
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
        if (usesRoadPreset() && roadPresetSnapshot != null) {
            renderViewState(GraphViewState.initial(roadPresetSnapshot));
        } else {
            renderViewState(GraphViewState.initial(selectedAlgorithmSnapshot()));
        }
    }

    @Override
    public void previewStructureSnapshot(StructureSnapshot<GraphSnapshot<Object>> snapshot) {
        requireGraphSnapshot(snapshot);
        clearVisualSelection();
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
            if (structureSelectedNodeId == null) return;
            Vertex<Object> selected = currentGraph().vertex(structureSelectedNodeId);
            if (selected == null || !java.util.Objects.equals(formatNode(selected.value()), current))
                structureSelectedNodeId = null;
        });
        javafx.beans.value.ChangeListener<String> edgeInputChanged = (ignored, previous, current) -> {
            if (structureSelectedEdgeId == null) return;
            Edge<Object> selected = currentGraph().edge(structureSelectedEdgeId);
            if (selected == null
                    || !java.util.Objects.equals(formatNode(selected.from().value()), fromField.getText())
                    || !java.util.Objects.equals(formatNode(selected.to().value()), toField.getText()))
                structureSelectedEdgeId = null;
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
        refreshRouteControls(false);
        algorithmSelectionListener.accept(selectedAlgorithmId());
        roadInputListener.run();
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
        if (listener == null) {
            selectionListener = ignored -> { };
        } else {
            selectionListener = listener;
        }
    }

    public void setStructureSelectionEnabled(boolean enabled) {
        if (structureSelectionEnabled != enabled) {
            clearVisualSelection();
        }
        structureSelectionEnabled = enabled;
    }

    private void handleVisualNodeSelection(long nodeId) {
        requestPresentationRender();
        if (!structureSelectionEnabled) {
            handleAlgorithmNodeSelection(nodeId);
            return;
        }
        Graph<Object> graph = currentGraph();
        Vertex<Object> selected = graph.vertex(nodeId);
        if (selected == null) {
            clearVisualSelection();
            return;
        }
        Object value = selected.value();
        // In directed graphs a self-loop contributes once to each index.
        // In undirected graphs every incident edge is indexed once; loops count twice.
        List<Edge<Object>> outgoing = graph.outgoingEdges(selected);
        int degree = outgoing.size();
        if (graph.isDirected()) {
            degree += graph.incomingEdges(selected).size();
        } else {
            for (Edge<Object> edge : outgoing) {
                if (edge.from() == selected && edge.to() == selected) degree++;
            }
        }
        String text = formatNode(value);
        if (nodeField != null) nodeField.setText(text);
        structureSelectedNodeId = nodeId;
        structureSelectedEdgeId = null;
        selectionListener.accept(new NodeSelection(nodeId, VisualValue.of(value), degree));
    }

    private void handleAlgorithmNodeSelection(long nodeId) {
        GraphViewState state = latestViewState();
        if (state == null) {
            return;
        }
        algorithmSelectedNodeId = nodeId;
        algorithmSelectedEdgeId = null;
        if (!publishAlgorithmNodeSelection(state, nodeId)) {
            clearVisualSelection();
        }
    }

    private boolean publishAlgorithmNodeSelection(GraphViewState state, long nodeId) {
        GraphViewState.Node selected = null;
        for (GraphViewState.Node node : state.nodes()) {
            if (node.id() == nodeId) {
                selected = node;
                break;
            }
        }
        if (selected == null) {
            return false;
        }
        int degree = 0;
        for (GraphViewState.Edge edge : state.edges()) {
            if (edge.fromId() == nodeId && edge.toId() == nodeId) {
                degree += 2;
            } else if (edge.fromId() == nodeId || edge.toId() == nodeId) {
                degree++;
            }
        }
        selectionListener.accept(new NodeSelection(nodeId, selected.value(), degree));
        return true;
    }

    private void handleVisualEdgeSelection(long edgeId) {
        requestPresentationRender();
        if (!structureSelectionEnabled) {
            handleAlgorithmEdgeSelection(edgeId);
            return;
        }
        Graph<Object> graph = currentGraph();
        Edge<Object> edge = graph.edge(edgeId);
        if (edge == null) {
            clearVisualSelection();
            return;
        }
        Object from = edge.from().value();
        Object to = edge.to().value();
        if (from == null || to == null) {
            clearVisualSelection();
            return;
        }
        if (fromField != null) {
            fromField.setText(formatNode(from));
        }
        if (toField != null) {
            toField.setText(formatNode(to));
        }
        if (weightField != null) {
            weightField.setText(formatWeight(edge.weight()));
        }
        structureSelectedEdgeId = edgeId;
        structureSelectedNodeId = null;
        VisualValue payload = edge.value() == null
                ? null : VisualValue.of(edge.value());
        selectionListener.accept(new EdgeSelection(
                edgeId, edge.from().id(), edge.to().id(),
                VisualValue.of(from), VisualValue.of(to), edge.weight(),
                graph.isDirected(), payload));
    }

    private void handleAlgorithmEdgeSelection(long edgeId) {
        GraphViewState state = latestViewState();
        if (state == null) {
            return;
        }
        algorithmSelectedEdgeId = edgeId;
        algorithmSelectedNodeId = null;
        if (!publishAlgorithmEdgeSelection(state, edgeId)) {
            clearVisualSelection();
        }
    }

    private boolean publishAlgorithmEdgeSelection(GraphViewState state, long edgeId) {
        GraphViewState.Edge selected = null;
        for (GraphViewState.Edge edge : state.edges()) {
            if (edge.id() == edgeId) {
                selected = edge;
                break;
            }
        }
        if (selected == null) {
            return false;
        }
        GraphViewState.Node from = state.nodesById().get(selected.fromId());
        GraphViewState.Node to = state.nodesById().get(selected.toId());
        if (from == null || to == null) {
            return false;
        }
        // The replayed edge may not belong to the input graph (e.g. an algorithm
        // produced a new edge ID), so prefer input payload details when available.
        VisualValue payload = null;
        for (GraphSnapshot.Edge edge : selectedAlgorithmSnapshot().edges()) {
            if (edge.id() == edgeId && edge.value() != null) {
                payload = VisualValue.of(edge.value());
                break;
            }
        }
        if (payload == null && selected.label() != null)
            payload = VisualValue.compact(selected.label());
        selectionListener.accept(new EdgeSelection(
                edgeId, selected.fromId(), selected.toId(),
                from.value(), to.value(), selected.weight(),
                state.direction().isDirected(), payload));
        return true;
    }

    @Override
    protected void onPresentationStateChanged(GraphViewState state) {
        if (structureSelectionEnabled) {
            return;
        }
        if (algorithmSelectedNodeId != null) {
            long nodeId = algorithmSelectedNodeId;
            if (!graphVisualizer().showNodeSelection(nodeId) || !publishAlgorithmNodeSelection(state, nodeId)) {
                clearVisualSelection();
            } else {
                requestPresentationRender();
            }
            return;
        }
        if (algorithmSelectedEdgeId != null) {
            long edgeId = algorithmSelectedEdgeId;
            if (!graphVisualizer().showEdgeSelection(edgeId) || !publishAlgorithmEdgeSelection(state, edgeId)) {
                clearVisualSelection();
            } else {
                requestPresentationRender();
            }
        }
    }

    private String formatWeight(double weight) {
        if (weight == Math.rint(weight)) {
            return Long.toString((long) weight);
        }
        return Double.toString(weight);
    }

    private void clearVisualSelection() {
        algorithmSelectedNodeId = null;
        algorithmSelectedEdgeId = null;
        structureSelectedNodeId = null;
        structureSelectedEdgeId = null;
        graphVisualizer().clearSelection();
        requestPresentationRender();
        selectionListener.accept(null);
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
