package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.core.snapshot.GraphSnapshot;
import com.majortom.algorithms.structure.graph.Edge;
import com.majortom.algorithms.structure.graph.Graph;
import com.majortom.algorithms.structure.graph.Vertex;
import com.majortom.algorithms.visualization.impl.visualizer.GraphVisualizer;
import com.majortom.algorithms.visualization.runtime.VisualValue;
import com.majortom.algorithms.visualization.runtime.graph.GraphViewState;
import javafx.scene.control.TextField;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/** Keeps graph canvas selection and edit-target resolution in one state owner. */
final class GraphSelectionSupport {
    interface Host {
        Graph<Object> currentGraph();

        GraphSnapshot<Object> selectedAlgorithmSnapshot();

        GraphViewState latestViewState();

        GraphVisualizer visualizer();

        TextField nodeField();

        TextField fromField();

        TextField toField();

        TextField weightField();

        String formatNode(Object value);

        Vertex<Object> uniqueVertexFromInput(Graph<Object> graph, String text);

        void requestPresentationRender();

        void logI18n(String key, Object... arguments);

        void appendLog(String message);
    }

    private final Host host;
    private boolean structureSelectionEnabled = true;
    private Long algorithmSelectedNodeId;
    private Long algorithmSelectedEdgeId;
    private Long structureSelectedNodeId;
    private Long structureSelectedEdgeId;
    private Consumer<GraphController.Selection> selectionListener = ignored -> { };

    GraphSelectionSupport(Host host) {
        this.host = host;
    }

    void setSelectionListener(Consumer<GraphController.Selection> listener) {
        selectionListener = listener == null ? ignored -> { } : listener;
    }

    void setStructureSelectionEnabled(boolean enabled) {
        if (structureSelectionEnabled != enabled) clearVisualSelection();
        structureSelectionEnabled = enabled;
    }

    Long structureSelectedNodeId() {
        return structureSelectedNodeId;
    }

    Long structureSelectedEdgeId() {
        return structureSelectedEdgeId;
    }

    void handleVisualNodeSelection(long nodeId) {
        host.requestPresentationRender();
        if (!structureSelectionEnabled) {
            handleAlgorithmNodeSelection(nodeId);
            return;
        }
        Graph<Object> graph = host.currentGraph();
        Vertex<Object> selected = graph.vertex(nodeId);
        if (selected == null) {
            clearVisualSelection();
            return;
        }
        int degree = graph.outgoingEdges(selected).size();
        if (graph.isDirected()) {
            degree += graph.incomingEdges(selected).size();
        } else {
            for (Edge<Object> edge : graph.outgoingEdges(selected)) {
                if (edge.from() == selected && edge.to() == selected) degree++;
            }
        }
        if (host.nodeField() != null) host.nodeField().setText(host.formatNode(selected.value()));
        structureSelectedNodeId = nodeId;
        structureSelectedEdgeId = null;
        selectionListener.accept(new GraphController.NodeSelection(
                nodeId, VisualValue.of(selected.value()), degree));
    }

    void handleVisualEdgeSelection(long edgeId) {
        host.requestPresentationRender();
        if (!structureSelectionEnabled) {
            handleAlgorithmEdgeSelection(edgeId);
            return;
        }
        Graph<Object> graph = host.currentGraph();
        Edge<Object> edge = graph.edge(edgeId);
        if (edge == null || edge.from().value() == null || edge.to().value() == null) {
            clearVisualSelection();
            return;
        }
        Object from = edge.from().value();
        Object to = edge.to().value();
        if (host.fromField() != null) host.fromField().setText(host.formatNode(from));
        if (host.toField() != null) host.toField().setText(host.formatNode(to));
        if (host.weightField() != null) host.weightField().setText(formatWeight(edge.weight()));
        structureSelectedEdgeId = edgeId;
        structureSelectedNodeId = null;
        VisualValue payload = edge.value() == null ? null : VisualValue.of(edge.value());
        selectionListener.accept(new GraphController.EdgeSelection(
                edgeId, edge.from().id(), edge.to().id(), VisualValue.of(from), VisualValue.of(to),
                edge.weight(), graph.isDirected(), payload));
    }

    void onPresentationStateChanged(GraphViewState state) {
        if (structureSelectionEnabled) return;
        if (algorithmSelectedNodeId != null) {
            long nodeId = algorithmSelectedNodeId;
            if (!host.visualizer().showNodeSelection(nodeId)
                    || !publishAlgorithmNodeSelection(state, nodeId)) {
                clearVisualSelection();
            } else {
                host.requestPresentationRender();
            }
            return;
        }
        if (algorithmSelectedEdgeId != null) {
            long edgeId = algorithmSelectedEdgeId;
            if (!host.visualizer().showEdgeSelection(edgeId)
                    || !publishAlgorithmEdgeSelection(state, edgeId)) {
                clearVisualSelection();
            } else {
                host.requestPresentationRender();
            }
        }
    }

    void handleNodeInputChanged(String current) {
        if (structureSelectedNodeId == null) return;
        Vertex<Object> selected = host.currentGraph().vertex(structureSelectedNodeId);
        if (selected == null || !Objects.equals(host.formatNode(selected.value()), current)) {
            structureSelectedNodeId = null;
        }
    }

    void handleEdgeInputChanged(String from, String to) {
        if (structureSelectedEdgeId == null) return;
        Edge<Object> selected = host.currentGraph().edge(structureSelectedEdgeId);
        if (selected == null
                || !Objects.equals(host.formatNode(selected.from().value()), from)
                || !Objects.equals(host.formatNode(selected.to().value()), to)) {
            structureSelectedEdgeId = null;
        }
    }

    Edge<Object> resolveEditEdge(Graph<Object> graph) {
        if (structureSelectedEdgeId != null) {
            Edge<Object> selected = graph.edge(structureSelectedEdgeId);
            if (selected != null) return selected;
            structureSelectedEdgeId = null;
        }
        Vertex<Object> from = host.uniqueVertexFromInput(graph, text(host.fromField()));
        Vertex<Object> to = host.uniqueVertexFromInput(graph, text(host.toField()));
        if (from == null || to == null) return null;
        List<Edge<Object>> matching = graph.edges(from, to);
        if (matching.isEmpty()) {
            host.logI18n("message.graph.edge_not_found", from.value(), to.value());
            return null;
        }
        if (matching.size() != 1) {
            host.appendLog("存在多条平行边，请先在图上选中要操作的边。");
            return null;
        }
        return matching.getFirst();
    }

    List<Long> graphVertexIds(Graph<?> graph) {
        List<Long> ids = new ArrayList<>();
        for (Vertex<?> vertex : graph.vertices()) ids.add(vertex.id());
        return ids;
    }

    List<Long> graphEdgeIds(Graph<?> graph) {
        List<Long> ids = new ArrayList<>();
        for (Edge<?> edge : graph.edges()) ids.add(edge.id());
        return ids;
    }

    void selectGraphNodeAfterRemoval(List<Long> previousOrder, int removedIndex) {
        List<Long> currentOrder = graphVertexIds(host.currentGraph());
        if (currentOrder.isEmpty()) {
            clearVisualSelection();
            clear(host.nodeField());
            clear(host.fromField());
            clear(host.toField());
            clear(host.weightField());
            return;
        }
        Long candidate = survivingGraphSelection(previousOrder, removedIndex, currentOrder);
        if (candidate == null) {
            clearVisualSelection();
            return;
        }
        host.visualizer().selectNode(candidate);
    }

    void selectGraphEdgeAfterRemoval(List<Long> previousOrder, int removedIndex) {
        List<Long> currentOrder = graphEdgeIds(host.currentGraph());
        if (currentOrder.isEmpty()) {
            clearVisualSelection();
            clear(host.fromField());
            clear(host.toField());
            clear(host.weightField());
            return;
        }
        Long candidate = survivingGraphSelection(previousOrder, removedIndex, currentOrder);
        if (candidate == null) {
            clearVisualSelection();
            return;
        }
        host.visualizer().selectEdge(candidate);
    }

    void clearVisualSelection() {
        algorithmSelectedNodeId = null;
        algorithmSelectedEdgeId = null;
        structureSelectedNodeId = null;
        structureSelectedEdgeId = null;
        host.visualizer().clearSelection();
        host.requestPresentationRender();
        selectionListener.accept(null);
    }

    private void handleAlgorithmNodeSelection(long nodeId) {
        GraphViewState state = host.latestViewState();
        if (state == null) return;
        algorithmSelectedNodeId = nodeId;
        algorithmSelectedEdgeId = null;
        if (!publishAlgorithmNodeSelection(state, nodeId)) clearVisualSelection();
    }

    private boolean publishAlgorithmNodeSelection(GraphViewState state, long nodeId) {
        GraphViewState.Node selected = state.nodes().stream()
                .filter(node -> node.id() == nodeId).findFirst().orElse(null);
        if (selected == null) return false;
        int degree = 0;
        for (GraphViewState.Edge edge : state.edges()) {
            degree += edge.fromId() == nodeId && edge.toId() == nodeId ? 2
                    : edge.fromId() == nodeId || edge.toId() == nodeId ? 1 : 0;
        }
        selectionListener.accept(new GraphController.NodeSelection(nodeId, selected.value(), degree));
        return true;
    }

    private void handleAlgorithmEdgeSelection(long edgeId) {
        GraphViewState state = host.latestViewState();
        if (state == null) return;
        algorithmSelectedEdgeId = edgeId;
        algorithmSelectedNodeId = null;
        if (!publishAlgorithmEdgeSelection(state, edgeId)) clearVisualSelection();
    }

    private boolean publishAlgorithmEdgeSelection(GraphViewState state, long edgeId) {
        GraphViewState.Edge selected = state.edges().stream()
                .filter(edge -> edge.id() == edgeId).findFirst().orElse(null);
        if (selected == null) return false;
        GraphViewState.Node from = state.nodesById().get(selected.fromId());
        GraphViewState.Node to = state.nodesById().get(selected.toId());
        if (from == null || to == null) return false;
        VisualValue payload = null;
        for (GraphSnapshot.Edge edge : host.selectedAlgorithmSnapshot().edges()) {
            if (edge.id() == edgeId && edge.value() != null) {
                payload = VisualValue.of(edge.value());
                break;
            }
        }
        if (payload == null && selected.label() != null) payload = VisualValue.compact(selected.label());
        selectionListener.accept(new GraphController.EdgeSelection(
                edgeId, selected.fromId(), selected.toId(), from.value(), to.value(), selected.weight(),
                state.direction().isDirected(), payload));
        return true;
    }

    private Long survivingGraphSelection(List<Long> previousOrder, int removedIndex,
            List<Long> currentOrder) {
        int startIndex = Math.max(removedIndex, 0);
        for (int index = startIndex; index < previousOrder.size(); index++) {
            Long candidate = previousOrder.get(index);
            if (currentOrder.contains(candidate)) return candidate;
        }
        for (int index = startIndex - 1; index >= 0; index--) {
            Long candidate = previousOrder.get(index);
            if (currentOrder.contains(candidate)) return candidate;
        }
        return currentOrder.getFirst();
    }

    private static String text(TextField field) {
        return field == null ? "" : field.getText();
    }

    private static void clear(TextField field) {
        if (field != null) field.clear();
    }

    private static String formatWeight(double weight) {
        return weight == Math.rint(weight) ? Long.toString((long) weight) : Double.toString(weight);
    }
}
