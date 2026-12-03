package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.core.statistics.MetricKeys;
import com.majortom.algorithms.core.metadata.StructureIds;
import com.majortom.algorithms.core.registry.AlgorithmTypeSignature;
import com.majortom.algorithms.structure.tree.TreeStructure;
import com.majortom.algorithms.visualization.render.runtime.RenderContext;
import com.majortom.algorithms.visualization.render.fx.FxDispatch;
import com.majortom.algorithms.core.registry.AlgorithmDescriptor;
import com.majortom.algorithms.core.snapshot.BinaryTreeSnapshot;
import com.majortom.algorithms.core.snapshot.GeneralTreeSnapshot;
import com.majortom.algorithms.core.snapshot.StructureSnapshot;
import com.majortom.algorithms.core.snapshot.TreeSnapshotState;
import com.majortom.algorithms.structure.tree.AVLTree;
import com.majortom.algorithms.structure.tree.AVLTreeNode;
import com.majortom.algorithms.structure.tree.GeneralTreeNode;
import com.majortom.algorithms.structure.tree.Tree;
import com.majortom.algorithms.utils.EffectUtils;
import com.majortom.algorithms.visualization.algorithm.AlgorithmCatalog;
import com.majortom.algorithms.visualization.execution.AlgorithmInput;
import com.majortom.algorithms.visualization.execution.AlgorithmRunRequest;
import com.majortom.algorithms.visualization.structure.StructureCatalog;
import com.majortom.algorithms.visualization.impl.visualizer.TreeVisualizer;
import com.majortom.algorithms.visualization.impl.visualizer.presenter.TreePresenter;
import com.majortom.algorithms.visualization.international.I18N;
import com.majortom.algorithms.visualization.module.AlgorithmSelectionSupport;
import com.majortom.algorithms.visualization.runtime.VisualValue;
import com.majortom.algorithms.visualization.runtime.tree.TreeEventReducer;
import com.majortom.algorithms.visualization.runtime.tree.TreeViewState;
import com.majortom.algorithms.visualization.structure.SnapshotAlgorithmInputSupport;
import com.majortom.algorithms.visualization.structure.StructureSnapshotSupport;
import com.majortom.algorithms.visualization.structure.RuntimeValueTypeSupport;
import com.majortom.algorithms.visualization.runtime.value.ValueAdapter;
import com.majortom.algorithms.visualization.runtime.value.ValueAdapters;
import com.majortom.algorithms.structure.tree.AvlTreeStructure;
import com.majortom.algorithms.structure.tree.GeneralTreeStructure;
import javafx.beans.binding.Bindings;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.Button;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;

import static com.majortom.algorithms.visualization.impl.controller.TreeSnapshotMapper.*;
import static com.majortom.algorithms.visualization.impl.controller.TreeNodeQueries.*;
import static com.majortom.algorithms.visualization.impl.controller.TreeInputFactory.*;
import java.net.URL;
import java.util.List;
import java.util.Random;
import java.util.ResourceBundle;
import java.util.function.Consumer;

public final class TreeController extends BaseModuleController<TreeViewState>
        implements AlgorithmSelectionSupport, StructureSnapshotSupport<TreeSnapshotState<Object>>,
        SnapshotAlgorithmInputSupport<TreeSnapshotState<Object>>, RuntimeValueTypeSupport {

    private Tree<Object> generalTree;
    @SuppressWarnings("rawtypes")
    private AVLTree avlTree;
    private TreeVariant activeVariant = TreeVariant.GENERAL;
    private List<String> algorithmIds = List.of();
    private StructureSnapshot<TreeSnapshotState<Object>> algorithmInputSnapshot;
    private Consumer<String> algorithmSelectionListener = ignored -> { };
    private AlgorithmSelectorBinder algorithmBinder;
    private final TreeSelectionSupport selectionSupport;
    private Class<?> runtimeValueType = Integer.class;
    private ValueAdapter<Object> valueAdapter = ValueAdapters.requireObjectAdapter(Integer.class);

    @FXML private Label structureLabel;
    @FXML private ComboBox<String> structureSelector;
    @FXML private Label algorithmLabel;
    @FXML private Label operationsSectionLabel;
    @FXML private ComboBox<String> algorithmSelector;
    @FXML private TextField valueField;
    @FXML private Label selectionHintLabel;
    @FXML private Button addRootBtn;
    @FXML private Button addChildBtn;
    @FXML private Button addParentBtn;
    @FXML private Button deleteBtn;
    @FXML private Button updateBtn;
    @FXML private Button randomBtn;

    public TreeController(RenderContext renderContext) {
        super(new TreeVisualizer(), new TreePresenter(), "/fxml/TreeControls.fxml", renderContext);
        @SuppressWarnings("unchecked")
        Tree<Object> resolvedGeneralTree = (Tree<Object>) structure(StructureIds.TREE, Tree.class);
        generalTree = resolvedGeneralTree;
        avlTree = structure(StructureIds.AVL_TREE, AVLTree.class);
        selectionSupport = new TreeSelectionSupport(new TreeSelectionSupport.Host() {
            @Override
            public TreeVariant activeVariant() {
                return TreeController.this.activeVariant;
            }

            @Override
            public Tree<Object> generalTree() {
                return TreeController.this.generalTree;
            }

            @Override
            public AVLTree avlTree() {
                return TreeController.this.avlTree;
            }

            @Override
            public TreeVisualizer visualizer() {
                return TreeController.this.treeVisualizer();
            }

            @Override
            public TextField valueField() {
                return TreeController.this.valueField;
            }

            @Override
            public ValueAdapter<Object> valueAdapter() {
                return TreeController.this.valueAdapter;
            }

            @Override
            public TreeViewState latestViewState() {
                return TreeController.this.latestViewState();
            }

            @Override
            public void requestPresentationRender() {
                TreeController.this.requestPresentationRender();
            }

            @Override
            public void refreshOperationAvailability() {
                TreeController.this.refreshOperationAvailability();
            }

            @Override
            public void logI18n(String key, Object... arguments) {
                TreeController.this.logI18n(key, arguments);
            }
        });
        initializeSampleGeneralTree();
        initializeSampleAvlTree();
        treeVisualizer().setSelectionListener(selectionSupport::handleVisualSelection);
        refreshAlgorithmIds();
        renderStructureState(currentStructureState());
    }

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        super.initialize(location, resources);
        bindSelectors();
        EffectUtils.applyDynamicEffect(addRootBtn, addChildBtn, addParentBtn, deleteBtn, updateBtn, randomBtn);
        refreshVariantControls();
        if (randomBtn != null) randomBtn.setDisable(!ValueAdapters.canGenerate(runtimeValueType));
    }

    public record NodeSelection(long id, VisualValue value, Long parentId, int childCount, int depth) {
    }

    enum TreeVariant {
        GENERAL,
        AVL
    }

    public void setSelectionListener(Consumer<NodeSelection> listener) {
        selectionSupport.setSelectionListener(listener);
    }

    public void setStructureSelectionEnabled(boolean enabled) {
        selectionSupport.setStructureSelectionEnabled(enabled);
    }

    @Override
    protected void onPresentationStateChanged(TreeViewState state) {
        selectionSupport.onPresentationStateChanged(state);
    }

    @FXML
    private void handleAddRoot() {
        Object value = parseValue(valueField);
        if (value == null) {
            return;
        }
        if (activeVariant == TreeVariant.AVL) {
            if (executeStructureOperation("insert", () -> {
                avlInsert(value);
                return null;
            })) {
                refreshStructureView();
                AVLTreeNode<Object> inserted = avlFind(value);
                if (inserted != null) {
                    treeVisualizer().selectNode(inserted.getId());
                }
            }
            return;
        }
        if (generalTree.root() != null) {
            logI18n("message.tree.root_exists");
            return;
        }
        if (executeStructureOperation("add-root", () -> generalTree.addRoot(value))) {
            refreshStructureView();
            treeVisualizer().selectNode(generalTree.root().getId());
        }
    }

    @FXML
    private void handleAddChild() {
        if (activeVariant != TreeVariant.GENERAL) {
            return;
        }
        Object value = parseValue(valueField);
        GeneralTreeNode<Object> parent = selectedGeneralNode();
        if (value == null || parent == null) {
            return;
        }
        long[] addedNodeId = {-1L};
        if (executeStructureOperation("add-child", () -> {
            GeneralTreeNode<Object> child = generalTree.addChild(parent, value);
            addedNodeId[0] = child.getId();
            return child;
        })) {
            refreshStructureView();
            treeVisualizer().selectNode(addedNodeId[0]);
        }
    }

    @FXML
    private void handleAddParent() {
        if (activeVariant != TreeVariant.GENERAL) {
            return;
        }
        Object value = parseValue(valueField);
        GeneralTreeNode<Object> node = selectedGeneralNode();
        if (value == null || node == null) {
            return;
        }
        long[] addedNodeId = {-1L};
        if (executeStructureOperation("add-parent", () -> {
            GeneralTreeNode<Object> parent = generalTree.addParent(node, value);
            addedNodeId[0] = parent.getId();
            return parent;
        })) {
            refreshStructureView();
            treeVisualizer().selectNode(addedNodeId[0]);
        }
    }

    @FXML
    private void handleDelete() {
        if (activeVariant == TreeVariant.GENERAL) {
            GeneralTreeNode<Object> node = selectedGeneralNode();
            if (node == null) {
                return;
            }
            List<Long> previousOrder = selectionSupport.generalNodeOrder(generalTree.root());
            int removedIndex = previousOrder.indexOf(node.getId());
            if (executeStructureOperation("remove", () -> generalTree.remove(node))) {
                refreshStructureView();
                selectionSupport.selectTreeAfterRemoval(previousOrder, removedIndex);
            }
            return;
        }
        AVLTreeNode<Object> node = selectedAvlNode();
        if (node == null) {
            return;
        }
        List<Long> previousOrder = selectionSupport.avlNodeOrder(avlRoot());
        int removedIndex = previousOrder.indexOf(node.getId());
        Object value = node.getValue();
        if (executeStructureOperation("remove", () -> avlRemove(value))) {
            refreshStructureView();
            selectionSupport.selectTreeAfterRemoval(previousOrder, removedIndex);
        }
    }

    @FXML
    private void handleUpdate() {
        if (activeVariant != TreeVariant.GENERAL) {
            return;
        }
        if (isRunning()) {
            logI18n("message.error.operation_running");
            return;
        }
        GeneralTreeNode<Object> node = selectedGeneralNode();
        Object value = parseValue(valueField);
        if (node == null || value == null) {
            return;
        }
        if (executeStructureOperation("update", () -> generalTree.set(node, value))) {
            long nodeId = node.getId();
            refreshStructureView();
            treeVisualizer().selectNode(nodeId);
        }
    }

    @FXML
    private void handleRandom() {
        if (!ValueAdapters.canGenerate(runtimeValueType)) return;
        valueField.setText(valueAdapter.format(ValueAdapters.randomValue(runtimeValueType, new Random())));
    }

    @Override
    protected boolean supportsDataTools() {
        return true;
    }

    @Override
    protected String bulkInputPromptKey() {
        return "prompt.data.bulk.tree";
    }

    @Override
    protected void applyBulkData(String input) {
        List<Object> values = parseBatchInput(input, valueAdapter);
        if (values == null) {
            return;
        }
        if (activeVariant == TreeVariant.AVL
                && new java.util.HashSet<>(values).size() != values.size()) {
            logI18n("message.error.bulk_duplicates");
            return;
        }
        replaceTreeValues(values, "bulk-replace", "message.data.bulk_applied");
    }

    @Override
    protected boolean canGenerateRandomData() {
        return ValueAdapters.canGenerate(runtimeValueType)
                && ValueAdapters.canGenerateDistinct(runtimeValueType, 1);
    }

    @Override
    protected void randomizeData() {
        replaceTreeValues(TreeInputFactory.randomValues(runtimeValueType, new Random()),
                "randomize", "message.data.randomized");
    }

    private void replaceTreeValues(List<Object> values, String operationId, String messageKey) {
        if (!executeStructureOperation(operationId, () -> {
            if (activeVariant == TreeVariant.GENERAL) {
                replaceGeneralTreeValues(values);
            } else {
                replaceAvlTreeValues(values);
            }
            return null;
        })) {
            return;
        }
        clearNodeSelection();
        refreshStructureView();
        int count;
        if (activeVariant == TreeVariant.GENERAL) {
            count = generalTree.size();
            if (generalTree.root() != null) {
                treeVisualizer().selectNode(generalTree.root().getId());
            }
        } else {
            count = avlTree.size();
            AVLTreeNode<Object> selected = avlFind(values.get(0));
            if (selected != null) {
                treeVisualizer().selectNode(selected.getId());
            }
        }
        logI18n(messageKey, count);
    }

    private void replaceGeneralTreeValues(List<Object> values) {
        generalTree.initialize(generalSnapshot(values));
    }

    private void replaceAvlTreeValues(List<Object> values) {
        avlInitializeSnapshot(balancedAvlSnapshot(sortedComparableValues(values)));
    }

    @Override
    protected AlgorithmRunRequest<TreeViewState> prepareAlgorithmRun() {
        if (!ensureReplayableValue(runtimeValueType)) return null;
        String algorithmId = selectedAlgorithmId();
        if (algorithmId == null) {
            algorithmLogI18n("message.tree.no_algorithm");
            return null;
        }

        TreeSnapshotState<Object> inputState = algorithmInputSnapshot == null
                ? (activeVariant == TreeVariant.GENERAL ? currentGeneralSnapshot() : currentAvlSnapshot())
                : algorithmInputSnapshot.state();
        TreeViewState initialState = viewState(inputState);
        Class<?> activeStructure = inputState instanceof GeneralTreeSnapshot<?>
                ? GeneralTreeStructure.class
                : AvlTreeStructure.class;
        AlgorithmDescriptor descriptor = AlgorithmCatalog.compatibleDescriptor(
                activeStructure, AlgorithmTypeSignature.of(runtimeValueType), algorithmId);
        Object input = algorithmTree(inputState);
        return new AlgorithmRunRequest<>(descriptor,
                new AlgorithmInput(algorithmInputSource(), inputState, null),
                () -> input,
                () -> new TreeEventReducer(initialState));
    }

    private Object algorithmTree(TreeSnapshotState<Object> state) {
        if (state instanceof GeneralTreeSnapshot<?> general) {
            @SuppressWarnings("unchecked")
            GeneralTreeSnapshot<Object> typed = (GeneralTreeSnapshot<Object>) general;
            return Tree.fromSnapshot(typed);
        }
        if (state instanceof BinaryTreeSnapshot<?> binary) {
            @SuppressWarnings("unchecked")
            BinaryTreeSnapshot<Object> typed = (BinaryTreeSnapshot<Object>) binary;
            return avlFromSnapshot(typed);
        }
        throw new IllegalArgumentException("unsupported tree snapshot type: " + state.getClass().getName());
    }

    @Override
    public boolean selectAlgorithm(String algorithmId) {
        if (algorithmId == null) {
            return false;
        }
        if (!algorithmIds.contains(algorithmId)) {
            TreeVariant compatibleVariant = variantForAlgorithm(algorithmId);
            if (compatibleVariant == null) {
                return false;
            }
            activateVariant(compatibleVariant);
        }
        int index = algorithmIds.indexOf(algorithmId);
        if (index < 0) {
            return false;
        }
        if (algorithmBinder != null) algorithmBinder.select(algorithmId);
        notifyAlgorithmSelection();
        return true;
    }

    private TreeVariant variantForAlgorithm(String algorithmId) {
        if (AlgorithmCatalog.compatibleAlgorithms(GeneralTreeStructure.class, AlgorithmTypeSignature.of(runtimeValueType)).contains(algorithmId)) {
            return TreeVariant.GENERAL;
        }
        if (AlgorithmCatalog.compatibleAlgorithms(AvlTreeStructure.class, AlgorithmTypeSignature.of(runtimeValueType)).contains(algorithmId)) {
            return TreeVariant.AVL;
        }
        return null;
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

    @Override
    public StructureSnapshot<TreeSnapshotState<Object>> captureStructureSnapshot() {
        TreeSnapshotState<Object> state;
        if (activeVariant == TreeVariant.GENERAL) {
            state = currentGeneralSnapshot();
        } else {
            state = currentAvlSnapshot();
        }
        return StructureSnapshot.create(moduleId(), runtimeValueType, state);
    }

    @Override
    public void restoreStructureSnapshot(StructureSnapshot<TreeSnapshotState<Object>> snapshot) {
        requireTreeSnapshot(snapshot);
        TreeSnapshotState<Object> state = snapshot.state();
        if (state instanceof GeneralTreeSnapshot<?> general) {
            @SuppressWarnings("unchecked")
            GeneralTreeSnapshot<Object> typed = (GeneralTreeSnapshot<Object>) general;
            generalTree = Tree.fromSnapshot(typed);
            activateVariant(TreeVariant.GENERAL);
        } else if (state instanceof BinaryTreeSnapshot<?> binary) {
            @SuppressWarnings("unchecked")
            BinaryTreeSnapshot<Object> typed = (BinaryTreeSnapshot<Object>) binary;
            avlTree = avlFromSnapshot(typed);
            activateVariant(TreeVariant.AVL);
        } else {
            throw new IllegalArgumentException("unsupported tree snapshot type: " + state.getClass().getName());
        }
        clearNodeSelection();
        algorithmInputSnapshot = null;
        invalidateExecutionForStructureChange();
        refreshStructureView();
    }

    @Override
    public void useSnapshotAsAlgorithmInput(StructureSnapshot<TreeSnapshotState<Object>> snapshot) {
        requireTreeSnapshot(snapshot);
        TreeSnapshotState<Object> state = snapshot.state();
        if (state instanceof GeneralTreeSnapshot<?>) {
            activateVariant(TreeVariant.GENERAL);
        } else if (state instanceof BinaryTreeSnapshot<?>) {
            activateVariant(TreeVariant.AVL);
        } else {
            throw new IllegalArgumentException("unsupported tree snapshot type: " + state.getClass().getName());
        }
        algorithmInputSnapshot = snapshot;
        invalidateExecutionForInputChange();
    }

    @Override
    public void useCurrentStructureAsAlgorithmInput() {
        algorithmInputSnapshot = null;
        invalidateExecutionForInputChange();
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
        return algorithmInputSnapshot == null;
    }

    @Override
    protected void restoreAlgorithmState() {
        if (latestViewState() != null) {
            super.restoreAlgorithmState();
            return;
        }
        if (algorithmInputSnapshot == null) {
            renderViewState(currentStructureState());
            return;
        }
        renderViewState(viewState(algorithmInputSnapshot.state()));
    }

    @Override
    public void previewStructureSnapshot(StructureSnapshot<TreeSnapshotState<Object>> snapshot) {
        requireTreeSnapshot(snapshot);
        clearNodeSelection();
        renderPreviewState(viewState(snapshot.state()));
    }

    @Override
    public String describeStructureSnapshot(TreeSnapshotState<Object> state) {
        if (state instanceof GeneralTreeSnapshot<?> general) {
            @SuppressWarnings("unchecked")
            GeneralTreeSnapshot<Object> typed = (GeneralTreeSnapshot<Object>) general;
            return I18N.text("snapshot.tree.detail", typed.size(), generalHeight(typed.root()));
        }
        if (state instanceof BinaryTreeSnapshot<?> binary) {
            @SuppressWarnings("unchecked")
            BinaryTreeSnapshot<Object> typed = (BinaryTreeSnapshot<Object>) binary;
            return I18N.text("snapshot.tree.detail", typed.size(), binaryHeight(typed.root()));
        }
        throw new IllegalArgumentException("unsupported tree snapshot type: " + state.getClass().getName());
    }

    @Override
    public String snapshotPrimaryCount(TreeSnapshotState<Object> state) {
        if (state instanceof GeneralTreeSnapshot<?> general) {
            return Integer.toString(general.size());
        }
        if (state instanceof BinaryTreeSnapshot<?> binary) {
            return Integer.toString(binary.size());
        }
        return "—";
    }

    @Override
    public String snapshotSecondaryCount(TreeSnapshotState<Object> state) {
        if (state instanceof GeneralTreeSnapshot<?> general) {
            @SuppressWarnings("unchecked")
            GeneralTreeSnapshot<Object> typed = (GeneralTreeSnapshot<Object>) general;
            return Integer.toString(generalHeight(typed.root()));
        }
        if (state instanceof BinaryTreeSnapshot<?> binary) {
            @SuppressWarnings("unchecked")
            BinaryTreeSnapshot<Object> typed = (BinaryTreeSnapshot<Object>) binary;
            return Integer.toString(binaryHeight(typed.root()));
        }
        return "—";
    }

    private void initializeSampleGeneralTree() {
        replaceGeneralTreeValues(sampleGeneralValues(runtimeValueType));
    }

    private void initializeSampleAvlTree() {
        replaceAvlTreeValues(sampleAvlValues(runtimeValueType));
    }

    private void activateVariant(TreeVariant variant) {
        setStructureLogScopeId(variant == TreeVariant.GENERAL ? StructureIds.TREE : StructureIds.AVL_TREE);
        if (activeVariant == variant) {
            refreshVariantControls();
            return;
        }
        algorithmInputSnapshot = null;
        invalidateExecutionForInputChange();
        activeVariant = variant;
        clearNodeSelection();
        refreshAlgorithmIds();
        syncStructureSelectorSelection();
        refreshVariantControls();
        renderStructureState(currentStructureState());
        refreshStatsDisplay();
    }

    private void refreshStructureView() {
        renderStructureState(currentStructureState());
        refreshStatsDisplay();
        refreshOperationAvailability();
    }

    private TreeViewState currentStructureState() {
        if (activeVariant == TreeVariant.GENERAL) {
            return TreeViewState.general(currentGeneralSnapshot());
        }
        return TreeViewState.binary(currentAvlSnapshot());
    }

    private TreeViewState viewState(TreeSnapshotState<Object> state) {
        if (state instanceof GeneralTreeSnapshot<?> general) {
            @SuppressWarnings("unchecked")
            GeneralTreeSnapshot<Object> typed = (GeneralTreeSnapshot<Object>) general;
            return TreeViewState.general(typed);
        }
        if (state instanceof BinaryTreeSnapshot<?> binary) {
            @SuppressWarnings("unchecked")
            BinaryTreeSnapshot<Object> typed = (BinaryTreeSnapshot<Object>) binary;
            return TreeViewState.binary(typed);
        }
        throw new IllegalArgumentException("unsupported tree snapshot type: " + state.getClass().getName());
    }

    private GeneralTreeSnapshot<Object> currentGeneralSnapshot() {
        return generalTree.snapshot();
    }

    @SuppressWarnings("unchecked")
    private BinaryTreeSnapshot<Object> currentAvlSnapshot() {
        return (BinaryTreeSnapshot<Object>) avlTree.snapshot();
    }

    @SuppressWarnings("unchecked")
    private AVLTreeNode<Object> avlRoot() {
        return (AVLTreeNode<Object>) avlTree.root();
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void avlInsert(Object value) {
        avlTree.insert(requireComparable(value));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private AVLTreeNode<Object> avlFind(Object value) {
        return (AVLTreeNode<Object>) avlTree.find(requireComparable(value));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private boolean avlRemove(Object value) {
        return avlTree.remove(requireComparable(value));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private void avlInitializeSnapshot(BinaryTreeSnapshot<Object> snapshot) {
        avlTree.initialize((BinaryTreeSnapshot) snapshot);
    }

    private Object parseValue(TextField field) {
        try {
            return valueAdapter.parse(field.getText());
        } catch (RuntimeException exception) {
            logI18n("message.error.invalid_tree_input");
            return null;
        }
    }

    private GeneralTreeNode<Object> selectedGeneralNode() {
        return selectionSupport.selectedGeneralNode();
    }

    private AVLTreeNode<Object> selectedAvlNode() {
        return selectionSupport.selectedAvlNode();
    }

    private void clearNodeSelection() {
        selectionSupport.clearNodeSelection();
    }

    private void refreshVariantControls() {
        refreshAlgorithmIds();
        refreshAlgorithmSelector();
        refreshOperationVisibility();
        refreshOperationLabels();
        refreshOperationAvailability();
    }

    private void refreshAlgorithmIds() {
        if (activeVariant == TreeVariant.GENERAL) {
            algorithmIds = AlgorithmCatalog.compatibleAlgorithms(com.majortom.algorithms.structure.tree.GeneralTreeStructure.class, AlgorithmTypeSignature.of(runtimeValueType));
        } else {
            algorithmIds = AlgorithmCatalog.compatibleAlgorithms(com.majortom.algorithms.structure.tree.AvlTreeStructure.class, AlgorithmTypeSignature.of(runtimeValueType));
        }
    }

    private void refreshAlgorithmSelector() {
        if (algorithmBinder != null) algorithmBinder.refresh();
        notifyAlgorithmSelection();
    }

    private void notifyAlgorithmSelection() {
        algorithmSelectionListener.accept(selectedAlgorithmId());
    }

    private void refreshOperationVisibility() {
        boolean general = activeVariant == TreeVariant.GENERAL;
        setVisibleManaged(addChildBtn, general);
        setVisibleManaged(addParentBtn, general);
        setVisibleManaged(updateBtn, general);
    }

    private void refreshOperationLabels() {
        if (addRootBtn != null) {
            addRootBtn.textProperty().unbind();
            String key;
            if (activeVariant == TreeVariant.GENERAL) {
                key = "action.tree.add_root";
            } else {
                key = "action.tree.insert";
            }
            bindButton(addRootBtn, key);
        }
        if (selectionHintLabel != null) {
            selectionHintLabel.textProperty().unbind();
            String key;
            if (activeVariant == TreeVariant.GENERAL) {
                key = "label.tree.selection_hint";
            } else {
                key = "label.tree.selection_hint.avl";
            }
            selectionHintLabel.textProperty().bind(I18N.createStringBinding(key));
        }
    }

    private void refreshOperationAvailability() {
        boolean hasSelection = selectionSupport.hasSelection();
        if (addRootBtn != null) {
            if (activeVariant == TreeVariant.GENERAL) {
                addRootBtn.setDisable(generalTree.root() != null);
            } else {
                addRootBtn.setDisable(false);
            }
        }
        if (addChildBtn != null) {
            addChildBtn.setDisable(!hasSelection || activeVariant != TreeVariant.GENERAL);
        }
        if (addParentBtn != null) {
            addParentBtn.setDisable(!hasSelection || activeVariant != TreeVariant.GENERAL);
        }
        if (deleteBtn != null) {
            deleteBtn.setDisable(!hasSelection);
        }
        if (updateBtn != null) {
            updateBtn.setDisable(!hasSelection || activeVariant != TreeVariant.GENERAL);
        }
    }
    private void setVisibleManaged(javafx.scene.Node node, boolean visible) {
        if (node == null) {
            return;
        }
        node.setVisible(visible);
        node.setManaged(visible);
    }

    private void requireTreeSnapshot(StructureSnapshot<TreeSnapshotState<Object>> snapshot) {
        if (!moduleId().equals(snapshot.moduleId())) {
            throw new IllegalArgumentException("snapshot belongs to module " + snapshot.moduleId());
        }
        snapshot.requireValueType(runtimeValueType);
    }

    private boolean snapshotMatchesActiveVariant(TreeSnapshotState<Object> state) {
        if (activeVariant == TreeVariant.GENERAL) {
            return state instanceof GeneralTreeSnapshot<?>;
        }
        return state instanceof BinaryTreeSnapshot<?>;
    }

    private TreeVisualizer treeVisualizer() {
        return (TreeVisualizer) visualizer;
    }

    @Override
    protected void onAlgorithmFinished(AlgorithmInput input,
            com.majortom.algorithms.core.runtime.ExecutionResult result) {
        super.onAlgorithmFinished(input, result);
        algorithmLogI18n("message.execution.finished");
    }

    @Override
    public String structureSummaryText() {
        if (activeVariant == TreeVariant.GENERAL) {
            GeneralTreeSnapshot<Object> snapshot = currentGeneralSnapshot();
            Object rootValue = I18N.text("label.workspace.selection.none");
            if (snapshot.root() != null) {
                rootValue = snapshot.root().value();
            }
            return I18N.text("label.workspace.structure.summary.tree",
                    snapshot.size(), generalHeight(snapshot.root()), rootValue);
        }
        BinaryTreeSnapshot<Object> snapshot = currentAvlSnapshot();
        Object rootValue = I18N.text("label.workspace.selection.none");
        if (snapshot.root() != null) {
            rootValue = snapshot.root().value();
        }
        return I18N.text("label.workspace.structure.summary.tree",
                snapshot.size(), binaryHeight(snapshot.root()), rootValue);
    }

    @Override
    public String structurePrimaryCount() {
        if (activeVariant == TreeVariant.GENERAL) {
            return Integer.toString(generalTree.size());
        }
        return Integer.toString(avlTree.size());
    }

    @Override
    public String structureSecondaryCount() {
        if (activeVariant == TreeVariant.GENERAL) {
            return Integer.toString(generalHeight(currentGeneralSnapshot().root()));
        }
        return Integer.toString(binaryHeight(currentAvlSnapshot().root()));
    }

    @Override
    protected String formatStatsMessage() {
        int size;
        int height;
        if (activeVariant == TreeVariant.GENERAL) {
            size = generalTree.size();
            height = generalHeight(currentGeneralSnapshot().root());
        } else {
            size = avlTree.size();
            height = binaryHeight(currentAvlSnapshot().root());
        }
        return String.format("%s | %s | %s",
                I18N.text("stats.size", size),
                I18N.text("stats.height", height),
                formatMetric("stats.action", stats.metric(MetricKeys.NODES_VISITED) + stats.metric(MetricKeys.EDGES_EXAMINED)));
    }

    @Override
    protected Object structureMemoryRoot() {
        return activeVariant == TreeVariant.GENERAL ? generalTree : avlTree;
    }

    @Override
    protected void onResetData() {
        clearNodeSelection();
        if (activeVariant == TreeVariant.GENERAL) {
            generalTree = new Tree<>();
        } else {
            avlTree = new AVLTree<>();
        }
        refreshStructureView();
    }

    @Override
    public Class<?> runtimeValueType() {
        return runtimeValueType;
    }

    @Override public boolean hasValues() { return generalTree.size() > 0 || avlTree.size() > 0; }

    @Override
    public List<Class<?>> supportedValueTypes() {
        return ValueAdapters.supportedTypesFor(TreeStructure.class).stream()
                .filter(type -> Comparable.class.isAssignableFrom(type)).toList();
    }

    @Override
    public void setRuntimeValueType(Class<?> valueType) {
        if (!supportedValueTypes().contains(valueType)) {
            throw new IllegalArgumentException("Unsupported Tree value type: " + valueType.getName());
        }
        Class<?> resolved = valueType;
        if (resolved.equals(runtimeValueType)) {
            return;
        }
        if (!Comparable.class.isAssignableFrom(resolved)) {
            throw new IllegalArgumentException("tree runtime value type must implement Comparable: " + resolved.getName());
        }
        ValueAdapter<Object> nextAdapter = ValueAdapters.requireObjectAdapter(resolved);
        runtimeValueType = resolved;
        valueAdapter = nextAdapter;
        if (randomBtn != null) randomBtn.setDisable(!ValueAdapters.canGenerate(resolved));
        algorithmInputSnapshot = null;
        clearNodeSelection();
        generalTree = new Tree<>();
        avlTree = new AVLTree<>();
        refreshAlgorithmIds();
        invalidateExecutionForInputChange();
        if (controlPanel != null) {
            refreshVariantControls();
            refreshStructureView();
        } else {
            renderStructureState(currentStructureState());
        }
    }

    @Override
    protected void setupI18n() {
        if (structureLabel != null) {
            structureLabel.textProperty().bind(I18N.createStringBinding("label.common.structure"));
        }
        if (algorithmLabel != null) {
            algorithmLabel.textProperty().bind(I18N.createStringBinding("label.common.algorithm"));
        }
        if (operationsSectionLabel != null) {
            operationsSectionLabel.textProperty().bind(I18N.createStringBinding("label.panel.operations"));
        }
        bindPrompt(valueField, "prompt.tree.value");
        bindButton(addChildBtn, "action.tree.add_child");
        bindButton(addParentBtn, "action.tree.add_parent");
        bindButton(deleteBtn, "action.tree.delete");
        bindButton(updateBtn, "action.tree.update");
        bindButton(randomBtn, "action.tree.random");
        refreshOperationLabels();
    }

    @Override
    protected String moduleId() {
        return StructureIds.TREE;
    }

    @Override
    public String selectedAlgorithmId() {
        if (algorithmBinder != null) return algorithmBinder.selectedId();
        return algorithmIds.isEmpty() ? null : algorithmIds.getFirst();
    }

    private void bindSelectors() {
        structureSelector.setItems(FXCollections.observableArrayList(
                StructureIds.TREE, StructureIds.AVL_TREE));
        localizeChoiceCells(structureSelector, StructureCatalog::name);
        algorithmBinder = new AlgorithmSelectorBinder(algorithmSelector, this::algorithmIds,
                ignored -> notifyAlgorithmSelection());
        structureSelector.getSelectionModel().selectedIndexProperty().addListener((observable, previous, current) -> {
            if (current == null || current.intValue() < 0) {
                return;
            }
            if (current.intValue() == 0) {
                activateVariant(TreeVariant.GENERAL);
            } else {
                activateVariant(TreeVariant.AVL);
            }
        });
        I18N.localeProperty().addListener((observable, previous, current) -> {
            refreshOperationLabels();
            FxDispatch.defer(this::syncStructureSelectorSelection);
        });
        FxDispatch.defer(() -> {
            syncStructureSelectorSelection();
            refreshAlgorithmSelector();
        });
    }

    private void syncStructureSelectorSelection() {
        if (structureSelector == null) {
            return;
        }
        if (activeVariant == TreeVariant.GENERAL) {
            structureSelector.getSelectionModel().select(0);
        } else {
            structureSelector.getSelectionModel().select(1);
        }
    }

    private void bindPrompt(TextField field, String key) {
        if (field != null) {
            field.promptTextProperty().bind(I18N.createStringBinding(key));
        }
    }

    private void bindButton(Button button, String key) {
        if (button != null) {
            button.textProperty().bind(Bindings.createStringBinding(
                    () -> I18N.text(key).toUpperCase(java.util.Locale.ROOT), I18N.localeProperty()));
        }
    }
}
