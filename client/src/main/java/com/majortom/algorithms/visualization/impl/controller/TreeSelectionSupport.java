package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.structure.tree.AVLTree;
import com.majortom.algorithms.structure.tree.AVLTreeNode;
import com.majortom.algorithms.structure.tree.GeneralTreeNode;
import com.majortom.algorithms.structure.tree.Tree;
import com.majortom.algorithms.visualization.impl.visualizer.TreeVisualizer;
import com.majortom.algorithms.visualization.runtime.VisualValue;
import com.majortom.algorithms.visualization.runtime.tree.TreeViewState;
import com.majortom.algorithms.visualization.runtime.value.ValueAdapter;
import javafx.scene.control.TextField;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static com.majortom.algorithms.visualization.impl.controller.TreeNodeQueries.*;

/** Keeps tree selection state independent from editing and snapshot orchestration. */
final class TreeSelectionSupport {
    interface Host {
        TreeController.TreeVariant activeVariant();

        Tree<Object> generalTree();

        @SuppressWarnings("rawtypes")
        AVLTree avlTree();

        TreeVisualizer visualizer();

        TextField valueField();

        ValueAdapter<Object> valueAdapter();

        TreeViewState latestViewState();

        void requestPresentationRender();

        void refreshOperationAvailability();

        void logI18n(String key, Object... arguments);
    }

    private final Host host;
    private Consumer<TreeController.NodeSelection> selectionListener = ignored -> { };
    private boolean structureSelectionEnabled = true;
    private Long selectedNodeId;
    private Long algorithmSelectedNodeId;

    TreeSelectionSupport(Host host) {
        this.host = host;
    }

    void setSelectionListener(Consumer<TreeController.NodeSelection> listener) {
        selectionListener = listener == null ? ignored -> { } : listener;
    }

    void setStructureSelectionEnabled(boolean enabled) {
        if (structureSelectionEnabled != enabled) {
            clearNodeSelection();
        }
        structureSelectionEnabled = enabled;
    }

    void handleVisualSelection(long nodeId) {
        host.requestPresentationRender();
        if (!structureSelectionEnabled) {
            handleAlgorithmSelection(nodeId);
            return;
        }
        if (host.activeVariant() == TreeController.TreeVariant.GENERAL) {
            handleGeneralSelection(nodeId);
        } else {
            handleAvlSelection(nodeId);
        }
    }

    void onPresentationStateChanged(TreeViewState state) {
        if (structureSelectionEnabled || algorithmSelectedNodeId == null) {
            return;
        }
        long nodeId = algorithmSelectedNodeId;
        if (!host.visualizer().showSelection(nodeId) || !publishAlgorithmSelection(state, nodeId)) {
            clearNodeSelection();
        } else {
            host.requestPresentationRender();
        }
    }

    GeneralTreeNode<Object> selectedGeneralNode() {
        if (selectedNodeId == null) {
            host.logI18n("message.tree.select_node");
            return null;
        }
        GeneralTreeNode<Object> node = host.generalTree().findById(selectedNodeId);
        if (node == null) {
            clearNodeSelection();
            host.logI18n("message.tree.select_node");
            return null;
        }
        return node;
    }

    AVLTreeNode<Object> selectedAvlNode() {
        if (selectedNodeId == null) {
            host.logI18n("message.tree.select_node");
            return null;
        }
        AVLTreeNode<Object> node = avlNodeById(avlRoot(), selectedNodeId);
        if (node == null) {
            clearNodeSelection();
            host.logI18n("message.tree.select_node");
            return null;
        }
        return node;
    }

    boolean hasSelection() {
        if (selectedNodeId == null) {
            return false;
        }
        if (host.activeVariant() == TreeController.TreeVariant.GENERAL) {
            return host.generalTree().findById(selectedNodeId) != null;
        }
        return avlNodeById(avlRoot(), selectedNodeId) != null;
    }

    void clearNodeSelection() {
        selectedNodeId = null;
        algorithmSelectedNodeId = null;
        host.visualizer().clearSelection();
        host.requestPresentationRender();
        selectionListener.accept(null);
        host.refreshOperationAvailability();
    }

    void selectTreeAfterRemoval(List<Long> previousOrder, int removedIndex) {
        if (previousOrder.isEmpty()) {
            clearNodeSelection();
            clearValueField();
            return;
        }
        int startIndex = Math.max(removedIndex, 0);
        for (int index = startIndex; index < previousOrder.size(); index++) {
            long candidateId = previousOrder.get(index);
            if (treeNodeExists(candidateId)) {
                host.visualizer().selectNode(candidateId);
                return;
            }
        }
        for (int index = startIndex - 1; index >= 0; index--) {
            long candidateId = previousOrder.get(index);
            if (treeNodeExists(candidateId)) {
                host.visualizer().selectNode(candidateId);
                return;
            }
        }
        clearNodeSelection();
        clearValueField();
    }

    List<Long> generalNodeOrder(GeneralTreeNode<Object> root) {
        List<Long> order = new ArrayList<>();
        appendGeneralNodeOrder(root, order);
        return List.copyOf(order);
    }

    List<Long> avlNodeOrder(AVLTreeNode<Object> root) {
        List<Long> order = new ArrayList<>();
        appendAvlNodeOrder(root, order);
        return List.copyOf(order);
    }

    private void handleAlgorithmSelection(long nodeId) {
        TreeViewState state = host.latestViewState();
        if (state == null) {
            return;
        }
        algorithmSelectedNodeId = nodeId;
        if (!publishAlgorithmSelection(state, nodeId)) {
            clearNodeSelection();
        }
    }

    private boolean publishAlgorithmSelection(TreeViewState state, long nodeId) {
        TreeViewState.Node node = state.nodes().get(nodeId);
        if (node == null) {
            return false;
        }
        selectionListener.accept(new TreeController.NodeSelection(
                nodeId,
                node.value(),
                presentationParentId(state, nodeId),
                state.childrenOf(node).size(),
                presentationDepth(state, nodeId)));
        return true;
    }

    private void handleGeneralSelection(long nodeId) {
        GeneralTreeNode<Object> node = host.generalTree().findById(nodeId);
        if (node == null) {
            clearNodeSelection();
            return;
        }
        selectedNodeId = nodeId;
        setValueField(node.getValue());
        GeneralTreeNode<Object> parent = generalParentOf(host.generalTree().root(), node);
        selectionListener.accept(new TreeController.NodeSelection(
                nodeId,
                VisualValue.compact(node.getValue()),
                parent == null ? null : parent.getId(),
                node.getChildren().size(),
                generalDepthOf(host.generalTree().root(), node, 0)));
        host.refreshOperationAvailability();
    }

    private void handleAvlSelection(long nodeId) {
        AVLTreeNode<Object> node = avlNodeById(avlRoot(), nodeId);
        if (node == null) {
            clearNodeSelection();
            return;
        }
        selectedNodeId = nodeId;
        setValueField(node.getValue());
        AVLTreeNode<Object> parent = avlParentOf(avlRoot(), node);
        int childCount = (node.getLeft() == null ? 0 : 1) + (node.getRight() == null ? 0 : 1);
        selectionListener.accept(new TreeController.NodeSelection(
                nodeId,
                VisualValue.compact(node.getValue()),
                parent == null ? null : parent.getId(),
                childCount,
                avlDepthOf(avlRoot(), node, 0)));
        host.refreshOperationAvailability();
    }

    private boolean treeNodeExists(long nodeId) {
        if (host.activeVariant() == TreeController.TreeVariant.GENERAL) {
            return host.generalTree().findById(nodeId) != null;
        }
        return avlNodeById(avlRoot(), nodeId) != null;
    }

    private void appendGeneralNodeOrder(GeneralTreeNode<Object> node, List<Long> order) {
        if (node == null) {
            return;
        }
        order.add(node.getId());
        for (GeneralTreeNode<Object> child : node.getChildren()) {
            appendGeneralNodeOrder(child, order);
        }
    }

    private void appendAvlNodeOrder(AVLTreeNode<Object> node, List<Long> order) {
        if (node == null) {
            return;
        }
        appendAvlNodeOrder(left(node), order);
        order.add(node.getId());
        appendAvlNodeOrder(right(node), order);
    }

    @SuppressWarnings("unchecked")
    private AVLTreeNode<Object> avlRoot() {
        return (AVLTreeNode<Object>) host.avlTree().root();
    }

    private void setValueField(Object value) {
        TextField field = host.valueField();
        if (field != null) {
            field.setText(host.valueAdapter().format(value));
        }
    }

    private void clearValueField() {
        TextField field = host.valueField();
        if (field != null) {
            field.clear();
        }
    }
}
