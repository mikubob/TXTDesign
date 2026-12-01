package txteditor.windows;

import com.formdev.flatlaf.util.UIScale;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.Dimension;
import java.awt.GridBagLayout;
import javax.swing.*;
import txteditor.core.TextKeys;

/** 查找栏的输入框、替换行和结果提示。 */
final class SearchBar extends JPanel {
    final JTextField query = new JTextField(14);
    final JTextField replacement = new JTextField(14);
    final JPanel replaceRow = new JPanel(new BorderLayout(UIScale.scale(10), 0));
    final JLabel result = new JLabel(" ");

    private final JPanel findButtons, findRow;

    SearchBar(JButton previous, JButton next, JButton close, JButton replace, JButton replaceOne, JButton replaceAll) {
        super(new BorderLayout(0, UIScale.scale(8)));
        surface(this);
        query.getAccessibleContext().setAccessibleName(TextKeys.FIND_PATTERN);
        replacement.getAccessibleContext().setAccessibleName("替换文本");
        result.putClientProperty("FlatLaf.styleClass", "muted");
        findRow = surface(new JPanel(new BorderLayout(UIScale.scale(10), 0)));
        query.putClientProperty("JTextField.placeholderText", TextKeys.FIND_PATTERN);
        replacement.putClientProperty("JTextField.placeholderText", "输入替换内容（可留空）");
        findRow.add(query, BorderLayout.CENTER);
        findButtons = surface(new JPanel(new FlowLayout(FlowLayout.RIGHT, UIScale.scale(4), 0)));
        JPanel navGroup = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        navGroup.setOpaque(false);
        navGroup.add(previous);
        navGroup.add(next);
        findButtons.add(navGroup);
        findButtons.add(replace); findButtons.add(close);
        findRow.add(centerY(findButtons), BorderLayout.EAST);
        surface(replaceRow); JLabel replaceLabel = new JLabel("替换"); replaceLabel.setLabelFor(replacement);
        replaceRow.add(replaceLabel, BorderLayout.WEST); replaceRow.add(replacement, BorderLayout.CENTER);
        JPanel replaceButtons = new JPanel(new FlowLayout(FlowLayout.TRAILING, UIScale.scale(4), 0));
        replaceButtons.setOpaque(false);
        replaceButtons.add(replaceOne);
        replaceButtons.add(replaceAll);
        replaceRow.add(centerY(replaceButtons), BorderLayout.EAST);
        JPanel searchRows = surface(new JPanel(new BorderLayout(0, UIScale.scale(8))));
        searchRows.add(findRow, BorderLayout.NORTH); searchRows.add(replaceRow, BorderLayout.SOUTH);
        add(searchRows, BorderLayout.CENTER); add(result, BorderLayout.SOUTH);
        result.addPropertyChangeListener("text", event -> {
            String message = result.getText();
            result.setToolTipText(message.trim().isEmpty() ? "区分大小写 · 按字面查找 · 末尾自动回绕" : message);
        });
        result.setToolTipText("区分大小写 · 按字面查找 · 末尾自动回绕");
        setDocked(false);
        setVisible(false);
    }

    void setDocked(boolean docked) {
        setBorder(BorderFactory.createEmptyBorder(UIScale.scale(4), UIScale.scale(8),
                UIScale.scale(4), UIScale.scale(8)));
        result.setPreferredSize(docked ? null : new Dimension(UIScale.scale(104), result.getPreferredSize().height));
        if (docked) add(result, BorderLayout.SOUTH);
        else findButtons.add(result, 0);
    }

    private static JPanel centerY(JComponent child) {
        JPanel wrapper = surface(new JPanel(new GridBagLayout()));
        wrapper.add(child);
        return wrapper;
    }

    private static JPanel surface(JPanel panel) {
        panel.putClientProperty("FlatLaf.styleClass", "surface");
        return panel;
    }
}
