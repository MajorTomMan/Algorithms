package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.core.metadata.StructureIds;
import com.majortom.algorithms.core.metadata.StructureModule;
import com.majortom.algorithms.core.registry.AlgorithmTypeSignature;
import com.majortom.algorithms.core.registry.ComponentRegistry;
import com.majortom.algorithms.visualization.BaseController;
import com.majortom.algorithms.visualization.algorithm.AlgorithmCatalog;
import com.majortom.algorithms.visualization.international.I18N;
import com.majortom.algorithms.visualization.module.WorkbenchModuleDefinition;
import com.majortom.algorithms.visualization.structure.HashRuntimeTypeSupport;
import com.majortom.algorithms.visualization.structure.RuntimeValueTypeSupport;
import com.majortom.algorithms.visualization.runtime.value.ValueAdapters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;

/**
 * Owns the workbench's committed runtime type selections and their menus.
 *
 * <p>The workbench keeps type selection at module scope: the structure page
 * and algorithm page therefore always resolve the same committed signature.
 * This class owns that state and the compatibility checks; {@link MainController}
 * remains the lifecycle coordinator and keeps the FXML-facing handlers.</p>
 */
final class WorkbenchTypeSelection {
    private final MainController owner;
    private final ComponentRegistry components;
    private final Map<String, String> selectedValueTypes = new LinkedHashMap<>();
    private final WorkbenchValueTypeCatalog valueTypeCatalog;
    private String selectedHashKeyType;
    private String selectedHashValueType;

    WorkbenchTypeSelection(MainController owner, ComponentRegistry components) {
        this.owner = owner;
        this.components = components;
        this.valueTypeCatalog = new WorkbenchValueTypeCatalog(components, selectedValueTypes);
    }

    void changeHashValueType(ValueTypeOption value) {
        changeHashType(value, false);
    }

    void changeHashType(ValueTypeOption option, boolean keyType) {
        if (owner.valueTypePanel == null || owner.valueTypePanel.isUpdating()
                || owner.activeDefinition == null || option == null) {
            return;
        }
        if (!StructureIds.HASH.equals(owner.activeDefinition.id())
                || !(owner.currentSubController instanceof HashRuntimeTypeSupport support)) {
            owner.refreshValueTypeSelectors();
            return;
        }
        if (!option.available()) {
            owner.appendSystemLog(I18N.text("message.value_type.unavailable", option.type()));
            owner.refreshValueTypeSelectors();
            return;
        }
        if (owner.isPracticePageVisible() || owner.currentSubController.isRunning()
                || owner.structureSnapshotPreviewActive) {
            owner.refreshValueTypeSelectors();
            return;
        }

        String currentKey = selectedHashKeyType != null
                ? selectedHashKeyType : ValueAdapters.typeName(support.runtimeKeyType());
        String currentValue = selectedHashValueType != null
                ? selectedHashValueType : ValueAdapters.typeName(support.runtimeHashValueType());
        String nextKey = keyType ? option.type() : currentKey;
        String nextValue = keyType ? currentValue : option.type();
        if (nextKey.equals(currentKey) && nextValue.equals(currentValue)) {
            return;
        }
        if (support.hasValues() && !confirmValueTypeChange(option.type())) {
            owner.refreshValueTypeSelectors();
            return;
        }

        try {
            Class<?> keyClass = ValueAdapters.requireType(nextKey);
            Class<?> valueClass = ValueAdapters.requireType(nextValue);
            if (!support.supportedKeyTypes().contains(keyClass)
                    || !support.supportedHashValueTypes().contains(valueClass)) {
                owner.refreshValueTypeSelectors();
                return;
            }
            support.setRuntimeTypes(keyClass, valueClass);
            selectedHashKeyType = nextKey;
            selectedHashValueType = nextValue;
            owner.discardSnapshotsForChangedValueType(StructureIds.HASH);
            owner.refreshAfterValueTypeChange();
        } catch (RuntimeException failure) {
            owner.appendSystemLog(failure.getMessage());
            owner.refreshValueTypeSelectors();
        }
    }

    /** Both pages commit the same module-scoped element type. */
    void changeValueType(ValueTypeOption selected) {
        if (owner.valueTypePanel == null || owner.valueTypePanel.isUpdating()
                || owner.activeDefinition == null || selected == null) {
            return;
        }
        if (StructureIds.HASH.equals(owner.activeDefinition.id())) {
            changeHashType(selected, true);
            return;
        }
        if (!selected.available()) {
            owner.appendSystemLog(I18N.text("message.value_type.unavailable", selected.type()));
            owner.refreshValueTypeSelectors();
            return;
        }
        if (selected.type().equals(selectedValueType(owner.activeDefinition.id()))
                && !(owner.currentSubController instanceof GraphController multi
                    && !selected.type().equals(ValueAdapters.typeName(multi.runtimeValueType()))
                    && !selected.type().equals(multi.runtimeValueType().getName()))) {
            return;
        }
        if (owner.isPracticePageVisible() || owner.currentSubController.isRunning()
                || owner.structureSnapshotPreviewActive || !confirmValueTypeChange(selected.type())) {
            owner.refreshValueTypeSelectors();
            return;
        }
        if (owner.currentSubController instanceof RuntimeValueTypeSupport support) {
            Class<?> candidate = ValueAdapters.requireType(selected.type());
            if (!support.supportedValueTypes().contains(candidate)) {
                owner.refreshValueTypeSelectors();
                return;
            }
            if (StructureIds.TREE.equals(owner.activeDefinition.id())
                    && !Comparable.class.isAssignableFrom(candidate)) {
                owner.refreshValueTypeSelectors();
                return;
            }
            try {
                support.setRuntimeValueType(candidate);
            } catch (RuntimeException failure) {
                owner.appendSystemLog(failure.getMessage());
                owner.refreshValueTypeSelectors();
                return;
            }
        }
        selectedValueTypes.put(owner.activeDefinition.id(), selected.type());
        owner.discardSnapshotsForChangedValueType(owner.activeDefinition.id());
        owner.refreshAfterValueTypeChange();
    }

    void refreshValueTypeSelectors() {
        if (owner.activeDefinition == null || owner.valueTypeBox == null || owner.valueTypePanel == null) {
            return;
        }
        String moduleId = owner.activeDefinition.id();
        if (StructureIds.MAZE.equals(moduleId)) {
            owner.valueTypePanel.render(moduleId, false, false, false, null, List.of(), List.of());
            return;
        }
        if (StructureIds.HASH.equals(moduleId)
                && owner.currentSubController instanceof HashRuntimeTypeSupport support) {
            if (selectedHashKeyType == null) {
                selectedHashKeyType = ValueAdapters.typeName(support.runtimeKeyType());
            }
            if (selectedHashValueType == null) {
                selectedHashValueType = ValueAdapters.typeName(support.runtimeHashValueType());
            }
            owner.valueTypePanel.renderHash(
                    owner.isStructurePageVisible(), owner.structureSnapshotPreviewActive,
                    owner.currentSubController.isRunning(), selectedHashKeyType,
                    hashValueTypeOptions(support.supportedKeyTypes()), selectedHashValueType,
                    hashValueTypeOptions(support.supportedHashValueTypes()));
            return;
        }
        List<String> available = availableValueTypes(moduleId);
        if (StructureIds.GRAPH.equals(moduleId)
                && owner.currentSubController instanceof GraphController multi
                && !ValueAdapters.supports(multi.runtimeValueType())) {
            String actualType = multi.runtimeValueType().getName();
            List<ValueTypeOption> structureTypes = new ArrayList<>(valueTypeOptions(available));
            structureTypes.add(new ValueTypeOption(actualType, true));
            List<ValueTypeOption> algorithmTypes = new ArrayList<>(valueTypeOptions(
                    algorithmAvailableValueTypes(moduleId)));
            if (!AlgorithmCatalog.graphAlgorithms(multi.runtimeValueType()).isEmpty()) {
                algorithmTypes.add(new ValueTypeOption(actualType, true));
            }
            owner.valueTypePanel.render(moduleId, owner.isStructurePageVisible(),
                    owner.structureSnapshotPreviewActive,
                    owner.currentSubController != null && owner.currentSubController.isRunning(),
                    actualType, structureTypes, algorithmTypes);
            return;
        }
        String selected = selectedValueTypes.get(moduleId);
        if (selected == null || !available.contains(selected)) {
            selected = available.isEmpty() ? null : available.getFirst();
            if (selected != null) selectedValueTypes.put(moduleId, selected);
        }
        owner.valueTypePanel.render(moduleId, owner.isStructurePageVisible(),
                owner.structureSnapshotPreviewActive,
                owner.currentSubController != null && owner.currentSubController.isRunning(), selected,
                valueTypeOptions(available), valueTypeOptions(algorithmAvailableValueTypes(moduleId)));
    }

    private List<ValueTypeOption> hashValueTypeOptions(List<Class<?>> types) {
        return types.stream()
                .map(type -> new ValueTypeOption(ValueAdapters.typeName(type), true))
                .toList();
    }

    String valueTypeDisplayName(String type) {
        return valueTypeCatalog.displayName(type);
    }

    boolean hasAlgorithmForAnySupportedType(String id) {
        if (StructureIds.GRAPH.equals(id)) {
            return !AlgorithmCatalog.graphAlgorithms(Object.class).isEmpty();
        }
        return valueTypeCatalog.hasAlgorithmForAnySupportedType(id);
    }

    List<String> algorithmAvailableValueTypes(String id) {
        if (StructureIds.GRAPH.equals(id)) return valueTypeCatalog.availableValueTypes(id);
        return valueTypeCatalog.algorithmAvailableValueTypes(id);
    }

    List<String> availableValueTypes(String id) {
        return valueTypeCatalog.availableValueTypes(id);
    }

    List<ValueTypeOption> valueTypeOptions(List<String> available) {
        return valueTypeCatalog.valueTypeOptions(available);
    }

    String selectedValueType(String id) {
        return valueTypeCatalog.selectedValueType(id);
    }

    String selectedValueTypeIfCommitted(String id) {
        return selectedValueTypes.get(id);
    }

    String selectedHashKeyType() {
        return selectedHashKeyType;
    }

    String selectedHashValueType() {
        return selectedHashValueType;
    }

    void restoreSelection(String moduleId, String elementType, String hashKeyType, String hashValueType) {
        if (elementType == null) selectedValueTypes.remove(moduleId);
        else selectedValueTypes.put(moduleId, elementType);
        selectedHashKeyType = hashKeyType;
        selectedHashValueType = hashValueType;
    }

    AlgorithmTypeSignature selectedAlgorithmTypeSignature(String moduleId) {
        if (StructureIds.GRAPH.equals(moduleId)) {
            if (owner.currentSubController instanceof GraphController graph) {
                return AlgorithmTypeSignature.of(graph.runtimeValueType());
            }
            String selected = selectedValueType(StructureIds.GRAPH);
            return AlgorithmTypeSignature.of(selected == null ? Object.class
                    : ValueAdapters.requireType(selected));
        }
        if (StructureIds.HASH.equals(moduleId)) {
            if (selectedHashKeyType == null || selectedHashValueType == null) {
                if (owner.currentSubController instanceof HashRuntimeTypeSupport hash) {
                    selectedHashKeyType = ValueAdapters.typeName(hash.runtimeKeyType());
                    selectedHashValueType = ValueAdapters.typeName(hash.runtimeHashValueType());
                } else {
                    return null;
                }
            }
            return AlgorithmTypeSignature.of(
                    ValueAdapters.requireType(selectedHashKeyType),
                    ValueAdapters.requireType(selectedHashValueType));
        }
        String selected = selectedValueType(moduleId);
        return selected == null ? null
                : AlgorithmTypeSignature.of(ValueAdapters.requireType(selected));
    }

    AlgorithmTypeSignature firstAvailableAlgorithmSignature(String moduleId) {
        if (StructureIds.GRAPH.equals(moduleId)) return selectedAlgorithmTypeSignature(moduleId);
        return components.algorithmTypeSignatures(StructureModule.fromId(moduleId)).stream()
                .filter(signature -> StructureIds.HASH.equals(moduleId)
                        ? signature.arity() == 2 : signature.arity() == 1)
                .filter(signature -> signature.types().stream()
                        .allMatch(type -> ValueAdapters.supports(type) && ValueAdapters.canReplay(type)))
                .filter(signature -> !StructureIds.TREE.equals(moduleId)
                        || Comparable.class.isAssignableFrom(signature.primaryType()))
                .findFirst().orElse(null);
    }

    void commitSelectedAlgorithmTypeSignature(String moduleId, AlgorithmTypeSignature signature) {
        if (StructureIds.GRAPH.equals(moduleId)) return;
        if (StructureIds.HASH.equals(moduleId)) {
            if (signature.arity() != 2) {
                throw new IllegalArgumentException(
                        "Hash algorithms require exactly two runtime types: " + signature);
            }
            selectedHashKeyType = ValueAdapters.typeName(signature.type(0));
            selectedHashValueType = ValueAdapters.typeName(signature.type(1));
            return;
        }
        if (signature.arity() != 1) {
            throw new IllegalArgumentException(
                    "Module " + moduleId + " requires a single runtime type: " + signature);
        }
        selectedValueTypes.put(moduleId, ValueAdapters.typeName(signature.primaryType()));
    }

    boolean confirmTypeSignatureChange(AlgorithmTypeSignature signature) {
        String display = signature.types().stream()
                .map(ValueAdapters::typeName)
                .map(this::valueTypeDisplayName)
                .collect(Collectors.joining(" → "));
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        if (owner.rootPane.getScene() != null) {
            alert.initOwner(owner.rootPane.getScene().getWindow());
        }
        alert.setTitle(I18N.text("dialog.value_type.title"));
        alert.setHeaderText(I18N.text("dialog.value_type.header", display));
        alert.setContentText(I18N.text("dialog.value_type.body"));
        ButtonType change = new ButtonType(I18N.text("dialog.value_type.confirm"),
                javafx.scene.control.ButtonBar.ButtonData.OK_DONE);
        ButtonType cancel = new ButtonType(I18N.text("dialog.value_type.cancel"),
                javafx.scene.control.ButtonBar.ButtonData.CANCEL_CLOSE);
        alert.getButtonTypes().setAll(change, cancel);
        return alert.showAndWait().orElse(cancel) == change;
    }

    private boolean confirmValueTypeChange(String nextType) {
        if (owner.currentSubController instanceof HashRuntimeTypeSupport hash && !hash.hasValues()) return true;
        if (owner.currentSubController instanceof RuntimeValueTypeSupport support && !support.hasValues()) return true;
        return confirmTypeSignatureChange(
                AlgorithmTypeSignature.of(ValueAdapters.requireType(nextType)));
    }

    void configureRuntimeValueType(String moduleId, BaseController<?> controller) {
        if (controller instanceof HashRuntimeTypeSupport hash) {
            if (!StructureIds.HASH.equals(moduleId)) {
                throw new IllegalArgumentException("Hash runtime types used outside Hash module: " + moduleId);
            }
            if (selectedHashKeyType == null) {
                selectedHashKeyType = ValueAdapters.typeName(hash.runtimeKeyType());
            }
            if (selectedHashValueType == null) {
                selectedHashValueType = ValueAdapters.typeName(hash.runtimeHashValueType());
            }
            Class<?> keyType = ValueAdapters.requireType(selectedHashKeyType);
            Class<?> valueType = ValueAdapters.requireType(selectedHashValueType);
            if (!hash.supportedKeyTypes().contains(keyType)
                    || !hash.supportedHashValueTypes().contains(valueType)) {
                throw new IllegalArgumentException(
                        "Controller for Hash does not support runtime types "
                                + keyType.getName() + " -> " + valueType.getName());
            }
            hash.setRuntimeTypes(keyType, valueType);
            return;
        }
        if (!(controller instanceof RuntimeValueTypeSupport support)) return;
        String selected = selectedValueType(moduleId);
        if (selected == null) return;
        Class<?> valueType = ValueAdapters.requireType(selected);
        if (!support.supportedValueTypes().contains(valueType)) {
            throw new IllegalArgumentException("Controller for " + moduleId
                    + " does not support runtime value type " + valueType.getName());
        }
        support.setRuntimeValueType(valueType);
    }
}
