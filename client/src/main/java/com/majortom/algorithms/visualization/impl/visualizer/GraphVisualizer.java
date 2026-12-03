package com.majortom.algorithms.visualization.impl.visualizer;

import com.majortom.algorithms.visualization.BaseVisualizer;
import com.majortom.algorithms.visualization.animation.api.AnimationControl;
import com.majortom.algorithms.visualization.animation.api.AnimationPlan;
import com.majortom.algorithms.visualization.animation.api.AnimationStep;
import com.majortom.algorithms.visualization.animation.fx.AnimationSceneAdapter;
import com.majortom.algorithms.visualization.animation.runtime.StructureAnimationRuntime;
import com.majortom.algorithms.visualization.impl.visualizer.semantic.GraphStructureVisualization;
import com.majortom.algorithms.visualization.common.VisualizationSurface;
import com.majortom.algorithms.visualization.common.VisualDensity;
import com.majortom.algorithms.visualization.common.geometry.CircleGeometry;
import com.majortom.algorithms.visualization.common.view.EdgeView;
import com.majortom.algorithms.visualization.common.view.NodeView;
import com.majortom.algorithms.visualization.impl.visualizer.graph.GraphElkLayout;
import com.majortom.algorithms.visualization.impl.visualizer.graph.GraphLayoutMetrics;
import com.majortom.algorithms.visualization.impl.visualizer.graph.GraphRenderScale;
import com.majortom.algorithms.visualization.impl.visualizer.graph.GraphDecorationIds;
import com.majortom.algorithms.visualization.impl.visualizer.graph.GraphVisualText;
import com.majortom.algorithms.visualization.impl.visualizer.graph.animation.GraphAnimationIds;
import com.majortom.algorithms.visualization.impl.visualizer.graph.animation.GraphAnimationPlanner;
import com.majortom.algorithms.visualization.runtime.graph.GraphViewState;
import com.majortom.algorithms.visualization.render.api.StructureVisualization;
import com.majortom.algorithms.visualization.render.api.EdgeGeometry;
import com.majortom.algorithms.visualization.render.api.ElementGeometry;
import com.majortom.algorithms.visualization.render.api.LayoutResult;
import com.majortom.algorithms.visualization.render.api.RenderSessionId;
import com.majortom.algorithms.visualization.render.fx.FxSurfaceAdapter;
import com.majortom.algorithms.visualization.render.api.RenderCommitContext;
import javafx.geometry.Point2D;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.Cursor;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Consumer;
import java.util.function.LongConsumer;

/**
 * 图模块最终的 JavaFX 场景实现，只根据 GraphViewState 绘制与交互。
 *
 * <p>GraphController 把执行输入交给 Runtime，GraphEventReducer 归约事件，
 * GraphPresenter 选择 RenderIntent，RenderFramework 决定布局与提交时机，
 * 本类在 FX 线程更新 NodeView/EdgeView、处理点击、拖动、选中与动画。
 *
 * <p>节点和边以内部 long ID 映射到 JavaFX 图元：平行边即使端点相同，
 * 也必须保留独立 EdgeView。ELK/布局结果属于呈现信息，不得回写领域 Graph。
 *
 * <p>控制器切换结构或关闭 Surface 时清理 FX 资源；
 * 不在这个类直接扫描 @Algorithm、读 JSON 或执行最短路径算法。
 */
public final class GraphVisualizer extends BaseVisualizer<GraphViewState> {
    private static final RenderSessionId SESSION_ID = RenderSessionId.of("GRAPH");
    private static final StructureVisualization<GraphViewState> STRUCTURE_VISUALIZATION = new GraphStructureVisualization();
    private final VisualizationSurface surface = new VisualizationSurface();
    private final Map<Long, NodeView> nodeViews = new LinkedHashMap<>();
    private final Map<Long, EdgeView> edgeViews = new LinkedHashMap<>();
    private record Endpoints(long from, long to) {}
    private final Map<Endpoints, List<Long>> edgeIdsByEndpoints = new LinkedHashMap<>();
    private final Map<Long, Endpoints> endpointsByEdgeId = new LinkedHashMap<>();
    private GraphViewState lastPresentedState;
    private long selectionRevision;
    private long appliedSelectionRevision = -1L;
    private Long previousTextSelectionId;
    private final Map<Long, Label> nodeIdLabels = new LinkedHashMap<>();
    /** View-only coordinates, never written into GraphViewState or algorithm events. */
    private final Map<Long, Point2D> manualCenters = new LinkedHashMap<>();
    private Long draggedNodeId;
    private Point2D dragPointerOffset;
    private Point2D pressScenePoint;
    private boolean movedDuringDrag;
    private final StructureAnimationRuntime<GraphViewState> animationRuntime =
            new StructureAnimationRuntime<>(new GraphAnimationPlanner());
    private final GraphAnimationSceneAdapter animationScene = new GraphAnimationSceneAdapter();
    private Long selectedNodeId;
    private Long selectedEdgeId;
    private Long pendingSelectedNodeId;
    private Long pendingSelectedEdgeId;
    private LongConsumer nodeSelectionListener = ignored -> { };
    private LongConsumer edgeSelectionListener = ignored -> { };
    private VisualDensity density = VisualDensity.DETAIL;

    public GraphVisualizer() {
        // Graph nodes carry ids/edge labels around the factual node geometry. Keep a larger
        // top breathing room so FIT_CONTENT never pins the highest node against the workspace
        // chrome while preserving the common right/bottom toolbar reserves.
        installSurface(surface, new javafx.geometry.Insets(56.0d, 16.0d, 62.0d, 16.0d));
    }
    @Override
    public RenderSessionId sessionId() { return SESSION_ID; }



    @Override
    public CompletionStage<Void> commitLayout(
            GraphViewState state, LayoutResult patch, RenderCommitContext context) {
        boolean animate = context.modelChange() && !context.initialFrame()
                && GraphRenderScale.animate(state.nodes().size(), state.edges().size());
        AnimationPlan plan = animationRuntime.beginTransition(state, patch, animate);
        animationScene.prepare(plan, state, patch);

        reconcileNodes(state);
        reconcileEdges(state);
        applyPendingSelection(state);
        applyPresentation(state);

        for (Map.Entry<Long, NodeView> entry : nodeViews.entrySet()) {
            ElementGeometry bounds = patch.elements().get(GraphElkLayout.nodeId(entry.getKey()));
            if (bounds == null) continue;
            NodeView view = entry.getValue();
            view.setGeometry(new CircleGeometry(Math.max(GraphLayoutMetrics.MIN_NODE_RADIUS, bounds.width() / 2.0d)));
            Point2D manual = manualCenters.get(entry.getKey());
            view.setCenter(manual != null ? manual.getX() : bounds.x() + bounds.width() / 2.0d,
                    manual != null ? manual.getY() : bounds.y() + bounds.height() / 2.0d);
        }
        applyRoutes(patch);
        animationRuntime.play(plan, animationScene, context.presentationProgress()::publish);
        return CompletableFuture.completedFuture(null);
    }

    @Override
    public CompletionStage<Void> commitPresentation(
            GraphViewState state, RenderCommitContext context) {
        // The presenter routes every topology or label-geometry change through commitLayout.
        // Observation and selection frames must not rebuild the node/edge index.
        applyPendingSelection(state);
        GraphViewState previous = lastPresentedState;
        if (previous != null && previous.direction() == state.direction()
                && previous.nodes() == state.nodes() && previous.edges() == state.edges()) {
            applyTransientPresentation(previous, state);
        } else {
            applyPresentation(state);
        }
        return CompletableFuture.completedFuture(null);
    }

    private void reconcileNodes(GraphViewState state) {
        Set<Long> expected = state.nodes().stream()
                .map(GraphViewState.Node::id)
                .collect(java.util.stream.Collectors.toSet());
        List<Long> removed = nodeViews.keySet().stream().filter(id -> !expected.contains(id)).toList();
        for (Long nodeId : removed) {
            if (java.util.Objects.equals(selectedNodeId, nodeId)) selectedNodeId = null;
            NodeView view = nodeViews.remove(nodeId);
            if (view != null) surface.nodeLayer().getChildren().remove(view);
            removeNodeIdLabel(nodeId);
            manualCenters.remove(nodeId);
        }
        boolean fullText = GraphRenderScale.fullNodeText(state.nodes().size(), state.edges().size());
        for (GraphViewState.Node node : state.nodes()) {
            if (nodeViews.containsKey(node.id())) continue;
            NodeView view = new NodeView(new CircleGeometry(GraphLayoutMetrics.MIN_NODE_RADIUS),
                    fullText ? node.value().text() : "");
            long nodeId = node.id();
            installDragHandlers(view, nodeId);
            nodeViews.put(node.id(), view);
            surface.nodeLayer().getChildren().add(view);
        }
        appliedSelectionRevision = -1L;
        // ID labels are the most expensive decorations for large graphs; instantiate them
        // only while the graph is small, and restore them when the user loads a small graph.
        boolean idsVisible = GraphRenderScale.nodeIds(state.nodes().size(), state.edges().size());
        if (!idsVisible) {
            for (Long nodeId : List.copyOf(nodeIdLabels.keySet())) removeNodeIdLabel(nodeId);
        } else {
            nodeViews.forEach((id, view) -> {
                if (!nodeIdLabels.containsKey(id)) installNodeIdLabel(id, view);
            });
        }
    }

    /**
     * Drag positions use node-layer coordinates; sceneToLocal automatically accounts for
     * GestureFX zoom and pan. Moving a node updates only attached EdgeViews because each
     * edge already listens to its two endpoint center properties.
     */
    private void installDragHandlers(NodeView view, long nodeId) {
        view.setCursor(Cursor.OPEN_HAND);
        view.setOnMousePressed(event -> {
            if (event.getButton() != MouseButton.PRIMARY) return;
            animationRuntime.finishImmediately();
            Point2D pointer = surface.nodeLayer().sceneToLocal(event.getSceneX(), event.getSceneY());
            draggedNodeId = nodeId;
            dragPointerOffset = pointer.subtract(view.visualCenter());
            pressScenePoint = new Point2D(event.getSceneX(), event.getSceneY());
            movedDuringDrag = false;
            surface.setNodeDragActive(true);
            view.setCursor(Cursor.CLOSED_HAND);
            event.consume();
        });
        view.setOnMouseDragged(event -> {
            if (!java.util.Objects.equals(draggedNodeId, nodeId)
                    || !event.isPrimaryButtonDown()) return;
            if (!movedDuringDrag && pressScenePoint.distance(event.getSceneX(), event.getSceneY()) < 4.0d) {
                event.consume();
                return;
            }
            Point2D pointer = surface.nodeLayer().sceneToLocal(event.getSceneX(), event.getSceneY());
            Point2D center = pointer.subtract(dragPointerOffset);
            // Do not dirty graph events, topology, or algorithm replay on a manual move.
            if (center.distance(view.visualCenter()) > 0.01d) {
                movedDuringDrag = true;
                manualCenters.put(nodeId, center);
                view.setCenter(center.getX(), center.getY());
            }
            event.consume();
        });
        view.setOnMouseReleased(event -> {
            if (!java.util.Objects.equals(draggedNodeId, nodeId)
                    || event.getButton() != MouseButton.PRIMARY) return;
            draggedNodeId = null;
            dragPointerOffset = null;
            pressScenePoint = null;
            surface.setNodeDragActive(false);
            view.setCursor(Cursor.OPEN_HAND);
            event.consume();
        });
        view.setOnMouseClicked(event -> {
            if (movedDuringDrag) {
                movedDuringDrag = false;
            } else {
                selectNode(nodeId);
            }
            event.consume();
        });
    }

    private void reconcileEdges(GraphViewState state) {
        Map<Long, GraphViewState.Edge> expected = new LinkedHashMap<>();
        for (GraphViewState.Edge edge : state.edges()) expected.put(edge.id(), edge);

        List<Long> removed = edgeViews.keySet().stream()
                .filter(id -> !expected.containsKey(id))
                .toList();
        for (Long edgeId : removed) {
            if (java.util.Objects.equals(selectedEdgeId, edgeId)) selectedEdgeId = null;
            EdgeView edge = edgeViews.remove(edgeId);
            if (edge != null) {
                edge.dispose();
                surface.edgeLayer().getChildren().remove(edge);
            }
        }

        for (GraphViewState.Edge edge : state.edges()) {
            NodeView source = nodeViews.get(edge.fromId());
            NodeView target = nodeViews.get(edge.toId());
            if (source == null || target == null) continue;
            EdgeView existing = edgeViews.get(edge.id());
            if (existing != null && existing.source() == source && existing.target() == target) continue;
            if (existing != null) {
                edgeViews.remove(edge.id());
                existing.dispose();
                surface.edgeLayer().getChildren().remove(existing);
            }
            EdgeView view = new EdgeView(source, target, state.direction().isDirected());
            long edgeId = edge.id();
            view.setOnMouseClicked(event -> {
                selectEdge(edgeId);
                event.consume();
            });
            view.setCurved(source == target);
            edgeViews.put(edge.id(), view);
            surface.edgeLayer().getChildren().add(view);
        }
        edgeIdsByEndpoints.clear();
        endpointsByEdgeId.clear();
        for (GraphViewState.Edge edge : state.edges()) {
            if (!edgeViews.containsKey(edge.id())) continue;
            Endpoints endpoints = new Endpoints(edge.fromId(), edge.toId());
            edgeIdsByEndpoints.computeIfAbsent(endpoints,
                    ignored -> new ArrayList<>()).add(edge.id());
            endpointsByEdgeId.put(edge.id(), endpoints);
        }
        appliedSelectionRevision = -1L;
    }

    private void applyPresentation(GraphViewState state) {
        density = densityFor(state.nodes().size());
        boolean fullText = GraphRenderScale.fullNodeText(state.nodes().size(), state.edges().size());
        boolean fullEdgeLabels = GraphRenderScale.allEdgeLabels(state.nodes().size(), state.edges().size());
        for (GraphViewState.Node node : state.nodes()) {
            NodeView view = nodeViews.get(node.id());
            if (view == null) continue;
            view.setText(fullText || java.util.Objects.equals(selectedNodeId, node.id())
                    ? node.value().text() : "");
            view.setVisited(state.visitedNodeIds().contains(node.id()));
            view.setHighlighted(isObservedNode(state.observation(), node.id()));
        }
        for (GraphViewState.Edge edge : state.edges()) {
            EdgeView view = edgeViews.get(edge.id());
            if (view == null) continue;
            view.setDirected(state.direction().isDirected());
            view.setLabelText(fullEdgeLabels || java.util.Objects.equals(selectedEdgeId, edge.id())
                    ? GraphVisualText.edgeLabel(edge) : null);
            view.setHighlighted(state.routeEdgeIds().contains(edge.id()) || isObservedEdge(state, edge));
        }
        syncSelectionState(state);
        lastPresentedState = state;
    }

    /**
     * Observation frames reuse the same immutable node and edge lists. Update only changed
     * visited/highlighted IDs; parallel edges are found through an endpoint index, not an
     * O(E) scan on every algorithm step.
     */
    private void applyTransientPresentation(GraphViewState old, GraphViewState current) {
        Set<Long> before = old.visitedNodeIds();
        Set<Long> after = current.visitedNodeIds();
        if (before != after && !before.equals(after)) {
            Long newVisited = current.observation().type() == GraphViewState.Type.VISITED
                    ? current.observation().firstNodeId() : null;
            if (newVisited != null && after.size() == before.size() + 1
                    && after.contains(newVisited) && !before.contains(newVisited)) {
                NodeView view = nodeViews.get(newVisited);
                if (view != null) view.setVisited(true);
            } else {
                for (Long id : before) {
                    if (!after.contains(id)) {
                        NodeView view = nodeViews.get(id);
                        if (view != null) view.setVisited(false);
                    }
                }
                for (Long id : after) {
                    if (!before.contains(id)) {
                        NodeView view = nodeViews.get(id);
                        if (view != null) view.setVisited(true);
                    }
                }
            }
        }
        updateObservedNodes(old.observation(), current);
        refreshObservedEdges(old.observation(), old.direction().isDirected(), false,
                current.routeEdgeIds());
        if (!old.routeEdgeIds().equals(current.routeEdgeIds())) {
            for (Long edgeId : old.routeEdgeIds()) {
                if (!current.routeEdgeIds().contains(edgeId)) {
                    updateEdgeHighlight(edgeId, false);
                }
            }
            for (Long edgeId : current.routeEdgeIds()) {
                updateEdgeHighlight(edgeId, true);
            }
        }
        refreshObservedEdges(current.observation(), current.direction().isDirected(), true,
                current.routeEdgeIds());
        syncSelectionState(current);
        lastPresentedState = current;
    }

    private void updateObservedNodes(GraphViewState.Observation old, GraphViewState current) {
        GraphViewState.Observation next = current.observation();
        if (old.firstNodeId() != null) updateObservedNode(old.firstNodeId(), next);
        if (old.secondNodeId() != null) updateObservedNode(old.secondNodeId(), next);
        if (next.firstNodeId() != null) updateObservedNode(next.firstNodeId(), next);
        if (next.secondNodeId() != null) updateObservedNode(next.secondNodeId(), next);
    }

    private void updateObservedNode(long id, GraphViewState.Observation observation) {
        NodeView view = nodeViews.get(id);
        if (view != null) view.setHighlighted(isObservedNode(observation, id));
    }

    private void refreshObservedEdges(GraphViewState.Observation observation,
            boolean directed, boolean highlighted, Set<Long> routeEdgeIds) {
        if (observation.type() != GraphViewState.Type.EXAMINED
                || observation.firstNodeId() == null || observation.secondNodeId() == null) {
            return;
        }
        refreshObservedEdgePair(observation.firstNodeId(), observation.secondNodeId(),
                highlighted, routeEdgeIds);
        if (!directed && !observation.firstNodeId().equals(observation.secondNodeId())) {
            refreshObservedEdgePair(observation.secondNodeId(), observation.firstNodeId(),
                    highlighted, routeEdgeIds);
        }
    }

    private void refreshObservedEdgePair(long from, long to, boolean highlighted, Set<Long> routeEdgeIds) {
        for (Long edgeId : edgeIdsByEndpoints.getOrDefault(new Endpoints(from, to), List.of())) {
            updateEdgeHighlight(edgeId, highlighted || routeEdgeIds.contains(edgeId));
        }
    }

    private void updateEdgeHighlight(long edgeId, boolean highlighted) {
        EdgeView view = edgeViews.get(edgeId);
        if (view != null) {
            view.setHighlighted(highlighted);
        }
    }

    private void applyRoutes(LayoutResult patch) {
        Map<String, EdgeGeometry> routes = new LinkedHashMap<>();
        for (EdgeGeometry route : patch.edges()) routes.put(route.id(), route);
        for (Map.Entry<Long, EdgeView> entry : edgeViews.entrySet()) {
            EdgeGeometry route = routes.get(GraphElkLayout.edgeId(entry.getKey()));
            if (route == null || route.points().size() < 2) {
                entry.getValue().clearRoute();
            } else {
                EdgeView edge = entry.getValue();
                Endpoints endpoints = endpointsByEdgeId.get(entry.getKey());
                ElementGeometry from = endpoints == null ? null
                        : patch.elements().get(GraphElkLayout.nodeId(endpoints.from()));
                ElementGeometry to = endpoints == null ? null
                        : patch.elements().get(GraphElkLayout.nodeId(endpoints.to()));
                List<Point2D> points = route.points().stream()
                        .map(point -> new Point2D(point.x(), point.y())).toList();
                if (from == null || to == null) edge.setRoute(points);
                else edge.setRoute(points,
                        new Point2D(from.x() + from.width() / 2.0d,
                                from.y() + from.height() / 2.0d),
                        new Point2D(to.x() + to.width() / 2.0d,
                                to.y() + to.height() / 2.0d));
            }
        }
        applyLabelLayout(patch);
    }

    private void applyLabelLayout(LayoutResult patch) {
        for (Map.Entry<Long, EdgeView> entry : edgeViews.entrySet()) {
            String edgeId = GraphElkLayout.edgeId(entry.getKey());
            var geometry = patch.decorations().edges().get(GraphDecorationIds.edgeLabel(edgeId));
            if (geometry != null) {
                entry.getValue().setLabelNormalOffset(geometry.normalOffset());
            }
        }
    }

    private void applyPendingSelection(GraphViewState state) {
        if (pendingSelectedNodeId != null) {
            if (state.nodes().stream().anyMatch(node -> node.id() == pendingSelectedNodeId)) {
                selectedNodeId = pendingSelectedNodeId;
                selectedEdgeId = null;
            }
            pendingSelectedNodeId = null;
            pendingSelectedEdgeId = null;
        } else if (pendingSelectedEdgeId != null) {
            if (state.edges().stream().anyMatch(edge -> edge.id() == pendingSelectedEdgeId)) {
                selectedEdgeId = pendingSelectedEdgeId;
                selectedNodeId = null;
            }
            pendingSelectedEdgeId = null;
        }
    }

    public void setNodeSelectionListener(LongConsumer listener) {
        if (listener == null) {
            nodeSelectionListener = ignored -> { };
        } else {
            nodeSelectionListener = listener;
        }
    }

    public void setEdgeSelectionListener(LongConsumer listener) {
        if (listener == null) {
            edgeSelectionListener = ignored -> { };
        } else {
            edgeSelectionListener = listener;
        }
    }

    public void clearSelection() {
        selectionRevision++;
        selectedNodeId = null;
        selectedEdgeId = null;
        pendingSelectedNodeId = null;
        pendingSelectedEdgeId = null;
    }

    public Long selectedNodeId() {
        return selectedNodeId;
    }

    public Long selectedEdgeId() {
        return selectedEdgeId;
    }

    public void selectNode(long nodeId) {
        if (!showNodeSelection(nodeId)) {
            return;
        }
        nodeSelectionListener.accept(nodeId);
    }

    public boolean showNodeSelection(long nodeId) {
        selectionRevision++;
        selectedNodeId = nodeId;
        selectedEdgeId = null;
        pendingSelectedNodeId = nodeViews.containsKey(nodeId) ? null : nodeId;
        pendingSelectedEdgeId = null;
        return true;
    }

    public void selectEdge(long edgeId) {
        if (!showEdgeSelection(edgeId)) {
            return;
        }
        edgeSelectionListener.accept(edgeId);
    }

    public boolean showEdgeSelection(long edgeId) {
        selectionRevision++;
        selectedEdgeId = edgeId;
        selectedNodeId = null;
        pendingSelectedEdgeId = edgeViews.containsKey(edgeId) ? null : edgeId;
        pendingSelectedNodeId = null;
        return true;
    }

    private void syncSelectionState(GraphViewState state) {
        if (appliedSelectionRevision == selectionRevision) return;
        if (!GraphRenderScale.fullNodeText(state.nodes().size(), state.edges().size())) {
            // In dense mode all nonselected labels are hidden. A selected node still
            // reveals its summary, with full annotated details available in the inspector.
            if (previousTextSelectionId != null
                    && !previousTextSelectionId.equals(selectedNodeId)) {
                NodeView old = nodeViews.get(previousTextSelectionId);
                if (old != null) old.setText("");
            }
            if (selectedNodeId != null) {
                for (GraphViewState.Node node : state.nodes()) {
                    if (node.id() == selectedNodeId) {
                        NodeView view = nodeViews.get(selectedNodeId);
                        if (view != null) view.setText(node.value().text());
                        break;
                    }
                }
            }
        }
        previousTextSelectionId = selectedNodeId;
        nodeViews.forEach((id, view) -> view.setSelected(selectedNodeId != null && selectedNodeId.equals(id)));
        edgeViews.forEach((id, view) -> view.setSelected(selectedEdgeId != null && selectedEdgeId.equals(id)));
        syncNodeIdLabelVisibility();
        appliedSelectionRevision = selectionRevision;
    }

    private void installNodeIdLabel(long nodeId, NodeView view) {
        Label label = new Label("#" + nodeId);
        label.getStyleClass().add("graph-node-id-label");
        label.setMouseTransparent(true);
        label.layoutXProperty().bind(view.centerXProperty().add(view.translateXProperty())
                .subtract(label.widthProperty().divide(2.0d)));
        label.layoutYProperty().bind(view.centerYProperty().add(view.translateYProperty())
                .add(view.heightProperty().divide(2.0d))
                .add(GraphLayoutMetrics.NODE_ID_GAP));
        nodeIdLabels.put(nodeId, label);
        surface.decorationLayer().getChildren().add(label);
    }

    private void removeNodeIdLabel(long nodeId) {
        Label label = nodeIdLabels.remove(nodeId);
        if (label == null) return;
        label.layoutXProperty().unbind();
        label.layoutYProperty().unbind();
        surface.decorationLayer().getChildren().remove(label);
    }

    private void syncNodeIdLabelVisibility() {
        nodeIdLabels.forEach((id, label) -> {
            boolean visible = density == VisualDensity.DETAIL
                    || (selectedNodeId != null && selectedNodeId.equals(id));
            label.setManaged(visible);
            label.setVisible(visible);
        });
    }

    private VisualDensity densityFor(int nodeCount) {
        if (nodeCount <= 12) return VisualDensity.DETAIL;
        if (nodeCount <= 30) return VisualDensity.COMPACT;
        return VisualDensity.DENSE;
    }

    @Override
    protected AnimationControl animationControl() {
        return animationRuntime;
    }

    @Override
    public StructureVisualization<GraphViewState> structureVisualization() {
        return STRUCTURE_VISUALIZATION;
    }

    @Override
    public FxSurfaceAdapter fxSurfaceAdapter() {
        return surface;
    }
    @Override
    public void onVisualizationReset() {
        super.onVisualizationReset();
        edgeViews.values().forEach(EdgeView::dispose);
        nodeViews.clear();
        edgeViews.clear();
        nodeIdLabels.clear();
        edgeIdsByEndpoints.clear();
        endpointsByEdgeId.clear();
        manualCenters.clear();
        draggedNodeId = null;
        dragPointerOffset = null;
        pressScenePoint = null;
        surface.setNodeDragActive(false);
        movedDuringDrag = false;
        lastPresentedState = null;
        appliedSelectionRevision = -1L;
        previousTextSelectionId = null;
        surface.nodeLayer().getChildren().clear();
        surface.edgeLayer().getChildren().clear();
        surface.decorationLayer().getChildren().clear();
        selectedNodeId = null;
        selectedEdgeId = null;
        pendingSelectedNodeId = null;
        pendingSelectedEdgeId = null;
        surface.reset();
        surface.markViewportPristine();
    }

    @Override
    public void dispose() {
        if (isDisposed()) return;
        super.dispose();
        edgeViews.values().forEach(EdgeView::dispose);
    }



    private final class GraphAnimationSceneAdapter implements AnimationSceneAdapter {
        private final Map<String, Point2D> capturedCenters = new LinkedHashMap<>();
        private final Map<String, List<Point2D>> capturedRoutes = new LinkedHashMap<>();
        private final Map<Long, NodeView> exitingNodes = new LinkedHashMap<>();
        private final Map<Long, Label> exitingNodeLabels = new LinkedHashMap<>();
        private final Map<String, EdgeView> exitingEdges = new LinkedHashMap<>();
        private LayoutResult targetPatch;

        void prepare(AnimationPlan plan, GraphViewState state, LayoutResult patch) {
            capturedCenters.clear();
            capturedRoutes.clear();
            for (Map.Entry<Long, NodeView> entry : nodeViews.entrySet()) {
                capturedCenters.put(GraphAnimationIds.node(entry.getKey()), entry.getValue().visualCenter());
            }
            for (Map.Entry<Long, EdgeView> entry : edgeViews.entrySet()) {
                capturedRoutes.put(GraphAnimationIds.edge(entry.getKey()), entry.getValue().routeSnapshot());
            }
            targetPatch = patch;

            for (var timed : plan.steps()) {
                if (timed.step() instanceof AnimationStep.EdgeRemove remove) detachEdge(remove.targetId());
            }
            for (var timed : plan.steps()) {
                if (timed.step() instanceof AnimationStep.NodeExit exit) detachNode(exit.targetId());
            }
        }

        private void detachNode(String logicalId) {
            Long id = nodeViews.keySet().stream()
                    .filter(candidate -> GraphAnimationIds.node(candidate).equals(logicalId))
                    .findFirst().orElse(null);
            if (id == null) return;
            NodeView view = nodeViews.remove(id);
            if (view != null) exitingNodes.put(id, view);
            Label label = nodeIdLabels.remove(id);
            if (label != null) exitingNodeLabels.put(id, label);
            if (java.util.Objects.equals(selectedNodeId, id)) selectedNodeId = null;
        }

        private void detachEdge(String logicalId) {
            Long id = edgeViews.keySet().stream()
                    .filter(candidate -> GraphAnimationIds.edge(candidate).equals(logicalId)
                            || GraphAnimationIds.rewiredExitEdge(candidate).equals(logicalId))
                    .findFirst().orElse(null);
            if (id == null) return;
            EdgeView edge = edgeViews.remove(id);
            if (edge != null) exitingEdges.put(logicalId, edge);
            if (java.util.Objects.equals(selectedEdgeId, id)) selectedEdgeId = null;
        }

        @Override
        public Optional<NodeTarget> node(String logicalId) {
            for (Map.Entry<Long, NodeView> entry : nodeViews.entrySet()) {
                if (GraphAnimationIds.node(entry.getKey()).equals(logicalId)) {
                    Label label = nodeIdLabels.get(entry.getKey());
                    return Optional.of(new NodeTarget(logicalId, entry.getValue(),
                            label == null ? List.of() : List.of(label)));
                }
            }
            for (Map.Entry<Long, NodeView> entry : exitingNodes.entrySet()) {
                if (GraphAnimationIds.node(entry.getKey()).equals(logicalId)) {
                    Label label = exitingNodeLabels.get(entry.getKey());
                    return Optional.of(new NodeTarget(logicalId, entry.getValue(),
                            label == null ? List.of() : List.of(label)));
                }
            }
            return Optional.empty();
        }

        @Override
        public Optional<EdgeTarget> edge(String logicalId) {
            EdgeView active = edgeViews.entrySet().stream()
                    .filter(entry -> GraphAnimationIds.edge(entry.getKey()).equals(logicalId))
                    .map(Map.Entry::getValue).findFirst().orElse(null);
            EdgeView edge = active == null ? exitingEdges.get(logicalId) : active;
            return edge == null ? Optional.empty() : Optional.of(new EdgeTarget(logicalId, edge));
        }

        @Override
        public Optional<Point2D> capturedNodeCenter(String logicalId) {
            return Optional.ofNullable(capturedCenters.get(logicalId));
        }

        @Override
        public Optional<List<Point2D>> capturedEdgeRoute(String logicalId) {
            return Optional.ofNullable(capturedRoutes.get(logicalId));
        }

        @Override
        public Collection<NodeTarget> activeNodes() {
            List<NodeTarget> result = new ArrayList<>(nodeViews.size());
            for (Map.Entry<Long, NodeView> entry : nodeViews.entrySet()) {
                Label label = nodeIdLabels.get(entry.getKey());
                result.add(new NodeTarget(GraphAnimationIds.node(entry.getKey()), entry.getValue(),
                        label == null ? List.of() : List.of(label)));
            }
            return result;
        }

        @Override
        public Collection<EdgeTarget> activeEdges() {
            return edgeViews.entrySet().stream()
                    .map(entry -> new EdgeTarget(GraphAnimationIds.edge(entry.getKey()), entry.getValue()))
                    .toList();
        }

        @Override
        public void discardExitedVisuals() {
            exitingEdges.values().forEach(edge -> {
                surface.edgeLayer().getChildren().remove(edge);
                edge.dispose();
            });
            exitingEdges.clear();
            exitingNodeLabels.values().forEach(label -> {
                label.layoutXProperty().unbind();
                label.layoutYProperty().unbind();
                surface.decorationLayer().getChildren().remove(label);
            });
            exitingNodeLabels.clear();
            exitingNodes.values().forEach(node -> surface.nodeLayer().getChildren().remove(node));
            exitingNodes.clear();
        }

        @Override
        public void stabilize(AnimationPlan plan) {
            for (NodeTarget target : activeNodes()) {
                Node node = target.node();
                node.setTranslateX(0.0d);
                node.setTranslateY(0.0d);
                node.setOpacity(1.0d);
                node.setScaleX(1.0d);
                node.setScaleY(1.0d);
                target.companions().forEach(companion -> companion.setOpacity(1.0d));
            }
            for (EdgeTarget target : activeEdges()) {
                target.edge().setRevealProgress(1.0d);
                target.edge().setOpacity(1.0d);
            }
            discardExitedVisuals();
            if (targetPatch != null) applyRoutes(targetPatch);
            capturedCenters.clear();
            capturedRoutes.clear();
        }
    }

    private static boolean isObservedNode(GraphViewState.Observation observation, long nodeId) {
        return switch (observation.type()) {
            case VISITED -> false;
            case EXAMINED -> (observation.firstNodeId() != null && observation.firstNodeId() == nodeId)
                    || (observation.secondNodeId() != null && observation.secondNodeId() == nodeId);
            case NONE -> false;
        };
    }

    private static boolean isObservedEdge(GraphViewState state, GraphViewState.Edge edge) {
        GraphViewState.Observation observation = state.observation();
        if (observation.type() != GraphViewState.Type.EXAMINED
                || observation.firstNodeId() == null || observation.secondNodeId() == null) {
            return false;
        }
        boolean direct = edge.fromId() == observation.firstNodeId() && edge.toId() == observation.secondNodeId();
        if (state.direction().isDirected()) {
            return direct;
        }
        return direct || (edge.fromId() == observation.secondNodeId() && edge.toId() == observation.firstNodeId());
    }



}
