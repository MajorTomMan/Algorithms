package com.majortom.algorithms.visualization.impl.controller;

import com.majortom.algorithms.visualization.settings.FontSettingsService;
import java.net.URL;
import javafx.scene.Node;
import javafx.scene.Parent;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.DialogPane;

/** Shared client-side styling bridge for dynamically built operation dialogs. */
final class OperationDialogTheme {
  private static final String THEME_PATH = "/style/theme.css";
  private static final FontSettingsService FONT_SETTINGS_SERVICE = new FontSettingsService();

  private OperationDialogTheme() {}

  static void apply(Dialog<?> dialog) {
    apply(dialog, null);
  }

  static void apply(Dialog<?> dialog, Parent scrollContent) {
    DialogPane pane = dialog.getDialogPane();
    addStylesheet(pane, THEME_PATH);
    var fontSettings = FONT_SETTINGS_SERVICE.load();
    FONT_SETTINGS_SERVICE.apply(pane, fontSettings);
    if (scrollContent != null) {
      // ScrollPane attaches its content to the scene graph when the skin is created.
      FONT_SETTINGS_SERVICE.refreshScriptFonts(scrollContent, fontSettings);
    }
    addClasses(pane, "operation-dialog-pane");
    WorkbenchTheme.apply(pane);
    if (pane.getContent() != null) {
      addClasses(pane.getContent(), "operation-dialog-content");
    }
    Node closeButton = pane.lookupButton(ButtonType.CLOSE);
    if (closeButton != null) {
      addClasses(closeButton, "btn-ran-gold", "compact-button");
      WorkbenchTheme.warningOutlined(closeButton);
    }
    dialog.setResizable(true);
  }

  private static void addStylesheet(DialogPane pane, String path) {
    URL resource = OperationDialogTheme.class.getResource(path);
    if (resource != null && !pane.getStylesheets().contains(resource.toExternalForm())) {
      pane.getStylesheets().add(resource.toExternalForm());
    }
  }

  static <T extends Node> T addClasses(T node, String... styleClasses) {
    for (String styleClass : styleClasses) {
      if (!node.getStyleClass().contains(styleClass)) {
        node.getStyleClass().add(styleClass);
      }
    }
    return node;
  }
}
