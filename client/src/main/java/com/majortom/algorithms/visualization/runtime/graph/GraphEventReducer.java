package com.majortom.algorithms.visualization.runtime.graph;

import com.majortom.algorithms.core.event.structure.GraphStructureEvent;
import com.majortom.algorithms.core.event.algorithm.AlgorithmEvent;
import com.majortom.algorithms.core.domain.execution.RunCompletedEvent;
import com.majortom.algorithms.core.domain.observation.GraphObservationDomains;
import com.majortom.algorithms.core.runtime.EventEnvelope;
import com.majortom.algorithms.core.snapshot.GraphSnapshot;
import com.majortom.algorithms.visualization.runtime.EventImportance;
import com.majortom.algorithms.visualization.runtime.EventReducer;
import com.majortom.algorithms.visualization.runtime.Reduction;
import com.majortom.algorithms.visualization.runtime.VisualValue;
import com.majortom.algorithms.visualization.runtime.value.ValueAdapters;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 图领域事实到不可变 GraphViewState 的投影器。
 *
 * <p>GraphStructureEvent 修改拓扑可见状态（Reset、增删顶点边、权重变化）；
 * AlgorithmEvent 只修改访问/检查等暂态观察字段；
 * 生命周期完成事件令最终视觉状态进入终态。
 *
 * <p>本类不反向修改 Graph：权威结构操作已由算法/结构执行完毕，
 * reducer 只是从事件重建“用户在此刻应该看到什么”，从而支持重放和 seek。
 * GraphPresenter 再区分布局变化与单纯的观察帧，
 * GraphVisualizer 才负责 JavaFX 对象与动画。
 *
 * <p>平行边由各自的 ID 区分，不能按端点合并，否则回放会丢失路径信息。
 */
public final class GraphEventReducer implements EventReducer<GraphViewState> {
  private final GraphSnapshot<?> initial;
  public GraphEventReducer(GraphSnapshot<?> initial) { this.initial = initial; }

  @Override public GraphViewState initialState() { return GraphViewState.initial(initial); }

  @Override public Reduction<GraphViewState> reduce(GraphViewState previous, EventEnvelope envelope) {
    Object event = envelope.event();
    if (event instanceof AlgorithmEvent.Visited visited
        && visited.ref() instanceof AlgorithmEvent.EntityRef ref
        && GraphObservationDomains.VERTEX.equals(ref.domain())) {
      Set<Long> updated = new HashSet<>(previous.visitedNodeIds());
      updated.add(ref.id());
      return Reduction.changed(new GraphViewState(previous.direction(), previous.nodes(),
          previous.edges(), updated, GraphViewState.Observation.visited(ref.id()), false, previous.routeEdgeIds()),
          EventImportance.TRANSIENT, true);
    }
    if (event instanceof AlgorithmEvent.Examined examined
        && examined.fromRef() instanceof AlgorithmEvent.EntityRef from
        && examined.toRef() instanceof AlgorithmEvent.EntityRef to
        && GraphObservationDomains.VERTEX.equals(from.domain())
        && GraphObservationDomains.VERTEX.equals(to.domain())) {
      return Reduction.changed(new GraphViewState(previous.direction(), previous.nodes(),
          previous.edges(), previous.visitedNodeIds(),
          GraphViewState.Observation.examined(from.id(), to.id()), false, previous.routeEdgeIds()),
          EventImportance.TRANSIENT, true);
    }
    if (event instanceof AlgorithmEvent.PathFound path) {
      Set<Long> route = new HashSet<>();
      for (AlgorithmEvent.Reference item : path.refs()) {
        if (!(item instanceof AlgorithmEvent.EntityRef ref)
            || !GraphObservationDomains.EDGE.equals(ref.domain())) {
          return Reduction.unchanged(previous, EventImportance.TRANSIENT);
        }
        route.add(ref.id());
      }
      return Reduction.changed(new GraphViewState(previous.direction(), previous.nodes(),
          previous.edges(), previous.visitedNodeIds(), GraphViewState.Observation.none(),
          false, route), EventImportance.STATE_CHANGE, true);
    }
    if (event instanceof RunCompletedEvent) {
      return Reduction.changed(new GraphViewState(previous.direction(), previous.nodes(),
          previous.edges(), previous.visitedNodeIds(),
          GraphViewState.Observation.none(), true, previous.routeEdgeIds()), EventImportance.TERMINAL, true);
    }
    if (event instanceof GraphStructureEvent.Reset reset)
      return changed(GraphViewState.initial(reset.snapshot()));

    if (event instanceof GraphStructureEvent.VertexAdded added) {
      List<GraphViewState.Node> nodes = new ArrayList<>(previous.nodes());
      nodes.add(new GraphViewState.Node(added.vertexId(), VisualValue.of(added.value())));
      return changed(state(previous, nodes, previous.edges()));
    }
    if (event instanceof GraphStructureEvent.VertexRemoved removed) {
      List<GraphViewState.Node> nodes = previous.nodes().stream()
          .filter(node -> node.id() != removed.vertexId()).toList();
      List<GraphViewState.Edge> edges = previous.edges().stream()
          .filter(edge -> edge.fromId() != removed.vertexId()
              && edge.toId() != removed.vertexId()).toList();
      return changed(state(previous, nodes, edges));
    }
    if (event instanceof GraphStructureEvent.EdgeAdded added)
      return changed(addEdges(previous, List.of(added)));
    if (event instanceof GraphStructureEvent.EdgesAdded pair)
      return changed(addEdges(previous, List.of(pair.forward(), pair.reverse())));
    if (event instanceof GraphStructureEvent.EdgeRemoved removed) {
      List<GraphViewState.Edge> edges = previous.edges().stream()
          .filter(edge -> edge.id() != removed.edgeId()).toList();
      return changed(state(previous, previous.nodes(), edges));
    }
    if (event instanceof GraphStructureEvent.EdgeWeightChanged updated) {
      List<GraphViewState.Edge> edges = previous.edges().stream()
          .map(edge -> edge.id() == updated.edgeId()
              ? edge.withWeight(updated.current()) : edge).toList();
      return changed(state(previous, previous.nodes(), edges));
    }
    return Reduction.unchanged(previous, EventImportance.TRANSIENT);
  }

  private static GraphViewState addEdges(GraphViewState old,
      List<GraphStructureEvent.EdgeAdded> additions) {
    List<GraphViewState.Edge> edges = new ArrayList<>(old.edges());
    for (var edge : additions) {
      String label = edge.value() == null ? null : ValueAdapters.project(edge.value()).summary();
      edges.add(new GraphViewState.Edge(edge.edgeId(), edge.fromId(), edge.toId(),
                                        edge.weight(), label));
    }
    return state(old, old.nodes(), edges);
  }
  private static GraphViewState state(GraphViewState old,
      List<GraphViewState.Node> nodes, List<GraphViewState.Edge> edges) {
    return new GraphViewState(old.direction(), nodes, edges,
        Set.of(), GraphViewState.Observation.none(), false);
  }
  private static Reduction<GraphViewState> changed(GraphViewState state) {
    return Reduction.changed(state, EventImportance.STATE_CHANGE, true);
  }
}
