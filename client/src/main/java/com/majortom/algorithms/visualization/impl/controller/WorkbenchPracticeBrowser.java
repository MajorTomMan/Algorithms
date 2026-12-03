package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.practice.runtime.model.ProblemDescriptor;
import java.util.List;
import javafx.scene.control.ListCell;

/** Binds the practice catalog to the workbench's selection details. */
final class WorkbenchPracticeBrowser {
    private WorkbenchPracticeBrowser() {}

    static void install(WorkbenchViewBindings view, List<ProblemDescriptor> problems) {
        view.practiceProblemList.getItems().setAll(problems);
        view.practiceProblemList.setCellFactory(ignored -> new ListCell<>() {
            @Override
            protected void updateItem(ProblemDescriptor item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setText(null);
                    return;
                }
                String number = item.number().isBlank() ? item.id() : item.number();
                setText(item.name() + "  ·  " + item.source().name() + " #" + number);
            }
        });
        view.practiceProblemList.getSelectionModel().selectedItemProperty().addListener(
                (observable, previous, selected) -> showPracticeProblem(view, selected));
        if (problems.isEmpty()) {
            showPracticeProblem(view, null);
        } else {
            view.practiceProblemList.getSelectionModel().selectFirst();
        }
    }

    private static void showPracticeProblem(WorkbenchViewBindings view, ProblemDescriptor problem) {
        boolean selected = problem != null;
        view.practiceProblemNameLabel.setVisible(selected);
        view.practiceProblemNameLabel.setManaged(selected);
        view.practiceProblemMetaLabel.setVisible(selected);
        view.practiceProblemMetaLabel.setManaged(selected);
        view.practiceProblemEntryLabel.setVisible(selected);
        view.practiceProblemEntryLabel.setManaged(selected);
        view.practiceEmptyLabel.setVisible(!selected);
        view.practiceEmptyLabel.setManaged(!selected);
        if (!selected) {
            view.practiceProblemNameLabel.setText("—");
            view.practiceProblemMetaLabel.setText("");
            view.practiceProblemEntryLabel.setText("");
            return;
        }
        String number = problem.number().isBlank() ? problem.id() : problem.number();
        String tags = problem.tags().isEmpty() ? "" : "  ·  " + String.join(", ", problem.tags());
        view.practiceProblemNameLabel.setText(problem.name());
        view.practiceProblemMetaLabel.setText(
                problem.source().name() + " #" + number + "  ·  " + problem.difficulty().name() + tags);
        view.practiceProblemEntryLabel.setText(
                problem.implementation().getName() + "#" + problem.entryPoint().getName());
    }
}
