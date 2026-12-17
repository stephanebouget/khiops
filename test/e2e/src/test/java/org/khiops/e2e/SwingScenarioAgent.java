// Copyright (c) 2023-2026 Orange. All rights reserved.
// This software is distributed under the BSD 3-Clause-clear License, the text of which is available
// at https://spdx.org/licenses/BSD-3-Clause-Clear.html or see the "LICENSE" file for more details.
package org.khiops.e2e;

import java.awt.Component;
import java.awt.Container;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.FocusEvent;
import java.awt.event.InputEvent;
import java.awt.event.MouseEvent;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.lang.instrument.Instrumentation;
import java.net.InetAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JPopupMenu;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.text.JTextComponent;
import javax.swing.SwingUtilities;

public final class SwingScenarioAgent
{
        private SwingScenarioAgent() {}

        public static void premain(String arguments, Instrumentation instrumentation)
        {
                String[] parts = arguments.split(":", 2);
                Thread thread = new Thread(() -> serve(Integer.parseInt(parts[0]), parts[1]), "scenario-agent");
                thread.setDaemon(true);
                thread.start();
        }

        private static void serve(int port, String token)
        {
                try (Socket socket = new Socket(InetAddress.getLoopbackAddress(), port);
                     DataInputStream input = new DataInputStream(socket.getInputStream());
                     DataOutputStream output = new DataOutputStream(socket.getOutputStream())) {
                        output.writeUTF(token);
                        output.flush();
                        while (true) {
                                String command = input.readUTF();
                                String title = input.readUTF();
                                String label = input.readUTF();
                                AtomicReference<String> result = new AtomicReference<>();
                                SwingUtilities.invokeAndWait(() -> {
                                        try {
                                                result.set(execute(command, title, label));
                                        } catch (RuntimeException e) {
                                                result.set("ERROR: " + e);
                                        }
                                });
                                output.writeUTF(result.get());
                                output.flush();
                        }
                } catch (java.io.EOFException e) {
                        // The test has finished.
                } catch (Exception e) {
                        e.printStackTrace();
                }
        }

        private static String execute(String command, String title, String label)
        {
                List<Window> windows = new ArrayList<>();
                for (Window window : Window.getWindows()) {
                        String windowTitle = window instanceof JFrame ? ((JFrame)window).getTitle() :
                          window instanceof JDialog ? ((JDialog)window).getTitle() : "";
                        if (window.isShowing() && title.equals(windowTitle))
                                windows.add(window);
                }
                if (windows.size() != 1)
                        throw new IllegalStateException("Expected one visible window '" + title + "', found " +
                                                        windows.size());
                Window window = windows.get(0);
                if (command.equals("window"))
                        return bounds(window.getBounds());
                if (command.equals("menu-bounds")) {
                        if (!(window instanceof JFrame))
                                throw new IllegalStateException("Window '" + title + "' has no menu bar");
                        JMenu menu = findMenu(((JFrame)window).getJMenuBar(), label);
                        if (menu == null)
                                throw new IllegalStateException("Menu not found: " + label);
                        JPopupMenu popup = menu.getPopupMenu();
                        if (!menu.isShowing() || !popup.isShowing())
                                return "WAIT";
                        Rectangle rectangle = new Rectangle(menu.getLocationOnScreen(), menu.getSize());
                        rectangle.add(new Rectangle(popup.getLocationOnScreen(), popup.getSize()));
                        return bounds(rectangle);
                }
                if (command.equals("menu-item")) {
                        String[] menuPath = label.split("\\s+>\\s+", 2);
                        if (menuPath.length != 2)
                                throw new IllegalArgumentException("Expected '<menu> > <item>' but got: " + label);
                        if (!(window instanceof JFrame))
                                throw new IllegalStateException("Window '" + title + "' has no menu bar");
                        JMenuBar menuBar = ((JFrame)window).getJMenuBar();
                        JMenu menu = findMenu(menuBar, menuPath[0]);
                        if (menu == null)
                                throw new IllegalStateException("Menu not found: " + menuPath[0]);
                        JMenuItem item = findMenuItem(menu, menuPath[1]);
                        if (item == null)
                                throw new IllegalStateException("Menu item not found: " + menuPath[1]);
                        SwingUtilities.invokeLater(item::doClick);
                        return "OK";
                }
                if (command.equals("right-click-first-row")) {
                        List<JTable> tables = new ArrayList<>();
                        findTables(window, tables);
                        if (tables.size() != 1)
                                throw new IllegalStateException("Expected one visible table in '" + title + "', found " +
                                                                tables.size());
                        JTable table = tables.get(0);
                        if (table.getRowCount() == 0)
                                throw new IllegalStateException("The table in '" + title + "' has no rows");
                        Rectangle cell = table.getCellRect(0, 0, true);
                        Point point = new Point(cell.x + cell.width / 2, cell.y + cell.height / 2);
                        table.dispatchEvent(new MouseEvent(table, MouseEvent.MOUSE_CLICKED,
                                                           System.currentTimeMillis(),
                                                           InputEvent.BUTTON3_DOWN_MASK, point.x, point.y, 1, false,
                                                           MouseEvent.BUTTON3));
                        JPopupMenu popup = getTablePopup(table);
                        if (popup == null || !popup.isShowing())
                                throw new IllegalStateException("Right-click did not open the table context menu");
                        return "OK";
                }
                if (command.equals("table-popup")) {
                        List<JTable> tables = new ArrayList<>();
                        findTables(window, tables);
                        if (tables.size() != 1)
                                throw new IllegalStateException("The table context menu is not open in '" + title + "'");
                        JPopupMenu popup = getTablePopup(tables.get(0));
                        if (popup == null || !popup.isShowing())
                                throw new IllegalStateException("The table context menu is not open in '" + title + "'");
                        Point location = popup.getLocationOnScreen();
                        Rectangle rectangle = window.getBounds();
                        rectangle.add(new Rectangle(location, popup.getSize()));
                        return bounds(rectangle);
                }
                if (command.equals("source-data-file")) {
                        List<Component> sourceViews = new ArrayList<>();
                        findNamedComponents(window, "SourceDataTable", sourceViews);
                        if (sourceViews.size() != 1)
                                throw new IllegalStateException("Expected one input data table in '" + title +
                                                                "', found " + sourceViews.size());
                        List<Component> databaseFields = new ArrayList<>();
                        findNamedComponents((Container)sourceViews.get(0), "DatabaseName", databaseFields);
                        if (databaseFields.size() != 1)
                                throw new IllegalStateException("Expected one data table file field in '" + title +
                                                                "', found " + databaseFields.size());
                        List<JTextComponent> textFields = new ArrayList<>();
                        findTextFields((Container)databaseFields.get(0), textFields);
                        if (textFields.size() != 1)
                                throw new IllegalStateException("Expected one data table file input in '" + title +
                                                                "', found " + textFields.size());
                        JTextComponent textField = textFields.get(0);
                        textField.setText(label);
                        textField.dispatchEvent(new FocusEvent(textField, FocusEvent.FOCUS_LOST, false, window));
                        return "OK";
                }
                if (command.equals("focus-combo") || command.equals("check-combo")) {
                        String[] args = command.equals("check-combo") ? label.split("\\s+>\\s+", 2) :
                                                                       new String[] {label};
                        if (command.equals("check-combo") && args.length != 2)
                                throw new IllegalArgumentException("Expected '<field> > <value>' but got: " + label);
                        List<Component> fields = new ArrayList<>();
                        findNamedComponents(window, args[0], fields);
                        if (fields.size() != 1 || !(fields.get(0) instanceof JComboBox))
                                throw new IllegalStateException("Expected one combo box '" + args[0] + "' in '" +
                                                                title + "', found " + fields.size());
                        JComboBox<?> combo = (JComboBox<?>)fields.get(0);
                        Component editor = combo.getEditor().getEditorComponent();
                        if (!combo.isEnabled() || !combo.isEditable() || !(editor instanceof JTextComponent))
                                throw new IllegalStateException("Combo box '" + args[0] + "' is not editable");
                        if (command.equals("focus-combo")) {
                                if (!editor.isFocusOwner() && !editor.requestFocusInWindow())
                                        throw new IllegalStateException("Cannot focus combo box '" + args[0] + "'");
                        } else {
                                String actual = ((JTextComponent)editor).getText();
                                if (!args[1].equals(actual))
                                        throw new IllegalStateException("Expected '" + args[0] + "' to be '" + args[1] +
                                                                        "', got '" + actual + "'");
                        }
                        return "OK";
                }
                if (command.equals("table-cell")) {
                        String[] cell = label.split("\\s+>\\s+", 3);
                        if (cell.length != 3)
                                throw new IllegalArgumentException("Expected '<row> > <column> > <value>' but got: " +
                                                                   label);
                        int row = Integer.parseInt(cell[0]);
                        int column = Integer.parseInt(cell[1]);
                        List<JTable> tables = new ArrayList<>();
                        findTables(window, tables);
                        if (tables.size() != 1)
                                throw new IllegalStateException("Expected one table in '" + title + "', found " +
                                                                tables.size());
                        return setTableCell(tables.get(0), row, column, cell[2], title);
                }
                if (command.equals("table-cell-in")) {
                        String[] cell = label.split("\\s+>\\s+", 4);
                        if (cell.length != 4)
                                throw new IllegalArgumentException("Expected '<container> > <row> > <column> > " +
                                                                   "<value>' but got: " + label);
                        List<Component> containers = new ArrayList<>();
                        findNamedComponents(window, cell[0], containers);
                        if (containers.size() != 1)
                                throw new IllegalStateException("Expected one component '" + cell[0] + "' in '" +
                                                                title + "', found " + containers.size());
                        List<JTable> tables = new ArrayList<>();
                        findTables((Container)containers.get(0), tables);
                        if (tables.size() != 1)
                                throw new IllegalStateException("Expected one table in '" + cell[0] + "', found " +
                                                                tables.size());
                        return setTableCell(tables.get(0), Integer.parseInt(cell[1]), Integer.parseInt(cell[2]),
                                            cell[3], title);
                }
                if (command.equals("table-popup-item")) {
                        List<JTable> tables = new ArrayList<>();
                        findTables(window, tables);
                        if (tables.size() != 1)
                                throw new IllegalStateException("Expected one visible table in '" + title + "', found " +
                                                                tables.size());
                        JPopupMenu popup = getTablePopup(tables.get(0));
                        if (popup == null || !popup.isShowing())
                                throw new IllegalStateException("The table context menu is not open in '" + title + "'");
                        JMenuItem item = findMenuItem(popup, label);
                        if (item == null)
                                throw new IllegalStateException("Context menu item not found: " + label);
                        if (!item.isEnabled())
                                throw new IllegalStateException("Context menu item is disabled: " + label);
                        SwingUtilities.invokeLater(item::doClick);
                        return "OK";
                }

                List<Component> matches = new ArrayList<>();
                findComponents(window, command, label, matches);
                if (matches.size() != 1)
                        throw new IllegalStateException("Expected one '" + label + "' in '" + title + "', found " +
                                                        matches.size());
                Component component = matches.get(0);
                if (!component.isEnabled())
                        throw new IllegalStateException("'" + label + "' is disabled");
                if (command.equals("button")) {
                        SwingUtilities.invokeLater(() -> ((JButton)component).doClick());
                        return "OK";
                }
                if (command.equals("select-tab")) {
                        JTabbedPane tabbedPane = (JTabbedPane)component;
                        tabbedPane.setSelectedIndex(tabbedPane.indexOfTab(label));
                        return "OK";
                }
                if (command.equals("popup")) {
                        JMenu menu = (JMenu)component;
                        menu.doClick();
                        JPopupMenu popup = menu.getPopupMenu();
                        if (!popup.isShowing())
                                throw new IllegalStateException("Popup did not open: " + label);
                        Point menuLocation = menu.getLocationOnScreen();
                        Point popupLocation = popup.getLocationOnScreen();
                        Rectangle rectangle = new Rectangle(menuLocation, menu.getSize());
                        rectangle.add(new Rectangle(popupLocation, popup.getSize()));
                        return bounds(rectangle);
                }
                throw new IllegalArgumentException("Unknown command: " + command);
        }

        private static JMenu findMenu(JMenuBar menuBar, String label)
        {
                if (menuBar == null)
                        return null;
                for (int index = 0; index < menuBar.getMenuCount(); index++) {
                        JMenu menu = menuBar.getMenu(index);
                        if (menu != null) {
                                if (normalize(menu.getText()).equalsIgnoreCase(label))
                                        return menu;
                                JMenu nestedMenu = findMenu(menu, label);
                                if (nestedMenu != null)
                                        return nestedMenu;
                        }
                }
                return null;
        }

        private static JMenu findMenu(JMenu parent, String label)
        {
                for (Component component : parent.getMenuComponents()) {
                        if (component instanceof JMenu) {
                                JMenu menu = (JMenu)component;
                                if (normalize(menu.getText()).equalsIgnoreCase(label))
                                        return menu;
                                JMenu nestedMenu = findMenu(menu, label);
                                if (nestedMenu != null)
                                        return nestedMenu;
                        }
                }
                return null;
        }

        private static JMenuItem findMenuItem(JMenu menu, String label)
        {
                for (Component component : menu.getMenuComponents()) {
                        if (component instanceof JMenuItem) {
                                JMenuItem item = (JMenuItem)component;
                                if (normalize(item.getText()).equalsIgnoreCase(label))
                                        return item;
                                if (item instanceof JMenu) {
                                        JMenuItem nestedItem = findMenuItem((JMenu)item, label);
                                        if (nestedItem != null)
                                                return nestedItem;
                                }
                        }
                }
                return null;
        }

        private static JMenuItem findMenuItem(JPopupMenu popup, String label)
        {
                for (Component component : popup.getComponents()) {
                        if (component instanceof JMenuItem) {
                                JMenuItem item = (JMenuItem)component;
                                if (normalize(item.getText()).equalsIgnoreCase(label))
                                        return item;
                                if (item instanceof JMenu) {
                                        JMenuItem nestedItem = findMenuItem((JMenu)item, label);
                                        if (nestedItem != null)
                                                return nestedItem;
                                }
                        }
                }
                return null;
        }

        private static String normalize(String label)
        {
                return label == null ? "" : label.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim();
        }

        private static JPopupMenu getTablePopup(JTable table)
        {
                try {
                        return (JPopupMenu)table.getClass().getMethod("getPopMenu").invoke(table);
                } catch (ReflectiveOperationException e) {
                        throw new IllegalStateException("Unable to read the table context menu", e);
                }
        }

        private static void findTables(Container container, List<JTable> tables)
        {
                for (Component component : container.getComponents()) {
                        if (!component.isShowing())
                                continue;
                        if (component instanceof JTable)
                                tables.add((JTable)component);
                        if (component instanceof Container)
                                findTables((Container)component, tables);
                }
        }

        private static void findNamedComponents(Container container, String name, List<Component> matches)
        {
                for (Component component : container.getComponents()) {
                        if (!component.isShowing())
                                continue;
                        if (name.equals(component.getName()))
                                matches.add(component);
                        if (component instanceof Container)
                                findNamedComponents((Container)component, name, matches);
                }
        }

        private static String setTableCell(JTable table, int row, int column, String value, String title)
        {
                if (row < 0 || row >= table.getRowCount() || column < 0 || column >= table.getColumnCount())
                        throw new IllegalStateException("Cell " + row + "," + column + " does not exist in '" +
                                                        title + "'");
                table.setValueAt(value, row, column);
                if (!value.equals(table.getValueAt(row, column).toString()))
                        throw new IllegalStateException("Unable to set table cell " + row + "," + column +
                                                        " to: " + value);
                table.repaint();
                return "OK";
        }

        private static void findTextFields(Container container, List<JTextComponent> fields)
        {
                for (Component component : container.getComponents()) {
                        if (!component.isShowing())
                                continue;
                        if (component instanceof JTextComponent)
                                fields.add((JTextComponent)component);
                        if (component instanceof Container)
                                findTextFields((Container)component, fields);
                }
        }

        private static void findComponents(Container container, String command, String label, List<Component> matches)
        {
                for (Component component : container.getComponents()) {
                        if (component.isShowing()) {
                                String text = null;
                                if (command.equals("button") && component instanceof JButton)
                                        text = ((JButton)component).getText();
                                else if (command.equals("popup") && component instanceof JMenu)
                                        text = ((JMenu)component).getText();
                                else if (command.equals("select-tab") && component instanceof JTabbedPane) {
                                        JTabbedPane tabbedPane = (JTabbedPane)component;
                                        for (int index = 0; index < tabbedPane.getTabCount(); index++) {
                                                if (tabbedPane.getTitleAt(index).equals(label)) {
                                                        matches.add(component);
                                                        break;
                                                }
                                        }
                                }
                                if (text != null &&
                                    text.replaceAll("<[^>]+>", " ").replaceAll("\\s+", " ").trim().equals(label))
                                        matches.add(component);
                                if (component instanceof Container)
                                        findComponents((Container)component, command, label, matches);
                        }
                }
        }

        private static String bounds(Rectangle rectangle)
        {
                return rectangle.x + "," + rectangle.y + "," + rectangle.width + "," + rectangle.height;
        }
}
